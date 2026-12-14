# keyboard (not added yet)

This folder will hold the keyboard itself: a fork of an open-source Android keyboard,
with small hooks only (send the current sentence to `learning`, show the soft highlight
in the suggestion bar, report a tap).

**Waiting on a decision:** which base to build on.

| | HeliBoard (recommended) | FlorisBoard |
|---|---|---|
| License | GPL-3.0: the whole app's code must be public | Apache-2.0: the app can stay closed |
| Typing quality | Mature prediction and autocorrect | Modern Kotlin code, less mature suggestions |
| Extra work | none | about one more month |

Once chosen, Phase 0 of the coding plan is: fork the base, build it, run it as your daily
keyboard, then add it here as the `:keyboard` module (or merge this repo into the fork).
Until then the build has no `:keyboard` module.
