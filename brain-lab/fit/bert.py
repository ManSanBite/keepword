"""
A minimal BERT / DistilBERT masked-language-model runner in numpy.
Used on the build machine to measure whether a suggested word fits its sentence.

Weights: Google BERT (Apache 2.0), from Hugging Face's public S3 mirror.
The files are pickles, so they are read with a loader that accepts tensor data only.
"""
import collections, pickle, re, struct, unicodedata
import numpy as np

DTYPES = {'FloatStorage': np.float32, 'LongStorage': np.int64, 'HalfStorage': np.float16}


class _Storage:
    def __init__(self, dtype, key): self.dtype, self.key, self.data = dtype, key, None


class _Tensor:
    def __init__(self, storage, offset, size, stride, *_): self.s, self.offset, self.size, self.stride = storage, offset, size, stride


class _SafeUnpickler(pickle.Unpickler):
    def find_class(self, module, name):
        if (module, name) == ('collections', 'OrderedDict'): return collections.OrderedDict
        if module == 'torch._utils' and name in ('_rebuild_tensor', '_rebuild_tensor_v2'): return _Tensor
        if module == 'torch' and name in DTYPES: return name
        raise pickle.UnpicklingError(f'refused: {module}.{name}')

    def persistent_load(self, pid):
        kind, stype, key = pid[0], pid[1], pid[2]
        assert kind == 'storage'
        return self.storages.setdefault(key, _Storage(DTYPES[stype], key))


def load_weights(path):
    with open(path, 'rb') as f:
        def read():
            u = _SafeUnpickler(f); u.storages = storages
            return u.load()
        storages = {}
        read(); read(); read()                       # magic number, protocol, system info
        state = read()
        for key in read():                           # raw data follows, in this order
            st = storages[key]
            n = struct.unpack('<q', f.read(8))[0]
            st.data = np.frombuffer(f.read(n * np.dtype(st.dtype).itemsize), dtype=st.dtype)
    out = {}
    for name, t in state.items():
        name = name.replace('.gamma', '.weight').replace('.beta', '.bias')
        # some tables are stored transposed: the stride says how to walk them
        item = t.s.data.itemsize
        out[name] = np.array(np.lib.stride_tricks.as_strided(t.s.data[t.offset:], t.size, [s * item for s in t.stride]))
    return out


class Tokenizer:
    def __init__(self, vocab_path):
        self.words = open(vocab_path, encoding='utf-8').read().split('\n')
        self.ids = {w: i for i, w in enumerate(self.words) if w}

    def __call__(self, text):
        text = unicodedata.normalize('NFD', text.lower().replace('’', "'"))
        text = ''.join(c for c in text if unicodedata.category(c) != 'Mn')
        out = []
        for word in re.findall(r"[a-z0-9]+|[^\sa-z0-9]", text):
            start, pieces = 0, []
            while start < len(word):
                for end in range(len(word), start, -1):
                    piece = ('##' if start else '') + word[start:end]
                    if piece in self.ids:
                        pieces.append(self.ids[piece]); start = end
                        break
                else:
                    pieces = [self.ids['[UNK]']]; break
            out += pieces
        return out


def _gelu(x):
    return 0.5 * x * (1 + np.tanh(0.7978845608 * (x + 0.044715 * x * x * x)))


def _norm(x, w, b):
    mu = x.mean(-1, keepdims=True)
    var = ((x - mu) ** 2).mean(-1, keepdims=True)
    return (x - mu) / np.sqrt(var + 1e-12) * w + b


