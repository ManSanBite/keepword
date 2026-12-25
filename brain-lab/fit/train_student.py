"""
A much smaller model (BERT, 4 layers of 256) that learns to copy the current one, so the phone answers faster
and the app is a fraction of the size. It learns the old model's verdicts on everyday sentences; the hand
labelled pairs (out/train.json) are never shown to it and are only used to measure it.

  python3 train_student.py SMALL_BERT.bin teach*.jsonl sentences.tsv out_dir [--epochs 4] [--layers 4]

Writes out_dir/student.npz (weights) and prints, after every epoch, how often its suggestions are right.
"""
import argparse, glob, json, math, random, sys, time
from pathlib import Path
import numpy as np
import tensorflow as tf
sys.path.insert(0, str(Path(__file__).resolve().parent))   # also works with python3 -I
from bert import load_weights, Tokenizer
from pairs import encode_pair
from features import rarity

ROOT = Path(__file__).resolve().parent.parent
TEACHER = json.load(open(ROOT / 'fit' / 'out' / 'judge2.json'))
I_RARE = TEACHER['names'].index('rarity')
W_RARE, MU_RARE, SD_RARE = TEACHER['w'][1 + I_RARE], TEACHER['mu'][I_RARE], TEACHER['sd'][I_RARE]
rare_term = lambda r: W_RARE * (r - MU_RARE) / SD_RARE      # the one signal the phone adds itself (a word list)


class Student:
    def __init__(self, weights, layers, seed=1):
        w = load_weights(weights)
        rng = np.random.default_rng(seed)
        self.v = {}
        def var(name, a): self.v[name] = tf.Variable(np.asarray(a, np.float32), name=name.replace('/', '_'))
        def dense(name, src):
            var(name + '/w', w[src + '.weight'].T); var(name + '/b', w[src + '.bias'])
        def norm(name, src):
            var(name + '/g', w[src + '.weight']); var(name + '/b', w[src + '.bias'])
        var('words', w['bert.embeddings.word_embeddings.weight'])
        var('positions', w['bert.embeddings.position_embeddings.weight'])
        var('types', w['bert.embeddings.token_type_embeddings.weight'])
        norm('embed', 'bert.embeddings.LayerNorm')
        have = 1 + max(int(k.split('.')[3]) for k in w if k.startswith('bert.encoder.layer.'))
        self.layers, self.dim = min(layers, have), self.v['words'].shape[1]
        self.heads = self.dim // 64
        for i in range(self.layers):
            p = f'bert.encoder.layer.{i}.'
            for part, src in (('q', 'attention.self.query'), ('k', 'attention.self.key'), ('v', 'attention.self.value'),
                              ('o', 'attention.output.dense'), ('up', 'intermediate.dense'), ('down', 'output.dense')):
                dense(f'{i}/{part}', p + src)
            norm(f'{i}/n1', p + 'attention.output.LayerNorm'); norm(f'{i}/n2', p + 'output.LayerNorm')
        dense('mlm', 'cls.predictions.transform.dense'); norm('mlmn', 'cls.predictions.transform.LayerNorm')
        var('mlm_bias', w['cls.predictions.bias'])
        # the judge's head: [CLS], the old words, the new words and their difference -> one number
        var('head1/w', rng.normal(0, 0.02, (self.dim * 4, self.dim))); var('head1/b', np.zeros(self.dim))
        var('head2/w', rng.normal(0, 0.02, (self.dim, 1))); var('head2/b', np.zeros(1))

    def lin(self, name, x): return tf.matmul(x, self.v[name + '/w']) + self.v[name + '/b']

    def norm(self, name, x):
        mu = tf.reduce_mean(x, -1, keepdims=True)
        var = tf.reduce_mean(tf.square(x - mu), -1, keepdims=True)
        return (x - mu) / tf.sqrt(var + 1e-12) * self.v[name + '/g'] + self.v[name + '/b']

    def body(self, ids, types, mask, train):
        drop = (lambda t: tf.nn.dropout(t, 0.1)) if train else (lambda t: t)
        n, length = tf.shape(ids)[0], tf.shape(ids)[1]
        x = tf.gather(self.v['words'], ids) + self.v['positions'][:length] + tf.gather(self.v['types'], types)
        x = drop(self.norm('embed', x))
        split = lambda t: tf.transpose(tf.reshape(t, (n, length, self.heads, 64)), (0, 2, 1, 3))
        away = (mask[:, None, None, :] - 1) * 1e4
        for i in range(self.layers):
            q, k, v = (split(self.lin(f'{i}/{s}', x)) for s in 'qkv')
            att = tf.nn.softmax(tf.matmul(q, k, transpose_b=True) / 8.0 + away)
            ctx = tf.reshape(tf.transpose(tf.matmul(drop(att), v), (0, 2, 1, 3)), (n, length, self.dim))
            x = self.norm(f'{i}/n1', x + drop(self.lin(f'{i}/o', ctx)))
            x = self.norm(f'{i}/n2', x + drop(self.lin(f'{i}/down', tf.nn.gelu(self.lin(f'{i}/up', x), approximate=False))))
        return x

    def judge(self, ids, types, mask, old, new, train=False):
        h = self.body(ids, types, mask, train)
        a, b = tf.einsum('nl,nld->nd', old, h), tf.einsum('nl,nld->nd', new, h)
        f = tf.concat([h[:, 0], a, b, b - a], 1)
        if train: f = tf.nn.dropout(f, 0.1)
        return self.lin('head2', tf.nn.gelu(self.lin('head1', f), approximate=False))[:, 0]

    def mlm(self, ids, mask, rows, cols, train=False):
        h = self.body(ids, tf.zeros_like(ids), mask, train)
        picked = tf.gather_nd(h, tf.stack([rows, cols], 1))
        y = self.norm('mlmn', tf.nn.gelu(self.lin('mlm', picked), approximate=False))
        return tf.matmul(y, self.v['words'], transpose_b=True) + self.v['mlm_bias']


