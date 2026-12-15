"""Builds learning/src/main/assets/learning/common_en.txt and common_ar.txt: the most common
words in everyday English and Arabic, most common first, one per line. The "+ word" button
skips them, since a learner already knows them.

Data: wordfreq 3.1 (https://github.com/rspeer/wordfreq), which mixes subtitles, chat, social
media, news and books, so everyday words like "hello" rank high (the keyboard dictionary,
built from written text, ranks "hello" below "census"). wordfreq's data is CC BY-SA 4.0.

Usage: pip install wordfreq==3.1.1 && python3 tools/build_common_words.py
"""
import os
import re
import wordfreq

OUT = os.path.join(os.path.dirname(__file__), "..", "learning", "src", "main", "assets", "learning")
SIZES = {"en": 2500, "ar": 1500}
WORD = re.compile(r"^[^\W\d_](?:[^\W\d_]|['’-](?=[^\W\d_]))*$")

for lang, size in SIZES.items():
    words = []
    for w in wordfreq.top_n_list(lang, size * 2):
        if WORD.match(w) and w not in words:
            words.append(w)
        if len(words) == size:
            break
    with open(os.path.join(OUT, f"common_{lang}.txt"), "w", encoding="utf-8") as f:
        f.write(f"# The {size} most common {lang} words, most common first. From wordfreq 3.1 (CC BY-SA 4.0), see WORDFREQ-LICENSE.\n")
        f.write("\n".join(words) + "\n")
    print(lang, len(words))
