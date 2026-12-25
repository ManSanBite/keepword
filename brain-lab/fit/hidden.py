"""States after the first four (frozen) layers for every labelled example, plus the old judge's
masked-word signals.   python3 hidden.py train.json out_prefix"""
import json, sys, time
import numpy as np
import tensorflow as tf
from bert import load_weights
from check_onnx import Judge as Onnx, ROOT
from features import rarity
from pairs import encode_pair

LAYERS = 4


class Lower:
    def __init__(self, weights):
        t = lambda a: tf.constant(a.astype(np.float32))
        self.words = t(weights['distilbert.embeddings.word_embeddings.weight'])
        self.positions = t(weights['distilbert.embeddings.position_embeddings.weight'])
        self.w = {k: t(v.T if v.ndim == 2 else v) for k, v in weights.items() if 'transformer.layer' in k or 'embeddings.LayerNorm' in k}

    def norm(self, name, x):
        mu = tf.reduce_mean(x, -1, keepdims=True)
        var = tf.reduce_mean(tf.square(x - mu), -1, keepdims=True)
        return (x - mu) / tf.sqrt(var + 1e-12) * self.w[name + '.weight'] + self.w[name + '.bias']

    def lin(self, name, x):
        return tf.matmul(x, self.w[name + '.weight']) + self.w[name + '.bias']

    def __call__(self, ids, mask):
        n, length = ids.shape
        x = self.norm('distilbert.embeddings.LayerNorm', tf.gather(self.words, ids) + self.positions[:length])
        split = lambda t: tf.transpose(tf.reshape(t, (n, length, 12, 64)), (0, 2, 1, 3))
        for i in range(LAYERS):
            p = f'distilbert.transformer.layer.{i}.'
            q, k, v = (split(self.lin(p + 'attention.' + s, x)) for s in ('q_lin', 'k_lin', 'v_lin'))
            att = tf.matmul(q, k, transpose_b=True) / 8.0 + (mask[:, None, None, :] - 1) * 1e9
            ctx = tf.reshape(tf.transpose(tf.matmul(tf.nn.softmax(att), v), (0, 2, 1, 3)), (n, length, 768))
            x = self.norm(p + 'sa_layer_norm', x + self.lin(p + 'attention.out_lin', ctx))
            f = self.lin(p + 'ffn.lin2', tf.nn.gelu(self.lin(p + 'ffn.lin1', x), approximate=False))
            x = self.norm(p + 'output_layer_norm', x + f)
        return x


def encode(rows, weights_path, batch=24):
    """-> (meta per row, hidden states per row)"""
    tok = Onnx(None, ROOT / 'model' / 'vocab.txt').tok
    low = Lower(load_weights(weights_path))
    pairs = [encode_pair(tok, r['m'], r['start'], r['end'], r['new']) for r in rows]
    hidden = [None] * len(rows)
    order = sorted(range(len(rows)), key=lambda i: len(pairs[i][0]))
    for s in range(0, len(order), batch):
        part = order[s:s + batch]
        length = max(len(pairs[i][0]) for i in part)
        ids = np.zeros((len(part), length), np.int32)
        mask = np.zeros((len(part), length), np.float32)
        for row, i in enumerate(part):
            ids[row, :len(pairs[i][0])] = pairs[i][0]
            mask[row, :len(pairs[i][0])] = 1
        out = low(tf.constant(ids), tf.constant(mask)).numpy()
        for row, i in enumerate(part):
            hidden[i] = out[row, :len(pairs[i][0])].astype(np.float16)
    return [dict(ids=p[0], old=p[1], new=p[2]) for p in pairs], hidden


def old_signals(rows):
    j = Onnx(None, ROOT / 'model' / 'vocab.txt')
    out = []
    for r in rows:
        a, b = r['m'][:r['start']], r['m'][r['end']:]
        before = j.fit(a, r['old'], b)
        out.append([j.fit(a, r['new'], b) - before, rarity(r['new']) - rarity(r['old']), before])
    return out


if __name__ == '__main__':
    src, out = sys.argv[1:3]
    weights = sys.argv[3]
    rows = json.load(open(src))
    t = time.time()
    meta, hidden = encode(rows, weights)
    print(f'lower layers: {time.time() - t:.0f} s', flush=True)
    for m, f in zip(meta, old_signals(rows)):
        m['f'] = f
    np.savez(out + '.npz', **{str(i): h for i, h in enumerate(hidden)})
    json.dump(meta, open(out + '.json', 'w'))
    print(f'done {len(rows)} in {time.time() - t:.0f} s')
