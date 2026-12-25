"""Does the 8-bit phone model judge the same as the full-precision training run?
   python3 check_parity.py fit-int8.onnx out/judge2.json"""
import json, math, sys, time
import numpy as np
import tensorflow as tf
from bert import load_weights
from check_onnx import Judge, ROOT
import train_top as T

onnx_path, settings, weights = sys.argv[1], json.load(open(sys.argv[2])), sys.argv[3]
j = Judge(open(onnx_path, 'rb').read(), ROOT / 'model' / 'vocab.txt')
rows = json.load(open('out/train.json'))[::7]
meta, hidden = T.load(sys.argv[4])
full = T.Judge(load_weights(weights), 1)
top = np.load('top.npz')
for (k, part, kind), v in full.v.items():
    if k >= 1:
        v.assign(top[f'{k}|{part}|{kind}'])
full.head_w.assign(top['head_w'])
full.head_b.assign(top['head_b'])
ids = list(range(0, len(meta), 7))
a = np.array([full.logits(*T.batch(meta, hidden, [i])).numpy()[0] for i in ids])
t = time.time()
b = np.array([j.pair(r['m'], r['start'], r['end'], r['new']) for r in rows])
ms = (time.time() - t) / len(rows) * 1000
print(f'{len(rows)} pairs: correlation {np.corrcoef(a, b)[0, 1]:.4f}, mean gap {np.abs(a - b).mean():.3f} (spread of scores {a.std():.2f})')
t = time.time()
p = np.array([j.sure(settings, r['m'], r['start'], r['end'], r['new']) for r in rows[:60]])
print(f'one full check: {(time.time() - t) / len(p) * 1000:.0f} ms on this computer ({ms:.0f} ms of it the retrained layer)')
