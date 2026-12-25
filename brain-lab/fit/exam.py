"""The test on messages never used for building or tuning: the whole brain, before and after.
   python3 exam.py run before.json OLD_MODEL_DIR judge.json out_before.json
   python3 exam.py run after.json  fit-int8.onnx out/judge2.json out_after.json
   python3 exam.py sheet out_before.json out_after.json N sheet.txt key.json   (blind sample to label)"""
import json, math, random, sys, time
from check_onnx import Judge, ROOT
from features import rarity


def keep(found):
    """where two swaps overlap, the surer one wins (as the app does)"""
    out = []
    for c in sorted(found, key=lambda c: -c['p']):
        if not any(c['start'] < k['end'] and k['start'] < c['end'] for k in out):
            out.append(c)
    return sorted(out, key=lambda c: c['start'])


def run(src, model, settings, out):
    st = json.load(open(settings))
    old = 'judge' not in st['names']
    j = Judge(None if model == 'lab' else open(model, 'rb').read(), ROOT / 'model' / 'vocab.txt')
    bar = st['cv']['0.8'] if old else st['threshold']
    result, t, n = [], time.time(), 0
    for msg in json.load(open(src)):
        m, passed = msg['m'], []
        for c in msg['found']:
            n += 1
            if old:
                a, b = m[:c['start']], m[c['end']:]
                before = j.fit(a, c['old'], b)
                v = dict(word=j.fit(a, c['new'], b) - before, old=before, rarity=rarity(c['new']) - rarity(c['old']))
                z = st['w'][0] + sum(w * (v[k] - mu) / s for k, w, mu, s in zip(st['names'], st['w'][1:], st['mu'], st['sd']))
                p = 1 / (1 + math.exp(-z))
            else:
                p = j.sure(st, m, c['start'], c['end'], c['new'])
            if p >= bar:
                passed.append(dict(c, p=p))
        for c in keep(passed):
            result.append(dict(c, m=m, src=msg['src']))
    json.dump(result, open(out, 'w'))
    print(f'{n} shortlisted, {len(result)} shown, {(time.time() - t) / max(n, 1) * 1000:.0f} ms each')


def show(x):
    a, b = x['m'][:x['start']], x['m'][x['end']:]
    return f"{a[-90:]}[{x['old']} → {x['new']}]{b[:70]}".replace('\n', ' ')


def sheet(before, after, n, sheet_path, key_path):
    A, B = json.load(open(before)), json.load(open(after))
    rng = random.Random(11)
    items = {}
    for name, data in (('before', A), ('after', B)):
        for x in rng.sample(data, min(int(n), len(data))):
            k = (x['m'], x['start'], x['end'], x['new'].lower())
            items.setdefault(k, dict(x=x, groups=[]))['groups'].append(name)
    order = list(items.values())
    rng.shuffle(order)
    open(sheet_path, 'w').write(''.join(f"{i}\t{show(o['x'])}\n" for i, o in enumerate(order)))
    json.dump([o['groups'] for o in order], open(key_path, 'w'))
    print(f'{len(order)} to label')


if __name__ == '__main__':
    {'run': run, 'sheet': sheet}[sys.argv[1]](*sys.argv[2:])
