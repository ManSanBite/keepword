"""
After copying the old model, do a few gentle passes over the hand-labelled pairs, if that helps.
  python3 finetune_student.py SMALL_BERT.bin student.npz out.npz
First it measures by cross-validation (messages, not pairs, are split, so one never sits on both sides),
then trains on all the labelled pairs and writes out.npz.
"""
import json, math, random, sys
from pathlib import Path
import numpy as np
import tensorflow as tf
sys.path.insert(0, str(Path(__file__).resolve().parent))
from train_student import Student, AdamW, pair_rows, pad, batches, rare_term, table, ROOT
from bert import Tokenizer
from features import rarity

EPOCHS, BATCH, LR = 3, 16, 1.5e-5


def main(bert, start, out):
    tok = Tokenizer(ROOT / 'model' / 'vocab.txt')
    rows = json.load(open(ROOT / 'fit' / 'out' / 'train.json'))
    y = np.array([r['good'] for r in rows], np.float32)
    extra = np.array([rare_term(rarity(r['new']) - rarity(r['old'])) for r in rows], np.float32)
    ex = pair_rows(tok, rows)
    weights = np.load(start)
    student = Student(bert, int(weights['layers']))
    variables = list(student.v.values())
    reset = lambda: [v.assign(weights[n]) for n, v in student.v.items()]
    spec_i, spec_f = tf.TensorSpec((None, None), tf.int32), tf.TensorSpec((None, None), tf.float32)
    spec_v = tf.TensorSpec((None,), tf.float32)
    lrs = [8 * LR if n.startswith('head') else LR for n in student.v]

    predict_one = tf.function(lambda *x: student.judge(*x), input_signature=[spec_i, spec_i, spec_f, spec_f, spec_f])

    def predict(idx):
        out_ = np.zeros(len(idx))
        for s in range(0, len(idx), 64):
            part = idx[s:s + 64]
            z = predict_one(*pad(ex, part)).numpy()
            out_[s:s + len(part)] = 1 / (1 + np.exp(-(z + extra[part])))
        return out_

    def train(idx):
        reset()
        opt = AdamW(variables, lrs)

        @tf.function(input_signature=[spec_i, spec_i, spec_f, spec_f, spec_f, spec_v, spec_v])
        def step(ids, types, mask, old, new, goal, plus):
            with tf.GradientTape() as tape:
                z = student.judge(ids, types, mask, old, new, train=True) + plus
                loss = tf.reduce_mean(tf.nn.sigmoid_cross_entropy_with_logits(labels=goal, logits=z))
            opt.apply(tape.gradient(loss, variables), 1.0)

        rng = random.Random(5)
        for _ in range(EPOCHS):
            for part in batches(ex, idx, BATCH, rng):
                step(*pad(ex, part), y[part], extra[part])

    messages = {m: i for i, m in enumerate(dict.fromkeys(r['m'] for r in rows))}
    fold = np.array([messages[r['m']] % 5 for r in rows])
    reset()
    everything = list(range(len(rows)))
    print('copied only:        ', table(predict(everything), y), flush=True)
    cv = np.zeros(len(rows))
    for f in range(5):
        train([i for i in everything if fold[i] != f])
        held = [i for i in everything if fold[i] == f]
        cv[held] = predict(held)
        print('fold', f + 1, 'done', flush=True)
    print('with these passes:  ', table(cv, y), flush=True)
    bar = lambda keep: float(np.sort(cv[y == 1])[::-1][int(y.sum() * keep) - 1])
    print('bars (keeping 80/65/50% of good):', [round(bar(k), 4) for k in (.8, .65, .5)], flush=True)
    train(everything)
    np.savez(out, layers=student.layers, **{n: v.numpy() for n, v in student.v.items()})
    json.dump(dict(cv_bars={str(k): bar(k) for k in (.8, .65, .5)}), open(str(out) + '.bars.json', 'w'))
    print('saved', out)


if __name__ == '__main__':
    tf.random.set_seed(3)
    main(*sys.argv[1:4])
