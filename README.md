# Learning keyboard (working name: Keepword)

An Android keyboard that helps language learners actually use the words they learn.
You save a new word, and while you text, the keyboard quietly highlights it in the suggestion
bar when it fits what you are writing. Tap it to use it, and see a short line on why it fits.
No popups, and nothing you type leaves your phone.

Launch languages: Arabic and English. The app is free.

## Plan documents

- [Plan and design](https://claude.ai/artifact/4va6C1dYKAZ7R4q5QXawKE): what we build and how it feels
- [Objectives, limits and risks](https://claude.ai/artifact/V28YBj88ZV26gGzRoePZeP)
- [Coding plan](https://claude.ai/artifact/Kv2RHPdvJE11M2R2muQWjZ): stack, modules, six build phases

## Status

Phase 0 (setup). The project skeleton, CI and the cloud folder are in place.
**Waiting on one decision:** the keyboard base, HeliBoard (GPL-3.0, code must be public) or
FlorisBoard (Apache-2.0, code can stay closed, about one more month of work).
See [keyboard/README.md](keyboard/README.md). The repository is private until then.

## Repository layout

| Path | What it is |
|---|---|
| `app/` | Companion app in Jetpack Compose: save a word, My words, settings, onboarding |
| `learning/` | Matching engine (steps 1 to 3). No network code, ever |
| `words/` | Saved words, details and use counts (Room database in Phase 1) |
| `wordhelper-client/` | The only module that talks to the cloud |
| `keyboard/` | The keyboard fork, added once the base is chosen |
| `cloud/` | Firebase function that prepares each saved word's details, with a Firestore cache |
| `tools/` | Build checks, such as the network rule below |
| `docs/` | [Local development setup](docs/dev-setup.md) |

## Build

```bash
./gradlew testDebugUnitTest assembleDebug
```
Full setup (Android Studio, SDK and JDK versions): [docs/dev-setup.md](docs/dev-setup.md).

## Privacy rule

Only `wordhelper-client` may use the network, and it only ever sends a saved word.
`tools/check-network-usage.sh` enforces this on every CI build.

## License

Not chosen yet; it depends on the keyboard base. See [LICENSE](LICENSE).
