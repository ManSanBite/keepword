"""Recompute the judge's signals with the compressed model and re-score the held-out half."""
import json, sys, time, math, re
import numpy as np, onnxruntime as ort
from wordfreq import word_frequency
from pathlib import Path
from bert import Tokenizer
from features import rarity
from pairs import encode_pair
ROOT = Path(__file__).resolve().parent.parent

class Judge:
    def __init__(self, model, vocab, threads=4):
        o = ort.SessionOptions(); o.intra_op_num_threads = threads
        if model is None:                      # the model as shipped with the lab, in parts
            model = b''.join(p.read_bytes() for p in sorted((ROOT / 'model').glob('fit-*.bin')))
        self.s = ort.InferenceSession(model, o, providers=['CPUExecutionProvider'])
        self.tok = Tokenizer(vocab)
    def fit(self, left, word, right):
        cls, sep, mask = (self.tok.ids[t] for t in ('[CLS]', '[SEP]', '[MASK]'))
        l, t, r = self.tok(left)[-40:], self.tok(word), self.tok(right)[:40]
        if not r or self.tok.words[r[-1]] not in '.!?':
            r = r + [self.tok.ids['.']]
        row = [cls] + l + [mask] * len(t) + r + [sep]
        return float(self._run(np.array([row] * len(t)), np.array([1 + len(l) + i for i in range(len(t))]), np.array(t))[0].mean())

    def _run(self, ids, pos, target, old=None, new=None):
        feed = dict(ids=ids, pos=pos, target=target)
        if len(self.s.get_inputs()) > 3:       # the model with the retrained judge layer
            none = np.zeros(ids.shape, np.float32)
            feed.update(old=none if old is None else old, new=none if new is None else new)
        return self.s.run(None, feed)

    def pair(self, text, start, end, new):
        """The judge's reading of the old words and the new ones side by side (same steps as pairs.py)."""
        ids, a, b = encode_pair(self.tok, text, start, end, new)
        masks = np.zeros((2, 1, len(ids)), np.float32)
        masks[0, 0, a[0]:a[1]] = 1 / (a[1] - a[0])
        masks[1, 0, b[0]:b[1]] = 1 / (b[1] - b[0])
        return float(self._run(np.array([ids]), np.array([0]), np.array([0]), masks[0], masks[1])[1][0])

    def sure(self, settings, text, start, end, insert):
        """0..1, as the app computes it (judge.json = fit/out/judge2.json)."""
        a, b, old, new = text[:start], text[end:], text[start:end], insert.strip()
        before = self.fit(a, old, b)
        p = 1 / (1 + math.exp(-self.pair(text, start, end, new)))
        v = dict(judge=math.log((p + 1e-6) / (1 - p + 1e-6)), word=self.fit(a, new, b) - before,
                 rarity=rarity(new) - rarity(old), old=before)
        z = settings['w'][0] + sum(w * (v[n] - mu) / sd for n, w, mu, sd in
                                   zip(settings['names'], settings['w'][1:], settings['mu'], settings['sd']))
        return 1 / (1 + math.exp(-z))

