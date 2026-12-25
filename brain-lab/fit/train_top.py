"""
Retrain the model's top layer as the judge: "does the new word fit here as well as the old one?"
  python3 hidden.py out/train.json hid/train WEIGHTS
  python3 train_top.py cv   WEIGHTS hid/train      -> compare set-ups by cross-validation
  python3 train_top.py fit  WEIGHTS hid/train      -> train on everything, write top.npz
The lower layers stay as they are (their states are precomputed by hidden.py), so the model used
for typos is unchanged, and training takes minutes on a normal computer.
"""
import json, sys, time
import numpy as np
import tensorflow as tf
from bert import load_weights

LAYERS_DONE = 4          # hidden.py stops after this many layers
EPOCHS, BATCH = 3, 16
KEEP = 0.65             # share of good suggestions the bar lets through: favours being right over being frequent
tf.random.set_seed(3)

rows = json.load(open('out/train.json'))
y = np.array([r['good'] for r in rows], np.float32)


def load(prefix):
    meta = json.load(open(prefix + '.json'))
    z = np.load(prefix + '.npz')
    return meta, [z[str(i)].astype(np.float32) for i in range(len(meta))]


def batch(meta, hidden, ids):
    n, length = len(ids), max(len(hidden[i]) for i in ids)
    x = np.zeros((n, length, hidden[ids[0]].shape[1]), np.float32)
    mask, old, new = (np.zeros((n, length), np.float32) for _ in range(3))
    for row, i in enumerate(ids):
        h, m = hidden[i], meta[i]
        x[row, :len(h)] = h
        mask[row, :len(h)] = 1
        old[row, m['old'][0]:m['old'][1]] = 1 / (m['old'][1] - m['old'][0])
        new[row, m['new'][0]:m['new'][1]] = 1 / (m['new'][1] - m['new'][0])
    return x, mask, old, new


