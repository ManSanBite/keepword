#!/usr/bin/env bash
# Opens each keyboard page (tools panel, saved words, clipboard, emoji, height bar) and records where
# the keyboard starts each time: a page of another height moves it. Also shows whether a page runs
# under the navigation bar (look at the screenshots). Results go to preview/.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=${IME_PKG:-io.github.mansanbite.keepword.debug}
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0
say() { echo "$*" | tee -a "$OUT/summary.txt"; }
ime_top() { adb shell dumpsys window InputMethod | grep -m1 -o 'mGivenContentInsets=\[[0-9,]*\]' | grep -o '[0-9]*\]' | head -1 | tr -d ']'; }
shot() { N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; say "$f: keyboard starts at $(ime_top)"; }
tap() { adb shell input tap "$1" "$2"; sleep 2; }
current() { adb shell settings get secure default_input_method | tr -d '\r'; }
state() { adb shell dumpsys input_method | grep -E 'mInputShown|mImeWindowVis|mShowRequested|mHardKeyboard|mShowImeWithHardKeyboard|mIsInputViewShown' | tr -s ' ' | tr '\r\n' ' '; }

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
adb logcat -G 16M
adb logcat -c
say "android $(adb shell getprop ro.build.version.release | tr -d '\r') | $(adb shell wm size | tr -d '\r') | keyboard: $(current)"

field() {
  adb shell am force-stop org.learningkeyboard.app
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

field; shot keyboard
say "state: $(state) | show with hardware keyboard: $(adb shell settings get secure show_ime_with_hard_keyboard | tr -d '\r')"
# some emulators report a hardware keyboard, which hides the on-screen one; ask Android to show it anyway
adb shell settings put secure show_ime_with_hard_keyboard 1
field; shot keyboard-forced
say "state: $(state)"
tap 65 1565; shot tools-panel           # on an empty box the toolbar is open: the grid opens the panel
tap 186 1749; shot saved-words
field; tap 249 1565; shot clipboard
field; tap 486 1565; shot emoji
field; tap 65 1565; tap 540 1749; shot height-bar
adb shell input keyevent KEYCODE_BACK; sleep 2
field; shot keyboard-again

adb logcat -d -b crash > "$OUT/crash-log.txt" || true
adb logcat -d | grep -E "helium314|LatinIME|KeyboardSwitcher|InputMethodService|AndroidRuntime" | grep -E " [EW] " | tail -80 > "$OUT/warnings.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
