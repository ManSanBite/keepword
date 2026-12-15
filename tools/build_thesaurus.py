#!/usr/bin/env python3
"""Builds learning/src/main/assets/learning/thesaurus_en.tsv.gz and exceptions_en.tsv.gz.

Needs: pip install nltk, WordNet 3.0 in ~/nltk_data/corpora/wordnet, and a word list of the
keyboard's English dictionary ("frequency<TAB>word" per line, extracted from
keyboard/app/src/main/assets/dicts/main_en-US.dict), so only words the keyboard knows are kept.

For every adjective, verb and adverb, the file lists the words that can replace it in its most
common sense (its first WordNet synset, plus "similar" adjectives), and how often the word is
used in that part of speech (WordNet tag count), so the phone can tell "spent" (verb) from
"spent" (adjective).

Usage: build_thesaurus.py <wordlist.tsv> <out dir>
"""
import gzip
import os
import sys

from nltk.corpus import wordnet as wn

wordlist, out = sys.argv[1], sys.argv[2]
known = set()
for line in open(wordlist):
    known.add(line.rstrip("\n").split("\t")[1])


def ok(lemma):
    return lemma.isalpha() and lemma.islower() and lemma in known


def count(lemma, pos):
    return sum(x.count() for s in wn.synsets(lemma, pos) for x in s.lemmas() if x.name() == lemma)


rows = {}
for pos in "avr":
    lemmas = set()
    for ps in (["a", "s"] if pos == "a" else [pos]):
        for s in wn.all_synsets(ps):
            lemmas.update(s.lemma_names())
    for lem in lemmas:
        if not ok(lem):
            continue
        syns = wn.synsets(lem, pos=pos)
        if not syns:
            continue
        first = syns[0]
        group = [first] + (first.similar_tos() if pos == "a" else [])
        rel = sorted({l for g in group for l in g.lemma_names() if l != lem and ok(l)})
        rows[f"{lem}|{pos}"] = (count(lem, pos), rel)

with gzip.open(os.path.join(out, "thesaurus_en.tsv.gz"), "wt", compresslevel=9) as o:
    o.write("# Built from WordNet 3.0 (c) 2006 Princeton University, see WORDNET-LICENSE. Format: lemma|pos <tab> tag count <tab> words that can replace it (most common sense only), pos a=adjective v=verb r=adverb\n")
    for k in sorted(rows):
        c, rel = rows[k]
        o.write(f"{k}\t{c}\t{','.join(rel)}\n")

wn_dir = os.path.join(os.path.expanduser("~"), "nltk_data", "corpora", "wordnet")
with gzip.open(os.path.join(out, "exceptions_en.tsv.gz"), "wt", compresslevel=9) as o:
    o.write("# Irregular forms from WordNet 3.0 verb.exc and adj.exc. Format: form <tab> lemma|pos\n")
    for fn, p in [("verb.exc", "v"), ("adj.exc", "a")]:
        for line in open(os.path.join(wn_dir, fn)):
            parts = line.split()
            for lem in parts[1:]:
                if f"{lem}|{p}" in rows and parts[0].isalpha():
                    o.write(f"{parts[0]}\t{lem}|{p}\n")
print(len(rows), "entries")
