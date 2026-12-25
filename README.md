# Keepword

A free Android keyboard that helps you actually use the English words you learn. Made first for Arabic speakers.

**[Try it in your browser and download it](https://mansanbite.github.io/learning-keyboard/)**

You save a new word. Later, while you type, the keyboard offers it in the suggestion bar when it fits what you
are saying, in the right form ("I am so tired" → **exhausted**), with one short line on why, in English or
Arabic. Nothing changes without a tap, and it stays quiet when unsure.

- 660+ words with Arabic meanings, themed sets, search in either language, and say-aloud
- Spots a typo that hides one of your words ("hangry" → hungry → **starving**)
- Saves words from other apps: select a word and choose "Save to Keepword"
- Counts your progress on the phone; you choose whether to share the numbers
- A full keyboard: Arabic and English, glide typing, voice typing, clipboard, emoji, your colours and height

## Your messages never leave your phone

The keyboard has **no internet permission**; CI fails if it ever gets one. Saved words and counts stay on the
phone. Two features you choose to use go through other apps: voice typing uses Google's voice input (which
sends your speech to Google), and "say aloud" uses your phone's speech engine.

## How the suggestions work

1. **Word cards** shortlist: what each word can replace, in which forms, and obvious traps.
2. **A small model on the phone** decides whether the word really fits: a 4-layer BERT (12 MB) that learned
   from a larger DistilBERT judge, plus how rare the word is. It answers in milliseconds.

On messages neither version had seen, about 85 in 100 suggestions were right (judged by Claude, so treat it
as one opinion, not a study). The word cards, the training scripts and the measurements are in
[`brain-lab/`](brain-lab/).

## Repository

| Path | What it is |
|---|---|
| `keyboard/` | The keyboard, built on [HeliBoard](https://github.com/HeliBorg/HeliBoard) |
| `learning/` | The brain on the phone: word rules, the model, typo spotting, swipe typing |
| `words/` | Saved words and on-phone counts |
| `brain-lab/` | Word cards, their checks, and how the model was trained |
| `web/` | The page with the demo and download (`tools/build-site.sh` puts it together) |
| `app/`, `wordhelper-client/`, `cloud/` | A practice app used by the tests, and an unused online word helper (not in the keyboard) |
| `tools/` | Privacy checks, emulator tests |

## Build

```bash
./gradlew :keyboard:assembleDebug            # the keyboard
./gradlew testDebugUnitTest -x :keyboard:testDebugUnitTest
```

Set-up of Android Studio and SDK versions: [docs/dev-setup.md](docs/dev-setup.md). Release APKs are built by the
`Release build` workflow (a commit message containing `[release]`) and signed outside CI.

## Licence and credits

GPL-3.0, because the app is built on HeliBoard: see [LICENSE](LICENSE). HeliBoard's notices are in
`keyboard/`, including Apache-2.0 for the AOSP code it comes from.

Model: Google's BERT L-4 H-256 (Apache 2.0), taught by DistilBERT (Apache 2.0), run with ONNX Runtime (MIT),
pinned to 1.27.0 because 1.29 and later add the internet permission. Word frequencies: wordfreq (data CC BY-SA
4.0). Spelling list: SCOWL. Page fonts: Reem Kufi and IBM Plex Sans Arabic (SIL OFL).
