"""
Put the small model into the lab's model/ folder (and so into the app, with factory/android_assets.py).
  python3 pack_student.py fit-int8.onnx THRESHOLD TYPO_BAR LIKELY_TYPO_BAR SLIP_COST COMMON_WORD_WEIGHT
The final formula is the model's own reading plus the one signal it was trained without: how much rarer
the saved word is than the plain one (same weights as the old judge2.json).
"""
import json, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
src, threshold, typo_bar, likely_bar, slip, common = sys.argv[1], *map(float, sys.argv[2:7])
old = json.load(open(ROOT / 'fit' / 'out' / 'judge2.json'))
i = old['names'].index('rarity')
settings = dict(names=['judge', 'rarity'], mu=[0, old['mu'][i]], sd=[1, old['sd'][i]], w=[0, 1, old['w'][1 + i]],
                threshold=threshold, typoBar=typo_bar, likelyTypoBar=likely_bar, slipCost=slip, commonWordWeight=common)
model = Path(src).read_bytes()
for p in (ROOT / 'model').glob('fit-*.bin'):
    p.unlink()
half = -(-len(model) // 2)
for k in range(2):
    (ROOT / 'model' / f'fit-{k}.bin').write_bytes(model[k * half:(k + 1) * half])
(ROOT / 'model' / 'judge.json').write_text(json.dumps(settings))
print(f'model {len(model) / 1e6:.1f} MB in 2 parts; threshold {threshold}')
