"""
Pack the small model (train_student.py) as the 8-bit ONNX file the app loads, with the same inputs and
outputs as the big one (export_onnx.py), so the phone code does not change.
  python3 export_student.py student.npz out_dir
Inputs:  ids [rows, length], pos [rows], target [rows], old, new [rows, length]
Output:  score [rows] = log-probability of token `target` at position `pos` of each row
         judge [rows] = does the new wording fit where the old one was (the text holds both, [SEP] between)
"""
import os, sys
import numpy as np, onnx
from onnx import helper as h, numpy_helper, TensorProto as T
from onnxruntime.quantization import quantize_dynamic, QuantType

z = np.load(sys.argv[1])
out = sys.argv[2]
os.makedirs(out, exist_ok=True)
LAYERS = int(z['layers'])
E = z['words'].astype(np.float32)
DIM = E.shape[1]
HEADS = DIM // 64
SEP = 102
nodes, inits, n = [], [], [0]

def const(a):
    name = f'c{len(inits)}'
    inits.append(numpy_helper.from_array(np.asarray(a, order='C'), name)); return name

def op(kind, *inputs, **attrs):
    n[0] += 1; name = f'n{n[0]}'
    nodes.append(h.make_node(kind, list(inputs), [name], **attrs)); return name

f32 = lambda v: const(np.array(v, np.float32))
i64 = lambda v: const(np.array(v, np.int64))
w = lambda name: const(z[name].astype(np.float32))
linear = lambda x, k: op('Add', op('MatMul', x, w(k + '/w')), w(k + '/b'))
norm = lambda x, k: op('LayerNormalization', x, w(k + '/g'), w(k + '/b'), axis=-1, epsilon=1e-12)
gelu = lambda x: op('Mul', op('Mul', x, f32(0.5)), op('Add', f32(1.0), op('Erf', op('Mul', x, f32(1 / 2 ** 0.5)))))

length = op('Gather', op('Shape', 'ids'), i64([1]), axis=0)
# the second half of a pair (after the first [SEP]) is marked as the second sentence
sep = op('Cast', op('Equal', 'ids', i64(SEP)), to=T.INT64)
types = op('Min', op('Sub', op('CumSum', sep, i64(1)), sep), i64(1))
# the word table is used twice (reading words and predicting them): store it once, in 8 bits
scale = np.abs(E).max(1) / 127
table = const(np.round(E / scale[:, None]).astype(np.int8))
scales = const(scale.astype(np.float32))
words = op('Mul', op('Cast', op('Gather', table, 'ids', axis=0), to=T.FLOAT), op('Unsqueeze', op('Gather', scales, 'ids', axis=0), i64([2])))
x = op('Add', words, op('Slice', w('positions'), i64([0]), length, i64([0])))
x = op('Add', x, op('Gather', w('types'), types, axis=0))
x = norm(x, 'embed')

split = lambda t: op('Transpose', op('Reshape', t, i64([0, 0, HEADS, 64])), perm=[0, 2, 1, 3])
for i in range(LAYERS):
    q, k, v = (split(linear(x, f'{i}/{s}')) for s in 'qkv')
    att = op('Softmax', op('Div', op('MatMul', q, op('Transpose', k, perm=[0, 1, 3, 2])), f32(8.0)), axis=-1)
    ctx = op('Reshape', op('Transpose', op('MatMul', att, v), perm=[0, 2, 1, 3]), i64([0, 0, DIM]))
    x = norm(op('Add', x, linear(ctx, f'{i}/o')), f'{i}/n1')
    x = norm(op('Add', x, linear(gelu(linear(x, f'{i}/up')), f'{i}/down')), f'{i}/n2')

# the judge's head (Gemm, not MatMul, so it is not squeezed into 8 bits)
pooled = lambda name: op('ReduceSum', op('Mul', x, op('Unsqueeze', name, i64([2]))), i64([1]), keepdims=0)
a, b = pooled('old'), pooled('new')
features = op('Concat', op('Gather', x, i64(0), axis=1), a, b, op('Sub', b, a), axis=1)
hidden = gelu(op('Gemm', features, w('head1/w'), w('head1/b')))
judge = op('Squeeze', op('Gemm', hidden, w('head2/w'), w('head2/b')), i64([1]))
nodes[-1].output[0] = 'judge'

picked = op('GatherND', x, op('Unsqueeze', 'pos', i64([1])), batch_dims=1)
y = norm(gelu(linear(picked, 'mlm')), 'mlmn')
n[0] += 1
q, qs, qz = (f'q{n[0]}', f'qs{n[0]}', f'qz{n[0]}')
nodes.append(h.make_node('DynamicQuantizeLinear', [y], [q, qs, qz]))
raw = op('Cast', op('MatMulInteger', q, op('Transpose', table, perm=[1, 0]), qz), to=T.FLOAT)
logits = op('Add', op('Mul', op('Mul', raw, qs), scales), w('mlm_bias'))
score = op('GatherElements', op('LogSoftmax', logits, axis=-1), op('Unsqueeze', 'target', i64([1])), axis=1)
nodes.append(h.make_node('Squeeze', [score, i64([1])], ['score']))

inputs = [h.make_tensor_value_info('ids', T.INT64, ['rows', 'length']), h.make_tensor_value_info('pos', T.INT64, ['rows']),
          h.make_tensor_value_info('target', T.INT64, ['rows'])]
inputs += [h.make_tensor_value_info(name, T.FLOAT, ['rows', 'length']) for name in ('old', 'new')]
outputs = [h.make_tensor_value_info('score', T.FLOAT, ['rows']), h.make_tensor_value_info('judge', T.FLOAT, ['rows'])]
graph = h.make_graph(nodes, 'fit', inputs, outputs, inits)
model = h.make_model(graph, opset_imports=[h.make_opsetid('', 17)])
model.ir_version = 9
full = os.path.join(out, 'fit-full.onnx')
onnx.save(model, full)
small = os.path.join(out, 'fit-int8.onnx')
# QUInt8, not QInt8: signed weights give garbage on x86 processors without VNNI (16-bit overflow).
quantize_dynamic(full, small, weight_type=QuantType.QUInt8, per_channel=True, op_types_to_quantize=['MatMul'])
for f in (full, small):
    print(f, round(os.path.getsize(f) / 1e6, 1), 'MB')
