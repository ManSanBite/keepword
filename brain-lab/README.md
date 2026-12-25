# The brain lab

How the word suggestions are made and checked, outside the phone. The phone runs the same rules in Kotlin
(`learning/`), and `factory/parity.js` writes what the phone's tests must match.

## Word cards
- `library/batch-*.txt`: the cards. Short form: `word|kind|replaces (;)|meaning|test sentence`, where kind is
  `a v r n` plus `*` strong, `f` formal (only in formal messages), `c` casual, `=` the phrase stays together,
  `s` never at the start of a sentence; an item `!word word` means "not before these words".
- `library/explanations*.txt`: one explanation for each plain word → saved word, in English and Arabic.
- `library/arabic.txt`: each word's Arabic meaning.

    node factory/build_library.js      # builds library/library.json from the cards; only passing cards ship
    node run-tests.js                  # the rules' tests
    node factory/parity.js ../learning/src/test/resources/brain/parity.json

Copy `library/library.json` to `learning/src/main/assets/brain/` to ship it.

## The model
The phone uses a small BERT (4 layers, 256 wide, 8-bit ONNX, 12 MB) that copies the judgement of a larger
DistilBERT judge: its verdicts on about 40,000 suggestions in everyday text (tweets, chat, reviews, news),
and on the card examples.

- `fit/train_student.py` trains it, `fit/export_student.py` packs it, `fit/pack_student.py` sets the bars.
- `fit/export_onnx.py`, `hidden.py`, `train_top.py`, `train.py`: the larger judge it learned from.
- `fit/check_onnx.py` runs a packed model exactly as the phone does.

The labelled test messages and training sentences are not in the repository: they come from public corpora
(NUS SMS corpus, NLTK's collections, tweets) that stay where they are published.

## Measured
On hand-labelled pairs the small model never saw: right 89% of the time when keeping two of every three good
suggestions (the larger judge: 84%). On unseen chat messages and tweets, both were right about 85% of the time
(judged by Claude, one person's opinion, about ±5%). Typos planted in clean sentences: 81% fixed, 2 wrong of
390 (the larger model: 82%, 2 wrong).
