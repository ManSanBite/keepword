# Local development setup

Versions checked on 2026-12-14. When Android Studio offers to upgrade the Android Gradle
Plugin, let Dependabot's monthly pull request do it instead, so CI checks it first.

## What to install

| Tool | Version | Why |
|---|---|---|
| Android Studio | Rabbit 3 (2026.2.3) or newer, stable channel | Editor, emulator, profiler, network inspector |
| JDK | 21 (the one bundled with Android Studio is fine) | Runs Gradle. AGP 9.5 needs at least JDK 17 |
| Android SDK Platform | API 37 (compileSdk) and API 36 (targetSdk) | Install both from SDK Manager |
| Android SDK Build-Tools | 36.0.0 or newer | Required by AGP 9.5 |
| Android NDK | 28.0.13004108 (installed automatically by Gradle) | HeliBoard's C++ dictionary code |
| Gradle | 9.6.0, via the wrapper (`./gradlew`) | Do not install Gradle yourself |
| Git | any recent version | |
| Node.js | 22 LTS | Only for the cloud word helper in `cloud/` |
| Firebase CLI | latest (`npm install -g firebase-tools`) | Only for running or deploying `cloud/` |
| Python | 3.12+ | Later: matching score script and classifier training (Phase 2) |

Project settings already in the build: Kotlin 2.4.20 (built into AGP 9.5.3), Jetpack Compose
BOM 2026.09.00, compileSdk 37, targetSdk 36, minSdk 26 (Android 8.0), Java 17 bytecode.

## First run

1. Clone the repository:
   ```bash
   git clone https://github.com/ManSanBite/learning-keyboard.git
   cd learning-keyboard
   ```
2. Open the folder in Android Studio (File > Open). Let it sync Gradle. If it asks for a
   missing SDK, accept the install.
3. In **Settings > Build, Execution, Deployment > Build Tools > Gradle**, set Gradle JDK to
   the bundled JDK 21 (or any JDK 17+).
4. Run the `app` configuration on an emulator (Pixel, API 36) or your phone with USB
   debugging turned on.
5. From a terminal, the same checks CI runs:
   ```bash
   ./tools/check-network-usage.sh
   ./gradlew testDebugUnitTest lintDebug assembleDebug
   ```
   The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Testing the keyboard on a phone

Build the keyboard with `./gradlew :keyboard:assembleDebug` (the first build also downloads the
Android NDK, which HeliBoard needs for its C++ dictionary code). Install
`keyboard/app/build/outputs/apk/debug/*.apk`, then on the
phone open **Settings > System > Keyboard > On-screen keyboard > Manage keyboards**, turn the
keyboard on, and pick it with the keyboard switch button while typing. Use a real phone for
typing tests: the emulator does not show how typing feels.

For the Arabic and English goal, add both languages in the keyboard's settings, and keep a
real phone that is about 3 years old and mid-range for speed and memory checks (coding plan:
the highlight check must take under 50 ms).

## Cloud word helper

```bash
cd cloud/functions
npm install
npm test
```
See `cloud/README.md`. No Firebase project is needed for the tests.

## Secrets

Never commit signing keys (`*.jks`, `keystore.properties`), `google-services.json`, or API
keys. They are listed in `.gitignore`. Release signing keys and the cloud AI key go in GitHub
Actions secrets and Firebase secrets when they are needed (Phase 3 and later).