class Judge:
    """Layers 5 and 6 of DistilBERT plus a one-line head. `train` = how many of those layers may change."""

    def __init__(self, weights, train=1):
        self.v, self.trainable = {}, []
        for k, i in enumerate((LAYERS_DONE, LAYERS_DONE + 1)):
            for part in ('attention.q_lin', 'attention.k_lin', 'attention.v_lin', 'attention.out_lin', 'sa_layer_norm',
                         'ffn.lin1', 'ffn.lin2', 'output_layer_norm'):
                for kind in ('weight', 'bias'):
                    a = weights[f'distilbert.transformer.layer.{i}.{part}.{kind}'].astype(np.float32)
                    if a.ndim == 2:
                        a = a.T
                    v = tf.Variable(a)
                    self.v[(k, part, kind)] = v
                    if k >= 2 - train:
                        self.trainable.append(v)
        self.start = [v.numpy() for v in self.trainable]
        dim = 768
        self.head_w = tf.Variable(tf.zeros((dim * 4, 1)))
        self.head_b = tf.Variable(tf.zeros((1,)))

    def lin(self, k, part, x):
        return tf.matmul(x, self.v[(k, part, 'weight')]) + self.v[(k, part, 'bias')]

    def norm(self, k, part, x):
        mu = tf.reduce_mean(x, -1, keepdims=True)
        var = tf.reduce_mean(tf.square(x - mu), -1, keepdims=True)
        return (x - mu) / tf.sqrt(var + 1e-12) * self.v[(k, part, 'weight')] + self.v[(k, part, 'bias')]

    def layers(self, x, mask, which=(0, 1)):
        n, length = tf.shape(x)[0], tf.shape(x)[1]
        split = lambda t: tf.transpose(tf.reshape(t, (n, length, 12, 64)), (0, 2, 1, 3))
        for k in which:
            q, key, v = (split(self.lin(k, 'attention.' + s, x)) for s in ('q_lin', 'k_lin', 'v_lin'))
            att = tf.matmul(q, key, transpose_b=True) / 8.0 + (mask[:, None, None, :] - 1) * 1e9
            ctx = tf.reshape(tf.transpose(tf.matmul(tf.nn.softmax(att), v), (0, 2, 1, 3)), (n, length, 768))
            x = self.norm(k, 'sa_layer_norm', x + self.lin(k, 'attention.out_lin', ctx))
            f = self.lin(k, 'ffn.lin2', tf.nn.gelu(self.lin(k, 'ffn.lin1', x), approximate=False))
            x = self.norm(k, 'output_layer_norm', x + f)
        return x

    def logits(self, x, mask, old, new, training=False, which=(0, 1)):
        h = self.layers(x, mask, which)
        a = tf.einsum('nl,nld->nd', old, h)
        b = tf.einsum('nl,nld->nd', new, h)
        f = tf.concat([h[:, 0], a, b, b - a], 1)
        if training:
            f = tf.nn.dropout(f, 0.3)
        return tf.matmul(f, self.head_w)[:, 0] + self.head_b[0]

    def frozen(self, meta, hidden):
        """If only the last layer learns, run the one before it once and keep the result."""
        if len(self.trainable) > len(self.v) // 2:
            return hidden, (0, 1)
        run = tf.function(lambda x, m: self.layers(x, m, (0,)), input_signature=[tf.TensorSpec((None, None, 768)), tf.TensorSpec((None, None))])
        out = [None] * len(hidden)
        order = sorted(range(len(hidden)), key=lambda i: len(hidden[i]))
        for s in range(0, len(order), 32):
            part = order[s:s + 32]
            x, mask, _, _ = batch(meta, hidden, part)
            h = run(x, mask).numpy()
            for row, i in enumerate(part):
                out[i] = h[row, :len(hidden[i])]
        return out, (1,)

    def fit(self, meta, hidden, ids, which=(0, 1), epochs=EPOCHS):
        opt_body, opt_head = tf.keras.optimizers.Adam(2e-5), tf.keras.optimizers.Adam(5e-4)
        spec = [tf.TensorSpec((None, None, 768)), tf.TensorSpec((None, None)), tf.TensorSpec((None, None)), tf.TensorSpec((None, None)), tf.TensorSpec((None,))]

        @tf.function(input_signature=spec)
        def step(x, mask, old, new, target):
            with tf.GradientTape() as tape:
                z = self.logits(x, mask, old, new, training=True, which=which)
                loss = tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=target, logits=z))
                loss += 1e-3 * tf.reduce_sum(tf.square(self.head_w))
            grads = tape.gradient(loss, self.trainable + [self.head_w, self.head_b])
            opt_body.apply_gradients(zip(grads[:-2], self.trainable))
            opt_head.apply_gradients(zip(grads[-2:], [self.head_w, self.head_b]))

        rng = np.random.default_rng(1)
        for epoch in range(epochs):
            # similar lengths together, batches in random order: much less wasted padding
            order = sorted(rng.permutation(ids), key=lambda i: len(hidden[i]) + rng.random() * 12)
            chunks = [order[s:s + BATCH] for s in range(0, len(order), BATCH)]
            for c in rng.permutation(len(chunks)):
                step(*batch(meta, hidden, chunks[c]), y[chunks[c]])

    def predict(self, meta, hidden, ids, which=(0, 1)):
        out = []
        for s in range(0, len(ids), 32):
            out.extend(self.logits(*batch(meta, hidden, ids[s:s + 32]), which=which).numpy())
        return 1 / (1 + np.exp(-np.array(out)))


def auc(s, t):
    p, n = s[t == 1], s[t == 0]
    return float(np.mean([(a > n).mean() + .5 * (a == n).mean() for a in p]))


def report(name, s):
    out = f'{name:36} AUC {auc(s, y):.3f}'
    for keep in (.8, .65, .5):
        t = np.sort(s[y == 1])[::-1][int(y.sum() * keep) - 1]
        out += f' | keeping {int(keep * 100)}% of good: {100 * y[s >= t].mean():.0f}% right'
    print(out, flush=True)