class AdamW:
    def __init__(self, variables, lr_for, decay=0.01):
        self.vars, self.lr_for, self.decay = variables, lr_for, decay
        self.m = [tf.Variable(tf.zeros_like(v)) for v in variables]
        self.s = [tf.Variable(tf.zeros_like(v)) for v in variables]
        self.t = tf.Variable(0.0)

    def apply(self, grads, scale):
        self.t.assign_add(1.0)
        fix = tf.sqrt(1 - tf.pow(0.999, self.t)) / (1 - tf.pow(0.9, self.t))
        for v, g, m, s, lr in zip(self.vars, grads, self.m, self.s, self.lr_for):
            if g is None: continue
            g = tf.convert_to_tensor(g)
            m.assign(0.9 * m + 0.1 * g); s.assign(0.999 * s + 0.001 * g * g)
            step = lr * scale * fix * m / (tf.sqrt(s) + 1e-8)
            if len(v.shape) == 2: step = step + lr * scale * self.decay * v
            v.assign_sub(step)


def pair_rows(tok, rows):
    out = []
    for r in rows:
        ids, a, b = encode_pair(tok, r['m'], r['start'], r['end'], r['new'])
        sep = tok.ids['[SEP]']
        first = ids.index(sep)
        out.append(dict(ids=ids, types=[0] * (first + 1) + [1] * (len(ids) - first - 1), old=a, new=b))
    return out


def pad(examples, idx):
    length = max(len(examples[i]['ids']) for i in idx)
    n = len(idx)
    ids, types = np.zeros((n, length), np.int32), np.zeros((n, length), np.int32)
    mask, old, new = (np.zeros((n, length), np.float32) for _ in range(3))
    for row, i in enumerate(idx):
        e = examples[i]
        k = len(e['ids'])
        ids[row, :k], types[row, :k], mask[row, :k] = e['ids'], e['types'], 1
        old[row, e['old'][0]:e['old'][1]] = 1 / max(1, e['old'][1] - e['old'][0])
        new[row, e['new'][0]:e['new'][1]] = 1 / max(1, e['new'][1] - e['new'][0])
    return ids, types, mask, old, new


