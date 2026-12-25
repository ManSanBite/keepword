"""The judge's input: the sentence with the old words and with the new ones, side by side.
   [CLS] left OLD right [SEP] left NEW right [SEP]     (same steps as judge-worker.js)"""
CONTEXT = 32          # word pieces kept on each side

def encode_pair(tok, text, start, end, new):
    cls, sep = tok.ids['[CLS]'], tok.ids['[SEP]']
    left, right = tok(text[:start])[-CONTEXT:], tok(text[end:])[:CONTEXT]
    a, b = tok(text[start:end]), tok(new)
    if not right or tok.words[right[-1]] not in '.!?':
        right = right + [tok.ids['.']]
    ids = [cls] + left + a + right + [sep] + left + b + right + [sep]
    old_at = 1 + len(left)
    new_at = old_at + len(a) + len(right) + 1 + len(left)
    return ids, (old_at, old_at + len(a)), (new_at, new_at + len(b))