# messages, not suggestions, are split into folds, so one message never sits on both sides
msg_ids = {m: i for i, m in enumerate(dict.fromkeys(r['m'] for r in rows))}
fold = np.array([msg_ids[r['m']] % 5 for r in rows])


def logistic(X, t, l2=2.0):
    mu, sd = X.mean(0), X.std(0) + 1e-9
    Z = np.c_[np.ones(len(X)), (X - mu) / sd]
    w, reg = np.zeros(Z.shape[1]), np.r_[0, np.full(Z.shape[1] - 1, l2)]
    for _ in range(50):
        p = 1 / (1 + np.exp(-Z @ w))
        H = (Z * (p * (1 - p))[:, None]).T @ Z + np.diag(reg + 1e-9)
        w -= np.linalg.solve(H, Z.T @ (p - t) + reg * w)
    return dict(mu=mu.tolist(), sd=sd.tolist(), w=w.tolist())


def apply(model, X):
    return 1 / (1 + np.exp(-np.c_[np.ones(len(X)), (X - np.array(model['mu'])) / np.array(model['sd'])] @ np.array(model['w'])))


def out_of_fold(X):
    s = np.zeros(len(rows))
    for f in range(5):
        s[fold == f] = apply(logistic(X[fold != f], y[fold != f]), X[fold == f])
    return s


if __name__ == '__main__':
    mode, weights_path, prefix = sys.argv[1:4]
    meta, hidden = load(prefix)
    weights = load_weights(weights_path)
    scalars = np.array([m['f'] for m in meta])          # word, rarity, old: the old judge's signals
    if mode == 'cv':
        report('old judge formula (retrained)', out_of_fold(scalars))
        for train in (1, 2):
            s = np.zeros(len(rows))
            for f in range(5):
                t0 = time.time()
                j = Judge(weights, train)
                states, which = j.frozen(meta, hidden)
                j.fit(meta, states, np.where(fold != f)[0], which)
                s[fold == f] = j.predict(meta, states, np.where(fold == f)[0], which)
                print(f'  {train} layer(s), fold {f + 1} of 5: {time.time() - t0:.0f} s, AUC {auc(s[fold == f], y[fold == f]):.3f}', flush=True)
            np.save(f'out/oof{train}.npy', s)
            report(f'top {train} layer(s) retrained', s)
            eps = 1e-6
            z = np.log((s + eps) / (1 - s + eps))
            report(f'top {train} layer(s) + old signals', out_of_fold(np.c_[z, scalars]))
    else:
        train = int(sys.argv[4])
        # the one-line formula on top is fitted on scores the model gave to messages it had not seen
        oof = np.load(f'out/oof{train}.npy')
        X = np.c_[np.log((oof + 1e-6) / (1 - oof + 1e-6)), scalars]
        final = logistic(X, y)
        s = out_of_fold(X)
        for keep in (.8, .7, .65, .6, .5):
            t = np.sort(s[y == 1])[::-1][int(y.sum() * keep) - 1]
            print(f'keep {int(keep * 100)}%: threshold {t:.3f}, {100 * y[s >= t].mean():.1f}% right, {int((s >= t).sum())} shown of {len(s)}')
        final.update(names=['judge', 'word', 'rarity', 'old'],
                     threshold=float(np.sort(s[y == 1])[::-1][int(y.sum() * KEEP) - 1]))
        json.dump(final, open('out/judge2.json', 'w'))
        j = Judge(weights, train)
        states, which = j.frozen(meta, hidden)
        j.fit(meta, states, np.arange(len(rows)), which)
        keep = {f'{k}|{part}|{kind}': v.numpy() for (k, part, kind), v in j.v.items() if k >= 2 - train}
        np.savez('top.npz', head_w=j.head_w.numpy(), head_b=j.head_b.numpy(), train=train, **keep)
        print('saved top.npz')
