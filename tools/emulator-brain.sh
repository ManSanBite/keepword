#!/usr/bin/env bash
# Tries the saved-word brain on a running emulator: saves words with the "+ word" button, types
# messages key by key, taps what the bar offers and reads back the text field. Results, screenshots
# and logs go to brain-test/.
set -u
OUT=brain-test
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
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

# Taps something yellow in the suggestion bar. $1: save (the "+ word" button), offer (the offered
# word, a pale yellow) or confirm (the right-most pale yellow button). Fails if there is none.
tap_yellow() {
  adb exec-out screencap -p > "$OUT/.screen.png"
  local xy
  xy=$(python3 - "$OUT/.screen.png" "$1" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB")
w, h = im.size
kind = sys.argv[2]
def save(r, g, b): return r > 230 and 190 < g < 225 and 80 < b < 125          # #FFD166, the button's outline
def pale(r, g, b): return r - b > 35 and g - b > 22 and not save(r, g, b)     # the same colour, see-through
match = save if kind == "save" else pale
columns = {}
for y in range(1480, 1660, 2):          # the suggestion bar, just above the top row of keys
    for x in range(0, w, 2):
        if match(*im.getpixel((x, y))):
            columns.setdefault(x, []).append(y)
groups = []
for x in sorted(columns):
    if groups and x - groups[-1][-1] <= 24:
        groups[-1].append(x)
    else:
        groups.append([x])
groups = [g for g in groups if g[-1] - g[0] >= 30]
if groups:
    g = groups[-1] if kind == "confirm" else max(groups, key=len)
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
adb shell settings put system screen_off_timeout 1800000
pip3 install --quiet pillow 2>/dev/null || true
sleep 45   # let the freshly booted system settle

adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { say "keyboard APK did not install"; exit 1; }
adb install -r -g app/build/outputs/apk/debug/*.apk || { say "app APK did not install"; exit 1; }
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

save_word exhausted
save_word starving
save_word assist      # a formal word: the bar should say so

try tired   "i am so tired after work today"
try quiet   "i am tired of this argument"
try typo    "im so hangry since yesterday"
try formal  "can you help me with my homework"
try middle  "i was so hungry that i ate two meals"
try ending  "im so tired"              # the word to replace is the last thing typed

adb shell dumpsys meminfo "$IME_PKG" > "$OUT/memory.txt" 2>/dev/null
say "keyboard memory: $(grep -m1 -E 'TOTAL( PSS)?' "$OUT/memory.txt" | tr -s ' ')"
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
adb logcat -d | grep -E " Brain |Brain:|AndroidRuntime|FATAL|ANR in|$IME_PKG.*(died|crash)|onnxruntime|Replacement|QuickSave" | tail -400 > "$OUT/learning-log.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
say "brain ready: $(grep -m1 -o 'brain ready in [0-9]* ms' "$OUT/learning-log.txt" || echo 'no line')"
say "brain answers (ms): $(grep -o 'looked in [0-9]* ms' "$OUT/learning-log.txt" | awk '{print $3}' | tr '\n' ' ')"
rm -f "$OUT/.screen.png" "$OUT/.ui.xml"
cat "$OUT/summary.txt"
