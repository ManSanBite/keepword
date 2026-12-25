"""All labelled suggestions in one training file (out/train.json). The exam messages are not in here."""
import json
def bad(path, name='BAD'):
    ns = {}; exec(open(path).read(), ns); return ns[name]
sets = [('out/dev_all.json', bad('out/labels_dev130.py') | bad('out/labels_dev_more.py', 'MORE')),
        ('out/test_union.json', bad('out/labels_test.py')),
        ('out/nps_sample.json', bad('out/labels_nps.py')),
        ('out/nps_fresh.json', {4,7,8,11,13,15,19,23,27,31,36,38,39,50,52,56,60,62}),
        ('out/pool.json', bad('out/labels_pool.py'))]
rows, seen = [], set()
for path, wrong in sets:
    for i, x in enumerate(json.load(open(path)), 1):
        k = (x['m'].lower(), x['start'], x['new'].lower())
        if k in seen: continue
        seen.add(k)
        rows.append(dict(m=x['m'], start=x['start'], end=x['end'], old=x['old'], new=x['new'], id=x.get('id'), good=int(i not in wrong)))
json.dump(rows, open('out/train.json', 'w'))
print(len(rows), 'labelled examples,', sum(r['good'] for r in rows), 'good')
