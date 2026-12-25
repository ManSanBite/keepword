"""Score each suggestion with a masked language model.
word: how much better/worse the new word fits the gap than the old one.
near: whether the words next to it stay as likely once the new word is in."""
import json, re, sys
from bert import MaskedLM

def features(m, x):
    a, b = x['m'][:x['start']], x['m'][x['end']:]
    word = m.fit(a, x['new'], b) - m.fit(a, x['old'], b)
    near, n = 0.0, 0
    pw = re.search(r"([A-Za-z']+)\W*$", a)
    nw = re.match(r"\W*([A-Za-z']+)", b)
    if pw:
        l = a[:pw.start(1)]; gap = a[pw.end(1):]
        near += m.fit(l, pw[1], gap + x['new'] + b) - m.fit(l, pw[1], gap + x['old'] + b); n += 1
    if nw:
        gap = b[:nw.start(1)]; r = b[nw.end(1):]
        near += m.fit(a + x['new'] + gap, nw[1], r) - m.fit(a + x['old'] + gap, nw[1], r); n += 1
    return word, near / n if n else 0.0

if __name__ == '__main__':
    model, vocab, src, out = sys.argv[1:5]
    m = MaskedLM(model, vocab)
    json.dump([features(m, x) for x in json.load(open(src))], open(out, 'w'))
