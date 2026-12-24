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

Phase 0 (setup). The keyboard is built on [HeliBoard](https://github.com/HeliBorg/HeliBoard)
(chosen 2026-12-14), imported into `keyboard/`. Project skeleton, CI and the cloud folder are
in place. How we change and update HeliBoard: [docs/heliboard.md](docs/heliboard.md).

## Repository layout

| Path | What it is |
|---|---|
| `app/` | Companion app in Jetpack Compose: save a word, My words, settings, onboarding |
| `learning/` | The brain: finds where a saved word fits (word library + on-phone model). No network code, ever |
| `words/` | Saved words, details and use counts (Room database in Phase 1) |
| `wordhelper-client/` | The only module that talks to the cloud |
| `keyboard/` | HeliBoard, the keyboard itself (Gradle module `:keyboard`). Small hooks only |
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
`tools/check-network-usage.sh` enforces this on every CI build, and `tools/check-apk-permissions.sh`
checks that the built keyboard does not even ask for internet access.

The model runtime is pinned to ONNX Runtime 1.27.0: versions 1.29 and later add the internet permission
and telemetry to the app. Check before raising it.

## License

GPL-3.0, because the app is built on HeliBoard. See [LICENSE](LICENSE). The repository is
private during early development and must be made public before the app is released.
HeliBoard's notices are in `keyboard/` (including Apache-2.0 for the AOSP code it comes from).
The cloud word helper in `cloud/` is a separate program.
