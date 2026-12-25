"""
The judge's final step: a tiny logistic regression over the language model's signals.
Trained ONLY on the tuning half (dev). Scored on the held-out half (test).
    python3 train.py            -> prints results and writes judge.json
"""
import json, itertools
import numpy as np

exec(open('out/labels_dev130.py').read())      # BAD
exec(open('out/labels_dev_more.py').read())    # MORE
exec(open('out/labels_test.py').read().replace('BAD', 'BAD_TEST'))

dev = json.load(open('out/dev_all.json')); xdev = json.load(open('out/x_dev.json'))
ydev = np.array([i + 1 not in BAD | MORE for i in range(len(dev))], float)
test = json.load(open('out/test_union.json')); xtest = json.load(open('out/x_test.json'))
ytest = np.array([i + 1 not in BAD_TEST for i in range(len(test))], float)

NAMES = ['word', 'near', 'rarity', 'ctx', 'span', 'old']
matrix = lambda xs, names: np.array([[x[n] for n in names] for x in xs], float)

def fit(X, y, l2=2.0):
    mu, sd = X.mean(0), X.std(0) + 1e-9
    Z = np.c_[np.ones(len(X)), (X - mu) / sd]
    w = np.zeros(Z.shape[1])
    reg = np.r_[0, np.full(Z.shape[1] - 1, l2)]
    for _ in range(50):                                 # Newton steps
        p = 1 / (1 + np.exp(-Z @ w))
        H = (Z * (p * (1 - p))[:, None]).T @ Z + np.diag(reg + 1e-9)
        w -= np.linalg.solve(H, Z.T @ (p - y) + reg * w)
    return dict(mu=mu, sd=sd, w=w)

def predict(m, X):
    return 1 / (1 + np.exp(-np.c_[np.ones(len(X)), (X - m['mu']) / m['sd']] @ m['w']))

def auc(s, y):
    p, n = s[y == 1], s[y == 0]
    return float(np.mean([(a > n).mean() + .5 * (a == n).mean() for a in p]))

# messages, not suggestions, are split into folds, so one message never sits on both sides
msg_ids = {m: i for i, m in enumerate(dict.fromkeys(x['m'] for x in dev))}
fold = np.array([msg_ids[x['m']] % 10 for x in dev])

def cross_val(names):
    X = matrix(xdev, names)
    out = np.zeros(len(dev))
    for f in range(10):
        out[fold == f] = predict(fit(X[fold != f], ydev[fold != f]), X[fold == f])
    return out

# choose the signals on the tuning half only
best = max((c for k in range(1, 7) for c in itertools.combinations(NAMES, k)), key=lambda c: auc(cross_val(c), ydev))
cv = cross_val(best)
model = fit(matrix(xdev, best), ydev)
score_test = predict(model, matrix(xtest, best))
print('signals chosen:', best, f'| tuning-half cross-check AUC {auc(cv, ydev):.2f} | held-out AUC {auc(score_test, ytest):.2f}')

key = lambda x: (x['m'], x['start'], x['id'])
row = {key(x): i for i, x in enumerate(test)}
for keep in (.95, .9, .8, .7):
    t = float(np.sort(cv[ydev == 1])[::-1][int(ydev.sum() * keep) - 1])
    line = f'threshold {t:.2f} (keeps {int(keep * 100)}% of good on tuning)'
    for name in ('old', 'new'):
        ids = [row[key(x)] for x in json.load(open(f'out/test_{name}.json'))]
        kept = [i for i in ids if score_test[i] >= t]
        line += f' | {name} words: {int(ytest[kept].sum())}/{len(kept)} = {100 * ytest[kept].mean():.0f}% right, {int(ytest[kept].sum())} of {int(ytest[ids].sum())} good kept'
    print(line)

json.dump(dict(names=best, mu=model['mu'].tolist(), sd=model['sd'].tolist(), w=model['w'].tolist(),
               cv={str(k): float(np.sort(cv[ydev == 1])[::-1][int(ydev.sum() * k) - 1]) for k in (.95, .9, .8, .7)}),
          open('judge.json', 'w'))
