#!/usr/bin/env bash
# Temporary: checks the Gboard-like toolbar, tools panel and settings sections.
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
entry = '    <string name="enabled_subtypes">en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n    <string name="selected_subtype">en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n' + extra + "\n"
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
open_box() {
  for i in 1 2; do
    adb shell am force-stop com.android.settings
    adb shell am start -a android.settings.APP_SEARCH_SETTINGS >/dev/null 2>&1
    sleep 10; adb shell input tap 540 220; sleep 6
    adb shell dumpsys window | grep -q "mInputMethodWindow.*isVisible=true\|mIsImeShowing=true\|imeVisible=true" && break
  done
}
adb wait-for-device
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0
adb install -r -g fix.apk || exit 1
sleep 8
for other in $(adb shell ime list -s | tr -d '\r' | grep -v "$PKG"); do adb shell ime disable "$other"; done
adb shell ime enable "$IME_ID"; adb shell ime set "$IME_ID"
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 8
adb shell input keyevent KEYCODE_HOME
set_prefs ""
open_box; sleep 3; shot 01-empty-box
# grid button at the start of the toolbar (strip is just above the keys)
STRIP_Y=1554
adb shell input tap 60 $STRIP_Y; sleep 2; shot 02-tools-panel
adb shell input tap 60 $STRIP_Y; sleep 2; shot 03-panel-closed
adb shell input text "hello%s"; sleep 3; shot 04-typing
# clipboard via the panel: clear the box first, so the toolbar comes back
for i in $(seq 1 8); do adb shell input keyevent KEYCODE_DEL; done; sleep 2
adb shell input tap 60 $STRIP_Y; sleep 2
adb shell input tap 810 1719; sleep 3; shot 05-clipboard
adb shell input keyevent KEYCODE_BACK; sleep 2
# space bar text changed: the toolbar must stay spread out
set_prefs '    <string name="space_bar_text">hii</string>'
open_box; sleep 3; shot 06-after-space-text
# settings
adb shell am start -n "$PKG/helium314.keyboard.settings.SettingsActivity" >/dev/null 2>&1; sleep 8; shot 07-settings-home
adb shell input swipe 540 1800 540 600 400; sleep 2; shot 08-settings-home-scrolled
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am start -n "$PKG/helium314.keyboard.settings.SettingsActivity" >/dev/null 2>&1; sleep 6
adb shell input tap 540 520; sleep 4; shot 09-section
adb shell input swipe 540 1900 540 500 400; sleep 2; shot 10-section-scrolled
adb shell input swipe 540 1900 540 500 400; sleep 2; shot 11-section-scrolled-more
{
  echo "--- crashes"; adb logcat -d -b crash | grep -A25 "$PKG" | head -60
} > "$OUT/report.txt" 2>&1
ls -la "$OUT"
