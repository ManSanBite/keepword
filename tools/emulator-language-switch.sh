#!/usr/bin/env bash
# Temporary check (all subtypes registered): with English + Arabic enabled in the keyboard, does Android's keyboard button
# under the keyboard appear, and does its picker list both languages?
set -u
OUT=preview
mkdir -p "$OUT"
PKG=helium314.keyboard.debug
IME_ID="$PKG/helium314.keyboard.latin.LatinIME"
PREFS=/data/user_de/0/$PKG/shared_prefs/${PKG}_preferences.xml
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "saved $1"; }
open_box() {
  adb shell am force-stop com.android.settings
  adb shell am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null 2>&1
  sleep 6; adb shell input tap 540 220; sleep 6
  adb shell dumpsys input_method | grep -m1 "mCurMethodId" >> "$OUT/current-ime.txt"
}
subtypes() { adb shell dumpsys input_method | grep -iE "subtype|Switcher" | head -40 > "$OUT/$1.txt"; }

adb wait-for-device
adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { echo "APK did not install"; exit 1; }
sleep 10
{
  echo "--- query-services"; adb shell pm query-services -a android.view.InputMethod
  echo "--- package services"; adb shell dumpsys package "$PKG" | grep -iE -A3 "android.view.InputMethod|LatinIME" | head -30
  echo "--- ime list -a"; adb shell ime list -a -s
  echo "--- dumpsys input_method (ours)"; adb shell dumpsys input_method | grep -i -B2 -A2 helium | head -30
  echo "--- logcat"; adb logcat -d | grep -iE "InputMethodInfo|load input method|InputMethodManagerService|InputMethodUtils|helium314" | grep -v SystemServerTiming | tail -40
} > "$OUT/0-diagnostics.txt" 2>&1
cat "$OUT/0-diagnostics.txt"
# Only our keyboard, so Android's button can only be there because of our languages.
for other in $(adb shell ime list -s | tr -d '\r' | grep -v "$PKG"); do adb shell ime disable "$other"; done
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
# Open the app once so it writes its settings file.
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 8
adb shell input keyevent KEYCODE_HOME
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
sleep 5
open_box; shot 1-english-only; subtypes 1-english-only

# Enable English + Arabic in the keyboard's own settings file, as the setup step does.
adb shell am force-stop "$PKG"
adb shell run-as "$PKG" cat "$PREFS" > "$OUT/prefs-before.xml" 2>&1
python3 - "$OUT/prefs-before.xml" "$OUT/prefs-after.xml" <<'PY'
import sys, re
src = open(sys.argv[1]).read()
if "<map" not in src:
    src = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
src = re.sub(r'\s*<string name="enabled_subtypes">.*?</string>', '', src, flags=re.S)
entry = '    <string name="enabled_subtypes">ar&#167;KeyboardLayoutSet=MAIN:arabic;en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n'
src = src.replace("<map>\n", "<map>\n" + entry, 1) if "<map>\n" in src else src.replace("<map />", "<map>\n" + entry + "</map>")
open(sys.argv[2], "w").write(src)
PY
adb push "$OUT/prefs-after.xml" /data/local/tmp/p.xml
adb shell run-as "$PKG" sh -c "'mkdir -p $(dirname $PREFS) && cp /data/local/tmp/p.xml $PREFS'"
adb shell run-as "$PKG" cat "$PREFS" > "$OUT/prefs-check.xml"
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
open_box; sleep 2; shot 2-english-arabic; subtypes 2-english-arabic
# Tap Android's keyboard button (bottom right of the bar under the keyboard).
adb shell input tap 918 2336; sleep 3; shot 3-after-tapping-button; subtypes 3-after-tapping-button
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton
sleep 5; open_box; shot 4-three-button-nav
adb logcat -d | grep -iE "SystemSubtypes|helium314|LatinIME|InputMethodManagerService" | tail -50 > "$OUT/log.txt"
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
ls -la "$OUT"