def batches(examples, idx, size, rng):
    order = sorted(idx, key=lambda i: len(examples[i]['ids']) + rng.random() * 8)
    chunks = [order[s:s + size] for s in range(0, len(order), size)]
    rng.shuffle(chunks)
    return chunks


def auc(s, t):
    order = np.argsort(s)
    rank = np.empty(len(s)); rank[order] = np.arange(1, len(s) + 1)
    pos = t == 1
    return float((rank[pos].sum() - pos.sum() * (pos.sum() + 1) / 2) / (pos.sum() * (~pos).sum()))


def table(s, t):
    out = f'AUC {auc(s, t):.3f}'
    for keep in (.8, .65, .5):
        bar = np.sort(s[t == 1])[::-1][int(t.sum() * keep) - 1]
        out += f' | keeping {int(keep * 100)}% of good: {100 * t[s >= bar].mean():.0f}% right'
    return out


def main():
    p = argparse.ArgumentParser()
    p.add_argument('bert'); p.add_argument('teach'); p.add_argument('sentences'); p.add_argument('out')
    p.add_argument('--epochs', type=int, default=4); p.add_argument('--layers', type=int, default=4)
    p.add_argument('--batch', type=int, default=32); p.add_argument('--lr', type=float, default=5e-5)
    p.add_argument('--start', help='carry on from this student.npz')
    a = p.parse_args()
    rng = random.Random(3); tf.random.set_seed(3)
    tok = Tokenizer(ROOT / 'model' / 'vocab.txt')

    rows = [json.loads(l) for f in sorted(glob.glob(a.teach)) for l in open(f) if l.strip()]
    rng.shuffle(rows)
    check, rows = rows[:1500], rows[1500:]
    target = lambda rs: np.array([1 / (1 + math.exp(-r['z'])) for r in rs], np.float32)
    extra = lambda rs: np.array([rare_term(r['rarity']) for r in rs], np.float32)
    ex, y, r_ex = pair_rows(tok, rows), target(rows), extra(rows)
    cx, cz, r_cx = pair_rows(tok, check), np.array([r['z'] for r in check]), extra(check)

    labelled = json.load(open(ROOT / 'fit' / 'out' / 'train.json'))
    lx, ly = pair_rows(tok, labelled), np.array([r['good'] for r in labelled], np.float32)
    r_lx = extra([dict(rarity=rarity(r['new']) - rarity(r['old'])) for r in labelled])

    sentences = [l.rstrip('\n').split('\t', 1)[1] for l in open(a.sentences, encoding='utf8')]
    rng.shuffle(sentences)

    student = Student(a.bert, a.layers)
    if a.start:
        weights = np.load(a.start)
        for name, var in student.v.items(): var.assign(weights[name])
    variables = list(student.v.values())
    steps = len(ex) // a.batch * a.epochs
    lrs = [8 * a.lr if n.startswith('head') else a.lr for n in student.v]
    opt = AdamW(variables, lrs)
    spec_i, spec_f = tf.TensorSpec((None, None), tf.int32), tf.TensorSpec((None, None), tf.float32)
    spec_v = tf.TensorSpec((None,), tf.float32)

    @tf.function(input_signature=[spec_i, spec_i, spec_f, spec_f, spec_f, spec_v, spec_v, tf.TensorSpec((), tf.float32)])
    def step_judge(ids, types, mask, old, new, goal, plus, scale):
        with tf.GradientTape() as tape:
            z = student.judge(ids, types, mask, old, new, train=True) + plus
            loss = tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=goal, logits=z))
        opt.apply(tape.gradient(loss, variables), scale)
        return loss

    @tf.function(input_signature=[spec_i, spec_f, tf.TensorSpec((None,), tf.int32), tf.TensorSpec((None,), tf.int32),
                                  tf.TensorSpec((None,), tf.int32), tf.TensorSpec((), tf.float32)])
    def step_mlm(ids, mask, rows, cols, goal, scale):
        with tf.GradientTape() as tape:
            logits = student.mlm(ids, mask, rows, cols, train=True)
            loss = tf.reduce_mean(tf.nn.sparse_softmax_cross_entropy_with_logits(labels=goal, logits=logits))
        opt.apply(tape.gradient(loss, variables), scale * 0.5)
        return loss

    judge_fast = tf.function(lambda *x: student.judge(*x), input_signature=[spec_i, spec_i, spec_f, spec_f, spec_f])

    def predict(examples):
        order = sorted(range(len(examples)), key=lambda i: len(examples[i]['ids']))
        out = np.zeros(len(examples))
        for s in range(0, len(order), 64):
            idx = order[s:s + 64]
            out[idx] = judge_fast(*pad(examples, idx)).numpy()
        return out

    special = {tok.ids[t] for t in ('[CLS]', '[SEP]')}
    cls, sep, masked = tok.ids['[CLS]'], tok.ids['[SEP]'], tok.ids['[MASK]']
    cursor = [0]
    def mlm_batch():
        ids_list = []
        while len(ids_list) < a.batch:
            s = tok(sentences[cursor[0] % len(sentences)]); cursor[0] += 1
            if 4 <= len(s) <= 62: ids_list.append([cls] + s + [sep])
        length = max(map(len, ids_list))
        ids, mask = np.zeros((a.batch, length), np.int32), np.zeros((a.batch, length), np.float32)
        rows_, cols, goal = [], [], []
        for i, seq in enumerate(ids_list):
            ids[i, :len(seq)] = seq; mask[i, :len(seq)] = 1
            inner = [j for j, t in enumerate(seq) if t not in special]
            for j in rng.sample(inner, max(1, round(len(inner) * 0.15))):
                rows_.append(i); cols.append(j); goal.append(seq[j])
                roll = rng.random()
                if roll < 0.8: ids[i, j] = masked
                elif roll < 0.9: ids[i, j] = rng.randrange(1000, len(tok.words) - 1)
        return ids, mask, np.array(rows_, np.int32), np.array(cols, np.int32), np.array(goal, np.int32)

    n_step, t0 = 0, time.time()
    for epoch in range(a.epochs):
        losses, mlm_losses = [], []
        for k, idx in enumerate(batches(ex, range(len(ex)), a.batch, rng)):
            scale = min(1.0, (n_step + 1) / (0.06 * steps)) * max(0.05, 1 - n_step / (steps * 1.02))
            ids, types, mask, old, new = pad(ex, idx)
            losses.append(float(step_judge(ids, types, mask, old, new, y[idx], r_ex[idx], scale)))
            if k % 3 == 2: mlm_losses.append(float(step_mlm(*mlm_batch(), scale)))
            n_step += 1
            if k % 200 == 199:
                print(f'epoch {epoch + 1} step {k + 1}: judge {np.mean(losses[-200:]):.3f} mlm {np.mean(mlm_losses[-60:]):.3f} '
                      f'({(time.time() - t0) / n_step:.2f} s a step)', flush=True)
        s_check = predict(cx) + r_cx
        agree = np.corrcoef(1 / (1 + np.exp(-s_check)), 1 / (1 + np.exp(-cz)))[0, 1]
        s_lab = predict(lx) + r_lx
        print(f'epoch {epoch + 1} done in {time.time() - t0:.0f} s: agrees with the old model {agree:.3f}; '
              f'on the hand-labelled pairs {table(s_lab, ly)}', flush=True)
        Path(a.out).mkdir(parents=True, exist_ok=True)
        np.savez(a.out + '/student.npz', layers=student.layers, **{n: v.numpy() for n, v in student.v.items()})


if __name__ == '__main__':
    main()
