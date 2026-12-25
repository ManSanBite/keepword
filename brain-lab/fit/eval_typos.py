"""Which spelling does the language model pick for each possible typo?  python3 eval_typos.py typos.json out.json"""
import json, sys
from check_onnx import Judge, ROOT

SLIP = 2.0      # how much one typing slip counts against a candidate (same as judge-worker.js)
j = Judge(None, ROOT / 'model' / 'vocab.txt')

def choose(x):
    a, b = x['m'][:x['start']], x['m'][x['end']:]
    scored = [(j.fit(a, c['word'], b) - SLIP * c['cost'], c) for c in x['candidates']]
    v, c = max(scored, key=lambda s: s[0])
    return dict(x, pick=c['word'], cost=c['cost'], value=v, uses=c['uses'])

if __name__ == '__main__':
    out = [choose(x) for x in json.load(open(sys.argv[1]))]
    json.dump(out, open(sys.argv[2], 'w'))
    shown = [x for x in out if x['uses']]
    print(f'{len(out)} possible typos · {len(shown)} where the chosen spelling is one a saved word replaces')
    for i, x in enumerate(shown, 1):
        m, s, e = x['m'], x['start'], x['end']
        print(f"{i}. {x['typed']}>{x['pick']} {x['value']:.1f} | {m[max(0, s - 45):s]}[{m[s:e]}]{m[e:e + 35]}")
