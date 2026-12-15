#!/usr/bin/env bash
# Temporary: checks the toolbar, night colours and the "languages on Android's button" switch.
set -u
OUT=preview; mkdir -p "$OUT"
PKG=helium314.keyboard.debug
IME_ID="$PKG/helium314.keyboard.latin.LatinIME"
PREFS=/data/user_de/0/$PKG/shared_prefs/${PKG}_preferences.xml
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "saved $1"; }
open_box() {
  adb shell am force-stop com.android.settings
  adb shell am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null 2>&1
  sleep 6; adb shell input tap 540 220; sleep 6
}
set_prefs() { # extra <...> entries as $1
  adb shell am force-stop "$PKG"
  adb shell run-as "$PKG" cat "$PREFS" > "$OUT/prefs.xml" 2>/dev/null
  python3 - "$OUT/prefs.xml" "$1" <<'PY'
import sys, re
p, extra = sys.argv[1], sys.argv[2]; src = open(p).read()
if "<map" not in src: src = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
for name in ["enabled_subtypes", "selected_subtype"] + re.findall(r'name="([^"]+)"', extra):
    src = re.sub(r'\s*<(string|boolean) name="%s"[^>]*?(/>|>.*?</string>)' % re.escape(name), '', src, flags=re.S)
entry = '    <string name="enabled_subtypes">ar&#167;KeyboardLayoutSet=MAIN:arabic;en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n    <string name="selected_subtype">en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n' + extra + "\n"
src = src.replace("<map>\n", "<map>\n" + entry, 1) if "<map>\n" in src else src.replace("<map />", "<map>\n" + entry + "</map>")
open(p, "w").write(src)
PY
  adb push "$OUT/prefs.xml" /data/local/tmp/p.xml >/dev/null
  adb shell run-as "$PKG" sh -c "'mkdir -p $(dirname $PREFS) && cp /data/local/tmp/p.xml $PREFS'"
  adb shell ime set "$IME_ID"
}
adb wait-for-device
adb install -r -g fix.apk || exit 1
sleep 8
for other in $(adb shell ime list -s | tr -d '\r' | grep -v "$PKG"); do adb shell ime disable "$other"; done
adb shell ime enable "$IME_ID"; adb shell ime set "$IME_ID"
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 8
shot 0-app
adb shell input keyevent KEYCODE_HOME
set_prefs ""
open_box; sleep 5; shot 1-empty-box-toolbar
adb shell input text "I%sfeel%sso%stired"; sleep 3; shot 2-typing
# night mode with forest night colours
adb shell cmd uimode night yes; sleep 3
set_prefs '    <string name="theme_colors_night">forest</string>'
open_box; sleep 4; adb shell input text "hello"; sleep 3; shot 3-night-forest
adb shell cmd uimode night no; sleep 3
# languages on Android's button
set_prefs '    <boolean name="learning_system_languages" value="true" />'
open_box; sleep 6; shot 4-system-languages-on
adb shell dumpsys input_method | grep -iE "subtype|mCurMethodId" | head -30 > "$OUT/4-dumpsys.txt"
# Basic settings page, dark
adb shell cmd uimode night yes; sleep 2
adb shell am start -n "$PKG/helium314.keyboard.settings.SettingsActivity" >/dev/null 2>&1; sleep 6; shot 5-basic-settings
adb shell cmd uimode night no
{
  echo "--- crashes"; adb logcat -d -b crash | grep -A20 "$PKG" | head -40
  echo "--- SystemSubtypes"; adb logcat -d | grep -i "SystemSubtypes" | tail -10
} > "$OUT/report.txt" 2>&1
ls -la "$OUT"
