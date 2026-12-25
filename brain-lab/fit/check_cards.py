"""Does the judge accept each card's own example sentence? Writes out/card_judge.json."""
import json, collections
from check_onnx import Judge, ROOT

settings = json.loads((ROOT / 'model' / 'judge.json').read_text())
j = Judge(None, ROOT / 'model' / 'vocab.txt')
res = []
for x in json.load(open('out/clean.json')):
    res.append(dict(x, score=j.sure(settings, x['m'], x['start'], x['end'], x['new'])))
json.dump(res, open('out/card_judge.json', 'w'))
t = settings['threshold']
by = collections.defaultdict(list)
for r in res: by[r['id']].append(r['score'])
ok = sum(r['score'] >= t for r in res)
never = sorted(i for i, s in by.items() if max(s) < t)
print(f'judge accepts {ok}/{len(res)} example sentences; {len(never)} of {len(by)} cards never pass on their own examples')
for r in sorted(res, key=lambda r: r['score']):
    if r['id'] in never: print(f"  {r['score']:.2f} {r['old']}>{r['new']} | {r['m']}")
