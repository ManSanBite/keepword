"""A few swaps with the score the Python code gives them, to check the phone code.  python3 judge_fixture.py out.json"""
import json, sys
from check_onnx import Judge, ROOT

j = Judge(None, ROOT / 'model' / 'vocab.txt')
settings = json.loads((ROOT / 'model' / 'judge.json').read_text())
cases = [('I am so tired after work today.', 'so tired', 'exhausted'), ('I am tired of having the same argument with you.', 'tired', 'exhausted'),
         ('I am so hungry, what is for dinner?', 'so hungry', 'starving'), ('The meeting was short and useful.', 'short', 'brief'),
         ('My hair is short now.', 'short', 'brief'), ("I can't put up with this noise.", 'put up with', 'tolerate'),
         ('Please send in the form by Friday.', 'send in', 'submit'), ('can a girl talk to me lol', 'talk', 'chat')]
out = []
for m, old, new in cases:
    start = m.index(old)
    out.append(dict(m=m, start=start, end=start + len(old), insert=new, score=round(j.sure(settings, m, start, start + len(old), new), 4)))
    print(out[-1]['score'], f'{old} -> {new}: {m}')
json.dump(out, open(sys.argv[1], 'w'), indent=1)
