#!/usr/bin/env bash
# Opens each keyboard page (tools panel, saved words, clipboard, emoji) and records where the keyboard
# sits each time, to catch pages that are a different height. Screenshots and positions go to preview/.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0
say() { echo "$*" | tee -a "$OUT/summary.txt"; }
# where the keyboard starts on screen, as Android sees it
where() { adb shell dumpsys window InputMethod | grep -E "mGivenContentInsets=|mFrame=| frame=" | tr -s ' ' | tr '\r\n' '  ' | cut -c1-400; }
shot() { N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; say "$f: $(where)"; }
tap() { adb shell input tap "$1" "$2"; sleep 2; }

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 5; done
adb shell settings put global hide_error_dialogs 1
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
sleep 45
adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { say "keyboard APK did not install"; exit 1; }
adb install -r -g app/build/outputs/apk/debug/*.apk || { say "app APK did not install"; exit 1; }
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
current() { adb shell settings get secure default_input_method | tr -d '\r'; }
say "keyboard selected: $(current)"
say "android $(adb shell getprop ro.build.version.release | tr -d '\r') | screen $(adb shell wm size | tr -d '\r') $(adb shell wm density | tr -d '\r')"
say "input methods: $(adb shell ime list -a -s | tr '\r\n' '  ')"
adb logcat -c

open_field() {
  adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null
  sleep 8
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  local xy
  xy=$(adb shell cat /sdcard/ui.xml | python3 -c 'import re,sys
x=sys.stdin.read()
m=re.search(r"class=\"android.widget.EditText\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"",x)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None')
  [ -n "$xy" ] && adb shell input tap $xy
  sleep 4
}

tour() {
  # positions for a Pixel 6: the strip is at y 1565, the tools panel tiles start at y 1735
  shot "$1-keyboard"
  tap 65 1565;  shot "$1-toolbar"
  tap 65 1565;  shot "$1-tools-panel"
  tap 275 1735; shot "$1-saved-words"
  adb shell input keyevent KEYCODE_BACK; sleep 2; open_field
  tap 65 1565; tap 65 1565; tap 275 1893; shot "$1-clipboard"
  adb shell input keyevent KEYCODE_BACK; sleep 2; open_field
  tap 65 1565; tap 65 1565; tap 805 1735; shot "$1-emoji"
  adb shell input keyevent KEYCODE_BACK; sleep 2; open_field
  shot "$1-keyboard-again"
}

open_field
tour buttons
# the mic: does it hand over to the phone's voice typing?
tap 65 1565; shot mic-toolbar; tap 1010 1565; sleep 4; shot mic-tapped
say "keyboard after tapping the mic: $(current)"
say "voice screen: $(adb shell dumpsys input_method | grep -m3 -E 'mCurMethodId|mCurId=|mInputShown' | tr -s ' ' | tr '\r\n' '  ')"
adb shell ime set "$IME_ID"; adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural; sleep 6
open_field
tour gestures

adb logcat -d -b crash > "$OUT/crash-log.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
