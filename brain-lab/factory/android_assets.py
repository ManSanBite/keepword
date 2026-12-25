"""Pack the brain for the Android keyboard.   python3 factory/android_assets.py <lab dir> <assets/brain dir>"""
import hashlib, json, shutil, sys
from pathlib import Path

lab, out = Path(sys.argv[1]), Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
model = b''.join(p.read_bytes() for p in sorted((lab / 'model').glob('fit-*.bin')))
half = -(-len(model) // 2)                                   # GitHub warns about files over 50 MB
for i in range(2):
    (out / f'model-{i}.bin').write_bytes(model[i * half:(i + 1) * half])
(out / 'model.version').write_text(hashlib.sha256(model).hexdigest()[:12] + '\n')
for name in ('vocab.txt', 'judge.json'):
    shutil.copy(lab / 'model' / name, out / name)
shutil.copy(lab / 'library' / 'library.json', out / 'library.json')
freq = json.loads((lab / 'model' / 'freq.json').read_text())
(out / 'freq.tsv').write_text(''.join(f'{w}\t{v}\n' for w, v in freq.items()))
tiers = json.loads((lab / 'words.json').read_text())['tiers']
(out / 'spelling.txt').write_text(''.join((t if isinstance(t, str) else ' '.join(t)) + '\n' for t in tiers))
print(f'model {len(model) / 1e6:.0f} MB in 2 parts, {len(freq)} frequencies')
