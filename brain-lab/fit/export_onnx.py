"""
Turn the DistilBERT weights into the file the app will load: an 8-bit ONNX model.
  python3 export_onnx.py distilbert.bin vocab.txt out_dir [top.npz]
Inputs:  ids [rows, length], pos [rows], target [rows]; with top.npz also old, new [rows, length]
Output:  score [rows] = log-probability of token `target` at position `pos` of each row
         judge [rows] = the retrained last layer's reading of "new words instead of old" (train_top.py);
                        old/new mark where those words sit, each adding up to 1
"""
import os, sys
import numpy as np, onnx
from onnx import helper as h, numpy_helper, TensorProto as T
from onnxruntime.quantization import quantize_dynamic, QuantType
from bert import load_weights

src, _, out = sys.argv[1:4]
top = np.load(sys.argv[4]) if len(sys.argv) > 4 else None
w = load_weights(src)
os.makedirs(out, exist_ok=True)
nodes, inits, n = [], [], [0]

def const(a, name=None):
    name = name or f'c{len(inits)}'
    inits.append(numpy_helper.from_array(np.asarray(a, order='C'), name)); return name

def op(kind, *inputs, **attrs):
    n[0] += 1; name = f'n{n[0]}'
    nodes.append(h.make_node(kind, list(inputs), [name], **attrs)); return name

f32 = lambda v: const(np.array(v, np.float32))
i64 = lambda v: const(np.array(v, np.int64))
linear = lambda x, k: op('Add', op('MatMul', x, const(w[k + '.weight'].T.astype(np.float32))), const(w[k + '.bias'].astype(np.float32)))
norm = lambda x, k: op('LayerNormalization', x, const(w[k + '.weight'].astype(np.float32)), const(w[k + '.bias'].astype(np.float32)), axis=-1, epsilon=1e-12)
gelu = lambda x: op('Mul', op('Mul', x, f32(0.5)), op('Add', f32(1.0), op('Erf', op('Mul', x, f32(1 / 2 ** 0.5)))))

E = w['distilbert.embeddings.word_embeddings.weight'].astype(np.float32)
P = w['distilbert.embeddings.position_embeddings.weight'].astype(np.float32)
DIM, HEADS = E.shape[1], 12
length = op('Gather', op('Shape', 'ids'), i64([1]), axis=0)
# the word table is used twice (reading words and predicting them): store it once, in 8 bits
scale = np.abs(E).max(1) / 127
table = const(np.round(E / scale[:, None]).astype(np.int8))
scales = const(scale.astype(np.float32))
words = op('Mul', op('Cast', op('Gather', table, 'ids', axis=0), to=T.FLOAT),
           op('Unsqueeze', op('Gather', scales, 'ids', axis=0), i64([2])))
x = op('Add', words,
       op('Slice', const(P), i64([0]), length, i64([0])))
x = norm(x, 'distilbert.embeddings.LayerNorm')