class MaskedLM:
    def __init__(self, weights_path, vocab_path):
        self.w = load_weights(weights_path)
        self.tok = Tokenizer(vocab_path)
        self.distil = any(k.startswith('distilbert.') for k in self.w)
        self.p = 'distilbert.' if self.distil else 'bert.'
        layer = self.p + ('transformer.layer.' if self.distil else 'encoder.layer.')
        self.layers = sorted({int(k[len(layer):].split('.')[0]) for k in self.w if k.startswith(layer)})
        self.layer = layer
        dim = self.w[self.p + 'embeddings.word_embeddings.weight'].shape[1]
        self.heads = max(2, dim // 64)

    def _lin(self, x, name):
        return x @ self.w[name + '.weight'].T + self.w[name + '.bias']

    def _ln(self, x, name):
        return _norm(x, self.w[name + '.weight'], self.w[name + '.bias'])

    def encode(self, batch, upto=None):
        """batch: (n, length) ids of equal length -> (n, length, dim) hidden states
        after the last layer, or after the first `upto` layers."""
        p, w = self.p, self.w
        x = w[p + 'embeddings.word_embeddings.weight'][batch] + w[p + 'embeddings.position_embeddings.weight'][:batch.shape[1]]
        if not self.distil:
            x = x + w[p + 'embeddings.token_type_embeddings.weight'][0]
        x = self._ln(x, p + 'embeddings.LayerNorm')
        n, length, dim = x.shape
        h = self.heads
        for i in self.layers[:upto]:
            base = f'{self.layer}{i}.'
            names = (['attention.q_lin', 'attention.k_lin', 'attention.v_lin', 'attention.out_lin', 'sa_layer_norm',
                      'ffn.lin1', 'ffn.lin2', 'output_layer_norm'] if self.distil else
                     ['attention.self.query', 'attention.self.key', 'attention.self.value', 'attention.output.dense',
                      'attention.output.LayerNorm', 'intermediate.dense', 'output.dense', 'output.LayerNorm'])
            q, k, v, o, ln1, f1, f2, ln2 = (base + s for s in names)
            split = lambda t: t.reshape(n, length, h, dim // h).transpose(0, 2, 1, 3)
            att = split(self._lin(x, q)) @ split(self._lin(x, k)).transpose(0, 1, 3, 2) / np.sqrt(dim // h)
            att -= att.max(-1, keepdims=True)
            att = np.exp(att); att /= att.sum(-1, keepdims=True)
            ctx = (att @ split(self._lin(x, v))).transpose(0, 2, 1, 3).reshape(n, length, dim)
            x = self._ln(x + self._lin(ctx, o), ln1)
            x = self._ln(x + self._lin(_gelu(self._lin(x, f1)), f2), ln2)
        return x

    def logprobs(self, batch, positions):
        """positions[i]: the index to predict in row i. Returns (n, vocabulary) log-probabilities."""
        p, w = self.p, self.w
        x = self.encode(batch)[np.arange(len(batch)), positions]
        if self.distil:
            x = self._ln(_gelu(self._lin(x, 'vocab_transform')), 'vocab_layer_norm')
            bias = w['vocab_projector.bias']
        else:
            x = self._ln(_gelu(self._lin(x, 'cls.predictions.transform.dense')), 'cls.predictions.transform.LayerNorm')
            bias = w['cls.predictions.bias']
        x = x @ w[p + 'embeddings.word_embeddings.weight'].T + bias
        x -= x.max(-1, keepdims=True)
        return x - np.log(np.exp(x).sum(-1, keepdims=True))

    def fit(self, left, word, right):
        """Average log-probability of `word`'s tokens between `left` and `right`, each masked in turn
        (the word's other tokens masked too)."""
        cls, sep, mask = (self.tok.ids[t] for t in ('[CLS]', '[SEP]', '[MASK]'))
        l, t, r = self.tok(left)[-40:], self.tok(word), self.tok(right)[:40]
        if not r or self.tok.words[r[-1]] not in '.!?':
            r = r + [self.tok.ids['.']]              # a sentence end helps the model
        row = [cls] + l + [mask] * len(t) + r + [sep]
        pos = [1 + len(l) + i for i in range(len(t))]
        lp = self.logprobs(np.array([row] * len(t)), np.array(pos))
        return float(np.mean([lp[i, tid] for i, tid in enumerate(t)]))

    def sameness(self, left, old, new, right):
        """How little the rest of the sentence changes meaning when `old` becomes `new` (cosine of
        hidden states, nearby words count more). Returns (context similarity, swapped-words similarity)."""
        cls, sep = self.tok.ids['[CLS]'], self.tok.ids['[SEP]']
        l, r = self.tok(left)[-40:], self.tok(right)[:40]
        a, b = self.tok(old), self.tok(new)
        ha = self.encode(np.array([[cls] + l + a + r + [sep]]))[0]
        hb = self.encode(np.array([[cls] + l + b + r + [sep]]))[0]
        cos = lambda u, v: (u * v).sum(-1) / (np.linalg.norm(u, axis=-1) * np.linalg.norm(v, axis=-1) + 1e-9)
        ctx_a = np.concatenate([ha[1:1 + len(l)], ha[1 + len(l) + len(a):-1]])
        ctx_b = np.concatenate([hb[1:1 + len(l)], hb[1 + len(l) + len(b):-1]])
        span = cos(ha[1 + len(l):1 + len(l) + len(a)].mean(0), hb[1 + len(l):1 + len(l) + len(b)].mean(0))
        if not len(ctx_a):
            return float(span), float(span)
        dist = np.array([len(l) - i for i in range(len(l))] + [i + 1 for i in range(len(r))], dtype=float)
        weight = 1 / dist
        return float((cos(ctx_a, ctx_b) * weight).sum() / weight.sum()), float(span)
