#!/usr/bin/env bash
# Temporary: runs two keyboard builds the way a user would (upgrade from what they had, then type)
# and saves screenshots plus how often the keyboard process restarted.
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
run() { # $1 label, $2 apk
  local L=$1
  adb logcat -c
  adb install -r -g "$2" || { echo "$L did not install"; return; }
  sleep 8
  for other in $(adb shell ime list -s | tr -d '\r' | grep -v "$PKG"); do adb shell ime disable "$other"; done
  adb shell ime enable "$IME_ID"; adb shell ime set "$IME_ID"
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 8
  adb shell input keyevent KEYCODE_HOME
  # English + Arabic, as after the setup step
  adb shell am force-stop "$PKG"
  adb shell run-as "$PKG" cat "$PREFS" > "$OUT/$L-prefs.xml" 2>/dev/null
  python3 - "$OUT/$L-prefs.xml" <<'PY'
import sys, re
p = sys.argv[1]; src = open(p).read()
if "<map" not in src: src = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
src = re.sub(r'\s*<string name="enabled_subtypes">.*?</string>', '', src, flags=re.S)
entry = '    <string name="enabled_subtypes">ar&#167;KeyboardLayoutSet=MAIN:arabic;en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n    <string name="selected_subtype">en-US&#167;KeyboardLayoutSet=MAIN:qwerty</string>\n'
src = src.replace("<map>\n", "<map>\n" + entry, 1) if "<map>\n" in src else src.replace("<map />", "<map>\n" + entry + "</map>")
open(p, "w").write(src)
PY
  adb push "$OUT/$L-prefs.xml" /data/local/tmp/p.xml >/dev/null
  adb shell run-as "$PKG" sh -c "'mkdir -p $(dirname $PREFS) && cp /data/local/tmp/p.xml $PREFS'"
  adb shell ime set "$IME_ID"
  open_box; shot "$L-1-open"
  sleep 15; shot "$L-2-after-15s"
  adb shell input text "I%sfeel%sso%sexhausted%stoday%s"; sleep 3; shot "$L-3-typed"
  adb shell input text "serendipity"; sleep 3; shot "$L-4-new-word"
  {
    echo "current IME: $(adb shell dumpsys input_method | grep -m1 mCurMethodId)"
    echo "process starts: $(adb logcat -d | grep -cE "Start proc [0-9]+:$PKG")"
    echo "process deaths: $(adb logcat -d | grep -ciE "Process $PKG \(pid [0-9]+\) has died|Killing [0-9]+:$PKG")"
    echo "--- crashes"; adb logcat -d -b crash | grep -A20 "$PKG" | head -40
    echo "--- IMM"; adb logcat -d | grep -iE "InputMethodManagerService|$PKG" | grep -iE "died|kill|restart|unbind|bind|subtype|crash|ANR" | tail -40
  } > "$OUT/$L-report.txt" 2>&1
  cat "$OUT/$L-report.txt" | head -5
}
adb wait-for-device
run main main.apk
adb uninstall "$PKG"
run fix fix.apk
ls -la "$OUT"
