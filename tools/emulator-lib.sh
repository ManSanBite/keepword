# Helpers for the emulator checks (sourced by emulator-brain.sh and emulator-extra.sh). They read OUT,
# IME_PKG and the shot counter N from the script that sources them.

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
