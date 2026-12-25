#!/usr/bin/env bash
# Tries the saved-word brain on a running emulator: saves words with the "+ word" button, types
# messages key by key, taps what the bar offers and reads back the text field. Results, screenshots
# and logs go to brain-test/.
set -u
OUT=brain-test
mkdir -p "$OUT"
IME_PKG=${IME_PKG:-io.github.mansanbite.keepword.debug}
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0

say() { echo "$*" | tee -a "$OUT/summary.txt"; }
shot() { N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; echo "saved $f"; }

# The text field of the companion app: prints "x y text".
field() {
  adb shell rm -f /sdcard/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > "$OUT/.ui.xml" 2>/dev/null
  python3 - "$OUT/.ui.xml" <<'PY'
import html, re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
for node in re.findall(r"<node [^>]*>", xml):
    if 'class="android.widget.EditText"' in node:
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2, html.unescape(re.search(r' text="([^"]*)"', node).group(1)))
        break
PY
}
field_text() { field | cut -d' ' -f3-; }

# Types by tapping the keys, like a person. Key centres are for HeliBoard's QWERTY on a Pixel 6.
type_text() {
  local cmds
  cmds=$(python3 - "$1" <<'PY'
import sys
rows = [("qwertyuiop", 1716, 58, 107), ("asdfghjkl", 1868, 112, 107), ("zxcvbnm", 2026, 218, 107)]
pos = {" ": (592, 2180)}
for keys, y, x0, step in rows:
    for i, k in enumerate(keys):
        pos[k] = (x0 + i * step, y)
print(";".join(f"input tap {pos[c][0]} {pos[c][1]}" for c in sys.argv[1].lower() if c in pos))
PY
)
  adb shell "$cmds"
  sleep 4
}

