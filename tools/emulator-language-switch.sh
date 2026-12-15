#!/usr/bin/env bash
# Shows what Android draws under the keyboard for a language/keyboard switch:
# gesture navigation and 3-button navigation, with one keyboard app and with two.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "saved $1"; }

adb wait-for-device
adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { echo "APK did not install"; exit 1; }
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
echo "--- all IMEs:"; adb shell ime list -a -s
OTHER=$(adb shell ime list -a -s | tr -d '\r' | grep -v "$IME_PKG" | head -1)
echo "other IME: $OTHER"

open_box() {
  adb shell am force-stop com.android.settings
  adb shell am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null 2>&1 || adb shell am start -a android.settings.SETTINGS
  sleep 6
  # Settings search box sits at the top; tap it to be sure the keyboard opens.
  adb shell input tap 540 220; sleep 4
}

for nav in gestural threebutton; do
  adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$nav
  sleep 5
  adb shell ime disable "$OTHER" >/dev/null 2>&1
  open_box; shot "$nav-one-keyboard"
  adb shell dumpsys input_method | grep -iE "switcher|mShowImeWithHardKeyboard|NavigationBar" | head -20 > "$OUT/$nav-one-ime-dump.txt"
  [ -n "$OTHER" ] && adb shell ime enable "$OTHER"
  adb shell ime set "$IME_ID"
  open_box; shot "$nav-two-keyboards"
  adb shell dumpsys input_method | grep -iE "switcher|NavigationBar" | head -20 > "$OUT/$nav-two-ime-dump.txt"
done
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
ls -la "$OUT"
