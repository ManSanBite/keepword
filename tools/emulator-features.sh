#!/usr/bin/env bash
# Walks through the new screens and keyboard features on a running emulator: setup, settings, colours,
# tools panel, keyboard height, swipe typing, the mic. Screenshots and results go to preview/.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=${IME_PKG:-io.github.mansanbite.keepword.debug}
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
SETTINGS="$IME_PKG/helium314.keyboard.settings.SettingsActivity"
N=0
say() { echo "$*" | tee -a "$OUT/summary.txt"; }
shot() { clear_dialogs; N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; echo "saved $f"; }
tap() { adb shell input tap "$1" "$2"; sleep "${3:-2}"; }
current() { adb shell settings get secure default_input_method | tr -d '\r'; }

dump() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > "$OUT/.ui.xml" 2>/dev/null; }
# a slow emulator says "System UI isn't responding": answer "Wait", or it takes every tap
clear_dialogs() {
  local i xy
  for i in 1 2 3; do
    xy=$(find_xy Wait); [ -z "$xy" ] && return
    say "answered an 'isn't responding' box"; adb shell input tap $xy; sleep 8
  done
}
# "x y" of the first node whose text or description is $1 ("EDIT": the first text field)
find_xy() {
  dump
  python3 - "$OUT/.ui.xml" "$1" <<'PY'
import html, re, sys
for node in re.findall(r"<node [^>]*>", open(sys.argv[1], encoding="utf-8", errors="ignore").read()):
    t = html.unescape((re.search(r' text="([^"]*)"', node) or [None, ""])[1])
    d = html.unescape((re.search(r' content-desc="([^"]*)"', node) or [None, ""])[1])
    if sys.argv[2] in (t, d) or (sys.argv[2] == "EDIT" and 'class="android.widget.EditText"' in node):
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
}
ui_tap() { local xy; xy=$(find_xy "$1"); [ -z "$xy" ] && { say "not on screen: $1"; return 1; }; adb shell input tap $xy; sleep 2; }
field_text() { dump; python3 -c 'import html,re,sys
x = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
for n in re.findall(r"<node [^>]*>", x):
    if "android.widget.EditText" in n: print(html.unescape(re.search(r" text=\"([^\"]*)\"", n)[1])); break' "$OUT/.ui.xml"; }

page() { adb shell am start --activity-clear-task -n "$SETTINGS" --es learning_page "$1" >/dev/null; sleep 6; }
field() {   # the test app's text box, with the keyboard open
  adb shell am force-stop org.learningkeyboard.app
  adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 7
  local xy; xy=$(find_xy EDIT); [ -n "$xy" ] && adb shell input tap $xy; sleep 4
}
clear_field() { adb shell input keyevent KEYCODE_MOVE_END; adb shell "input keyevent $(printf '67 %.0s' $(seq 1 60))"; sleep 1.5; }

# Swipes over the letters of each word, as one finger would: a monkey script with a point every 12 ms.
swipe_word() {
  python3 - "$1" > "$OUT/.swipe.txt" <<'PY'
import sys, math
rows = [("qwertyuiop", 1716, 58, 107), ("asdfghjkl", 1868, 112, 107), ("zxcvbnm", 2026, 218, 107)]
pos = {k: (x0 + i * step, y) for keys, y, x0, step in rows for i, k in enumerate(keys)}
points = [pos[sys.argv[1][0]]]
for a, b in zip(sys.argv[1], sys.argv[1][1:]):
    (ax, ay), (bx, by) = pos[a], pos[b]
    n = max(1, int(math.hypot(bx - ax, by - ay) / 25))
    points += [(ax + (bx - ax) * i / n, ay + (by - ay) * i / n) for i in range(1, n + 1)]
def event(action, p): return f"DispatchPointer(0,0,{action},{p[0]:.0f},{p[1]:.0f},1,1,-1,1,1,0,0)"
lines = ["type= raw events", "count= 1", "speed= 1.0", "start data >>", event(0, points[0]), "UserWait(30)"]
for p in points[1:]:
    lines += [event(2, p), "UserWait(12)"]
lines += [event(1, points[-1])]
print("\n".join(lines))
PY
  adb push "$OUT/.swipe.txt" /sdcard/swipe.txt >/dev/null
  adb shell monkey -f /sdcard/swipe.txt 1 >/dev/null 2>&1
  sleep 2.5
}

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 5; done
adb shell settings put global hide_error_dialogs 1
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
sleep 90
clear_dialogs
adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { say "keyboard APK did not install"; exit 1; }
adb install -r -g app/build/outputs/apk/debug/*.apk || { say "app APK did not install"; exit 1; }
adb logcat -G 16M
adb logcat -c
# some emulators report a hardware keyboard, which would hide the on-screen one
adb shell settings put secure show_ime_with_hard_keyboard 1
say "android $(adb shell getprop ro.build.version.release | tr -d '\r') | $(adb shell wm size | tr -d '\r') | keyboards: $(adb shell ime list -a -s | tr '\r\n' '  ')"

# ---- first run and setup -----------------------------------------------------------------
adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 8; shot welcome
ui_tap "Get started" && shot setup-1
adb shell ime enable "$IME_ID"
adb shell am start --activity-clear-task -n "$SETTINGS" >/dev/null; sleep 6; shot setup-2
adb shell ime set "$IME_ID"; sleep 3; shot setup-3
say "keyboard selected: $(current)"
ui_tap "Open settings" && shot settings-home
ui_tap "More settings" && { adb shell input swipe 540 1900 540 900 300; sleep 1.5; shot settings-home-more; }

# ---- settings pages ----------------------------------------------------------------------
page preferences; shot page-typing
ui_tap "Show more options" && shot page-typing-more
for p in text_correction gesture_typing appearance toolbar about learning_saved_words; do page $p; shot "page-$p"; done
page learning_colours; shot colours
ui_tap "Background 4"; ui_tap "Keys 5"; ui_tap "Letters 2"; shot colours-changed
field; shot keyboard-own-colours
page learning_colours
adb shell input swipe 540 1900 540 600 300; sleep 1.5
ui_tap "Use the Keepword colours" && shot colours-reset

# ---- a ready-made theme shows on the keys, also with the phone in dark mode --------------
adb shell cmd uimode night yes; sleep 3
page appearance; ui_tap "Colors" && ui_tap "Ocean"; sleep 2
field; shot theme-picked-dark-mode
page learning_colours
adb shell input swipe 540 1900 540 600 300; sleep 1.5
ui_tap "Use the Keepword colours"
adb shell cmd uimode night no; sleep 3

# ---- the keyboard ------------------------------------------------------------------------
# on an empty text box the toolbar is already open, so one tap on the grid opens the tools panel
ime_top() { adb shell dumpsys window InputMethod | grep -m1 -o 'mGivenContentInsets=\[[0-9,]*\]'; }
field; shot keyboard; say "keyboard starts at: $(ime_top)"
tap 65 1565; shot tools-panel; say "tools panel starts at: $(ime_top)"
tap 894 2145; shot tools-more     # "More" is the last card
tap 65 1565                        # the X closes the panel
field; tap 65 1565; tap 186 1749; shot panel-saved-words; say "saved words page starts at: $(ime_top)"
field; tap 249 1565; shot clipboard; say "clipboard starts at: $(ime_top)"
field; tap 486 1565; shot emoji; say "emoji starts at: $(ime_top)"

# ---- swipe typing ------------------------------------------------------------------------
field; clear_field
for w in hello good morning thanks because; do swipe_word "$w"; done
shot swiped
say "SWIPED hello good morning thanks because -> '$(field_text)'"
say "swipe reads: $(adb logcat -d | grep -o 'swipe read in [0-9]* ms: .*' | tr '\n' ';')"

# ---- the mic -----------------------------------------------------------------------------
field; shot mic-toolbar; tap 961 1565 4; shot mic-tapped
say "keyboard after tapping the mic: $(current)"
adb shell ime set "$IME_ID"; sleep 2

# ---- keyboard height (last: it moves the keys) ---------------------------------------------
field; tap 65 1565; tap 540 1749; shot height-bar
# the bar rises a little with each step, so follow it
tap 829 1555 1; tap 829 1525 1; tap 829 1495; shot height-taller; say "after three taller: $(ime_top)"
adb shell input keyevent KEYCODE_BACK; sleep 2
field; shot height-kept; say "reopened: $(ime_top)"
page preferences; shot page-height-setting

adb logcat -d -b crash > "$OUT/crash-log.txt" || true
# if Android stopped our process, say why
adb logcat -d -b all | grep -E -B8 -A3 "Killing [0-9]+:$IME_PKG|Process $IME_PKG .*has died|lowmemorykiller.*$IME_PKG|tombstone|signal [0-9]+ \(SIG" | tail -150 > "$OUT/deaths.txt" || true
say "app process stopped: $(grep -c 'has died' "$OUT/deaths.txt") times"
adb logcat -d | grep -E "AndroidRuntime|FATAL|ANR in|SwipeTyping|$IME_PKG.*(died|crash)" | tail -200 > "$OUT/app-log.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
rm -f "$OUT/.ui.xml" "$OUT/.swipe.txt"
cat "$OUT/summary.txt"
