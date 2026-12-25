"""Features a masked language model gives for one suggested swap.  python3 features.py MODEL VOCAB in.json out.json"""
import json, math, re, sys
from wordfreq import word_frequency
from bert import MaskedLM
from score import features as fit_near

def rarity(s):
    ws = re.findall(r"[a-z']+", s.lower())
    return sum(math.log(word_frequency(w, 'en') or 1e-8) for w in ws) / len(ws)

def all_features(m, x):
    a, b = x['m'][:x['start']], x['m'][x['end']:]
    word, near = fit_near(m, x)
    ctx, span = m.sameness(a, x['old'], x['new'], b)
    return dict(word=word, near=near, rarity=rarity(x['new']) - rarity(x['old']), ctx=ctx, span=span,
                old=m.fit(a, x['old'], b), words=len(x['m'].split()))

if __name__ == '__main__':
    model, vocab, src, out = sys.argv[1:5]
    m = MaskedLM(model, vocab)
    json.dump([all_features(m, x) for x in json.load(open(src))], open(out, 'w'))