split = lambda t: op('Transpose', op('Reshape', t, i64([0, 0, HEADS, DIM // HEADS])), perm=[0, 2, 1, 3])

def layer(x, lin, nrm):
    q, k, v = (split(lin(x, 'attention.' + s)) for s in ('q_lin', 'k_lin', 'v_lin'))
    att = op('Softmax', op('Div', op('MatMul', q, op('Transpose', k, perm=[0, 1, 3, 2])), f32((DIM // HEADS) ** 0.5)), axis=-1)
    ctx = op('Reshape', op('Transpose', op('MatMul', att, v), perm=[0, 2, 1, 3]), i64([0, 0, DIM]))
    x = nrm(op('Add', x, lin(ctx, 'attention.out_lin')), 'sa_layer_norm')
    return nrm(op('Add', x, lin(gelu(lin(x, 'ffn.lin1')), 'ffn.lin2')), 'output_layer_norm')

def original(i):
    b = f'distilbert.transformer.layer.{i}.'
    return (lambda x, part: linear(x, b + part)), (lambda x, part: norm(x, b + part))

# train_top.py stores its layers as 0 and 1 (= DistilBERT layers 4 and 5), weights already turned for MatMul
retrained = lambda k: ((lambda x, part: op('Add', op('MatMul', x, const(top[f'{k}|{part}|weight'])), const(top[f'{k}|{part}|bias']))),
                       (lambda x, part: op('LayerNormalization', x, const(top[f'{k}|{part}|weight']), const(top[f'{k}|{part}|bias']), axis=-1, epsilon=1e-12)))
first_new = 6 - int(top['train']) if top is not None else 6
for i in range(6):
    if i == first_new:
        shared = x
    x = layer(x, *original(i))

if top is not None:
    j = shared
    for i in range(first_new, 6):
        j = layer(j, *retrained(i - 4))
    pooled = lambda name: op('ReduceSum', op('Mul', j, op('Unsqueeze', name, i64([2]))), i64([1]), keepdims=0)
    a, b = pooled('old'), pooled('new')
    h0 = op('Gather', j, i64(0), axis=1)
    features = op('Concat', h0, a, b, op('Sub', b, a), axis=1)
    n[0] += 1
    # Mul + sum, not MatMul, so the small head is not squeezed into 8 bits
    nodes.append(h.make_node('ReduceSum', [op('Mul', features, const(top['head_w'][:, 0])), i64([1])], ['judge'], keepdims=0))
    nodes[-1].output[0] = 'judge_raw'
    nodes.append(h.make_node('Add', ['judge_raw', const(top['head_b'])], ['judge']))

picked = op('GatherND', x, op('Unsqueeze', 'pos', i64([1])), batch_dims=1)
y = norm(gelu(linear(picked, 'vocab_transform')), 'vocab_layer_norm')
n[0] += 1
q, qs, qz = (f'q{n[0]}', f'qs{n[0]}', f'qz{n[0]}')
nodes.append(h.make_node('DynamicQuantizeLinear', ['%s' % y], [q, qs, qz]))
raw = op('Cast', op('MatMulInteger', q, op('Transpose', table, perm=[1, 0]), qz), to=T.FLOAT)
logits = op('Add', op('Mul', op('Mul', raw, qs), scales), const(w['vocab_projector.bias'].astype(np.float32)))
score = op('GatherElements', op('LogSoftmax', logits, axis=-1), op('Unsqueeze', 'target', i64([1])), axis=1)
nodes.append(h.make_node('Squeeze', [score, i64([1])], ['score']))

inputs = [h.make_tensor_value_info('ids', T.INT64, ['rows', 'length']), h.make_tensor_value_info('pos', T.INT64, ['rows']),
          h.make_tensor_value_info('target', T.INT64, ['rows'])]
outputs = [h.make_tensor_value_info('score', T.FLOAT, ['rows'])]
if top is not None:
    inputs += [h.make_tensor_value_info(name, T.FLOAT, ['rows', 'length']) for name in ('old', 'new')]
    outputs.append(h.make_tensor_value_info('judge', T.FLOAT, ['rows']))
graph = h.make_graph(nodes, 'fit', inputs, outputs, inits)
model = h.make_model(graph, opset_imports=[h.make_opsetid('', 17)])
model.ir_version = 9
full = os.path.join(out, 'fit-full.onnx')
onnx.save(model, full)
small = os.path.join(out, 'fit-int8.onnx')
# QUInt8, not QInt8: signed weights give garbage on x86 processors without VNNI (16-bit overflow).
# Check a new model on one: qemu-x86_64 -cpu Haswell python3 <script that compares scores>.
quantize_dynamic(full, small, weight_type=QuantType.QUInt8, per_channel=True, op_types_to_quantize=['MatMul'])
for f in (full, small):
    print(f, round(os.path.getsize(f) / 1e6), 'MB')
