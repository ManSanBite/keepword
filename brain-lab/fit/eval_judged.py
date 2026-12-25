"""The whole brain (word rules shortlist, language model decides) on a file of candidates.
   python3 eval_judged.py candidates.json out.json"""
import json, math, sys, time
from check_onnx import Judge, ROOT
from features import rarity

J = json.load(open('judge.json'))
j = Judge(None, ROOT / 'model' / 'vocab.txt')
T = J['cv']['0.8']

def score(m, c):
    a, b = m[:c['start']], m[c['end']:]
    old = j.fit(a, c['old'], b)
    v = dict(word=j.fit(a, c['new'], b) - old, old=old, rarity=rarity(c['new']) - rarity(c['old']))
    z = J['w'][0] + sum(w * (v[n] - mu) / s for n, w, mu, s in zip(J['names'], J['w'][1:], J['mu'], J['sd']))
    return 1 / (1 + math.exp(-z))

def decide(msg):
    """like the app: keep swaps above the bar; where two overlap, the better fit wins"""
    kept = []
    for c in sorted((dict(c, score=score(msg['m'], c)) for c in msg['found']), key=lambda c: -c['score']):
        if c['score'] >= T and not any(c['start'] < k['end'] and k['start'] < c['end'] for k in kept):
            kept.append(c)
    return sorted(kept, key=lambda c: c['start'])

if __name__ == '__main__':
    data = json.load(open(sys.argv[1]))
    t0 = time.time()
    for msg in data:
        msg['kept'] = decide(msg)
    json.dump(data, open(sys.argv[2], 'w'))
    n = sum(len(m['found']) for m in data)
    print(f"{len(data)} messages · {n} shortlisted by the rules · {sum(len(m['kept']) for m in data)} kept by the judge · {(time.time()-t0)/max(n,1)*1000:.0f} ms per check")