# Taps something gold in the suggestion bar. $1: save (the "+ word" button, at the right end),
# offer (the offered word, in the left slot) or confirm (the right-most gold button of the review row).
# Fails if there is none. The toolbar's gold icons are narrower than any of these.
tap_yellow() {
  adb exec-out screencap -p > "$OUT/.screen.png"
  local xy
  xy=$(python3 - "$OUT/.screen.png" "$1" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB")
w, h = im.size
kind = sys.argv[2]
def gold(r, g, b): return r > 230 and 190 < g < 225 and 80 < b < 125          # #FFD166
columns = {}
for y in range(1480, 1660, 2):          # the suggestion bar, just above the top row of keys
    for x in range(130, w, 2):
        if gold(*im.getpixel((x, y))):
            columns.setdefault(x, []).append(y)
groups = []
for x in sorted(columns):
    if groups and x - groups[-1][-1] <= 40:
        groups[-1].append(x)
    else:
        groups.append([x])
groups = [g for g in groups if g[-1] - g[0] >= 70]
if kind == "save":
    groups = [g for g in groups if g[-1] > w - 200]
if kind == "offer":
    groups = [g for g in groups if g[0] < 420 and g[-1] < w - 200]
if groups:
    g = groups[-1] if kind != "offer" else groups[0]
    ys = [y for x in g for y in columns[x]]
    print((g[0] + g[-1]) // 2, (min(ys) + max(ys)) // 2)
PY
)
  if [ -z "$xy" ]; then return 1; fi
  echo "tapping $1 at $xy"
  adb shell input tap $xy
  sleep 2
}

# deletes on both sides of the cursor (67 is delete, 112 forward delete)
clear_field() { adb shell input keyevent KEYCODE_MOVE_END; adb shell "input keyevent $(printf '67 %.0s' $(seq 1 80)) $(printf '112 %.0s' $(seq 1 10))"; sleep 2; }

save_word() {
  clear_field
  type_text "$1 "
  shot "save-offer-$1"
  if tap_yellow save; then
    sleep 1.5; shot "saved-$1"; say "SAVE $1: tapped '+ word'"
  else
    shot "nosave-$1"; say "SAVE $1: FAILED, no '+ word' button"
  fi
  sleep 8   # let the first answer load the model
}

# try <name> <message> : type it, take the offer if there is one, and report the text field.
try() {
  clear_field
  type_text "$2"
  sleep 3
  shot "$1-typed"
  say "TRY $1: typed -> '$(field_text)'"
  if tap_yellow offer; then
    shot "$1-review"
    if tap_yellow confirm; then
      sleep 1; shot "$1-replaced"
      say "  offer taken -> '$(field_text)'"
    else
      say "  tapped the offer but found no button to confirm"
    fi
  else
    say "  nothing offered"
  fi
}

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 5; done
adb shell settings put global hide_error_dialogs 1   # a slow emulator's "not responding" boxes would cover the screen
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put secure show_ime_with_hard_keyboard 1   # Android 16 and newer emulators hide the keyboard otherwise
adb shell settings put system screen_off_timeout 1800000
pip3 install --quiet pillow 2>/dev/null || true
sleep 45   # let the freshly booted system settle

KEYBOARD_APK=${KEYBOARD_APK:-$(ls keyboard/app/build/outputs/apk/debug/*.apk)}
adb install -r -g "$KEYBOARD_APK" || { say "keyboard APK did not install"; exit 1; }
adb install -r -g app/build/outputs/apk/debug/*.apk || { say "app APK did not install"; exit 1; }
# the welcome screen of a fresh install, before the keyboard is switched on
adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 12; shot welcome
adb shell input keyevent KEYCODE_HOME
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
adb logcat -G 16M
adb logcat -c

adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 10
read -r fx fy _ <<<"$(field)"
if [ -z "${fx:-}" ]; then shot no-field; say "FAILED: the text field was not found"; else adb shell input tap "$fx" "$fy"; fi
sleep 6
shot keyboard-open
say "keyboard in use: $(adb shell settings get secure default_input_method | tr -d '\r')"

clear_field
type_text "pack my box with five dozen liquor jugs"
say "KEY CHECK (expect the pangram): '$(field_text)'"
shot key-check

# three starter words are saved on a new install; open the panel's list to see them
adb shell input tap 65 1565; sleep 1.5; adb shell input tap 65 1565; sleep 2; shot tools-panel
adb shell input tap 186 1749; sleep 2; shot starter-words
adb shell input tap 65 1565; sleep 1
adb shell input tap "$fx" "$fy"; sleep 3

save_word brief
save_word assist      # a formal word: the bar should say so

try tired   "i am so tired after work today"
try quiet   "i am tired of this argument"
try typo    "im so hangry since yesterday"
try formal  "can you help me with my homework"
try middle  "i was so hungry that i ate two meals"
try ending  "im so tired"              # the word to replace is the last thing typed

try brief   "the meeting was short and useful"

# the X in the review row: the offer goes away and stays away for this message
clear_field
type_text "i am so tired"
sleep 3
if tap_yellow offer; then
  shot skip-review
  adb shell input tap 1030 1565; sleep 2; shot skipped
  if tap_yellow offer; then say "SKIP: FAILED, still offered after the X"; else
    type_text " today"; sleep 3; shot skipped-typing-on
    if tap_yellow offer; then say "SKIP: FAILED, offered again while typing on"; else say "SKIP: the X removed the offer and it stayed away"; fi
  fi
else
  say "SKIP: nothing was offered, so the X could not be tried"
fi

# the app's Saved words page: add a word, remove one, turn explanations off
page() { adb shell am start -n "$IME_PKG/helium314.keyboard.settings.SettingsActivity" --es learning_page "$1" >/dev/null; sleep 6; }
ui_tap() {   # taps the first thing on screen whose text or description is $1
  adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > "$OUT/.ui.xml"
  local xy
  xy=$(python3 - "$OUT/.ui.xml" "$1" <<'PY'
import html, re, sys
for node in re.findall(r"<node [^>]*>", open(sys.argv[1], encoding="utf-8", errors="ignore").read()):
    t = html.unescape((re.search(r' text="([^"]*)"', node) or [None, ""])[1])
    d = html.unescape((re.search(r' content-desc="([^"]*)"', node) or [None, ""])[1])
    if sys.argv[2] in (t, d) or (sys.argv[2] == "EDIT" and 'class="android.widget.EditText"' in node):
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  [ -z "$xy" ] && { say "not on screen: $1"; return 1; }
  adb shell input tap $xy; sleep 2
}
page learning_saved_words; shot app-saved-words
ui_tap EDIT && { adb shell input text grumpy; sleep 1; adb shell input keyevent KEYCODE_ENTER; sleep 2; shot app-added; }
adb shell input keyevent KEYCODE_BACK; sleep 2   # close the keyboard, which covers the lower rows
ui_tap "Delete starving" && shot app-removed
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
if adb shell cat /sdcard/ui.xml | grep -q 'text="starving"'; then say "REMOVE: FAILED, starving is still listed"; else say "REMOVE: starving was removed"; fi
ui_tap "Explain after a swap" && { say "explanations switched off"; shot app-explanations-off; }
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 6
adb shell input tap "$fx" "$fy"; sleep 4
try no-why "i am so tired after work"       # swaps, but no "why" line now

# password box: nothing may be offered or saved there
adb shell am force-stop org.learningkeyboard.app
adb shell am start -n org.learningkeyboard.app/.MainActivity --ez password true >/dev/null; sleep 8
adb shell input tap "$fx" "$fy"; sleep 4
type_text "i am so tired"; sleep 3; shot password-box
if tap_yellow offer || tap_yellow save; then say "PASSWORD: FAILED, something was offered"; else say "PASSWORD: nothing offered in the password box"; fi

adb shell am force-stop org.learningkeyboard.app
adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 6
adb shell input tap "$fx" "$fy"; sleep 4

# explanations back on for the Arabic check
page learning_saved_words; ui_tap "Explain after a swap" || say "could not switch explanations back on"
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 6
adb shell input tap "$fx" "$fy"; sleep 4

# the explanation in English, then in Arabic with the button at the end of the bar
clear_field; type_text "i am so tired today"; sleep 3
if tap_yellow offer && tap_yellow confirm; then
  sleep 1; shot why-english
  adb shell input tap 1022 1565; sleep 1; shot why-arabic
  say "ARABIC WHY: screenshots why-english and why-arabic"
else
  say "ARABIC WHY: nothing was offered"
fi

# pause from the tools panel: nothing is offered; resume brings it back. The keyboard's buttons are not
# in the screen dump, so they are tapped where they are on a Pixel 6: grid button (twice), More, then
# Pause/Resume, which takes More's place
pause_button() { adb shell input tap 65 1565; sleep 1; adb shell input tap 65 1565; sleep 2; adb shell input tap 890 2112; sleep 2; shot "$1"; adb shell input tap 890 2112; sleep 2; }
type_text " "
pause_button pause-panel
adb shell input tap 65 1565; sleep 1; adb shell input tap "$fx" "$fy"; sleep 2
clear_field; type_text "i am so tired today"; sleep 3; shot paused-typing
if tap_yellow offer; then say "PAUSE: FAILED, something was offered while paused"; else say "PAUSE: nothing offered while paused"; fi
pause_button resume-panel
adb shell input tap 65 1565; sleep 1; adb shell input tap "$fx" "$fy"; sleep 2
try resumed "i am so tired"

# the app's new pages
adb shell input keyevent KEYCODE_HOME; sleep 2
page learning_browse; shot find-words
ui_tap "Stronger words" && shot find-words-stronger
ui_tap "+" && shot find-words-added
page learning_progress; shot progress
adb shell input swipe 540 1900 540 600 300; sleep 2; shot progress-lower
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > "$OUT/.ui.xml"
say "PROGRESS page text: $(grep -o 'text="[^"]*"' "$OUT/.ui.xml" | sed 's/text=//' | tr '\n' ' ' | cut -c1-400)"

# "Save to Keepword" from another app's selected text
adb shell am start -a android.intent.action.PROCESS_TEXT -t text/plain --es android.intent.extra.PROCESS_TEXT reluctant -n "$IME_PKG/helium314.keyboard.latin.learning.SaveWordActivity" >/dev/null
sleep 6; shot save-from-app
ui_tap "Add" && say "SAVE FROM APP: saved reluctant"
page learning_saved_words; shot saved-after-share
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
if adb shell cat /sdcard/ui.xml | grep -q 'text="reluctant"'; then say "SAVE FROM APP: reluctant is in the list"; else say "SAVE FROM APP: FAILED, not in the list"; fi

# the app in Arabic (Android 13 and newer choose a language per app)
adb shell cmd locale set-app-locales "$IME_PKG" --locales ar
sleep 3
page learning_saved_words; shot arabic-saved-words
page learning_progress; shot arabic-progress
page settings; shot arabic-settings
adb shell cmd locale set-app-locales "$IME_PKG" --locales en
adb shell input keyevent KEYCODE_HOME; sleep 2

adb shell dumpsys meminfo "$IME_PKG" > "$OUT/memory.txt" 2>/dev/null
say "keyboard memory: $(grep -m1 -E 'TOTAL( PSS)?' "$OUT/memory.txt" | tr -s ' ')"
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
adb logcat -d | grep -E " Brain |Brain:|AndroidRuntime|FATAL|ANR in|$IME_PKG.*(died|crash)|onnxruntime|Replacement|QuickSave" | tail -400 > "$OUT/learning-log.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
say "brain ready: $(grep -m1 -o 'brain ready in [0-9]* ms' "$OUT/learning-log.txt" || echo 'no line')"
say "brain answers (ms): $(grep -o 'looked in [0-9]* ms' "$OUT/learning-log.txt" | awk '{print $3}' | tr '\n' ' ')"
rm -f "$OUT/.screen.png" "$OUT/.ui.xml"
cat "$OUT/summary.txt"
