#!/usr/bin/env bash
# Installs the keyboard debug APK on a running emulator and saves screenshots of the
# first-run wizard, every main settings screen (scrolled) and the keyboard while typing.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0

shot() { N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; echo "saved $f"; }

dump() {
  adb shell rm -f /sdcard/ui.xml
  local r; r=$(adb shell uiautomator dump /sdcard/ui.xml 2>&1)
  adb shell cat /sdcard/ui.xml > "$OUT/.ui.xml" 2>/dev/null
  [ -s "$OUT/.ui.xml" ] || echo "ui dump failed: $r"
}

# Prints "x y" for the centre of the first node whose text (or desc) equals $1, or of the
# first EditText when $1 is "EDIT".
find_xy() {
  dump
  python3 - "$OUT/.ui.xml" "$1" <<'PY'
import re, sys, html
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
want = sys.argv[2]
for node in re.findall(r"<node [^>]*>", xml):
    t = html.unescape((re.search(r' text="([^"]*)"', node) or [None, ""])[1])
    d = html.unescape((re.search(r' content-desc="([^"]*)"', node) or [None, ""])[1])
    ok = ('class="android.widget.EditText"' in node) if want == "EDIT" else (t == want or d == want)
    if ok:
        x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
PY
}

tap_text() { local xy; xy=$(find_xy "$1"); [ -z "$xy" ] && { echo "not found: $1"; return 1; }; adb shell input tap $xy; sleep 2; }

scroll_down() { adb shell input swipe 540 1900 540 700 400; sleep 1.5; }

# Screenshots a screen and up to 4 more pages while scrolling changes something.
shoot_scrolled() {
  local name=$1 prev="" cur
  shot "$name"
  for i in 1 2 3 4; do
    prev=$(md5sum < "$OUT/.ui.xml" 2>/dev/null); scroll_down; dump
    cur=$(md5sum < "$OUT/.ui.xml")
    [ "$cur" = "$prev" ] && break
    shot "$name-p$((i+1))"
  done
}

adb wait-for-device
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done

adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk

# 1) First run, as a new user sees it: open the app before the keyboard is enabled.
adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1
sleep 6
shot first-run-wizard
dump; cp "$OUT/.ui.xml" "$OUT/first-run.xml"
tap_text "Enable HeliBoard" || tap_text "Enable in settings" || true
sleep 3
shot system-enable-screen
adb shell am force-stop "$IME_PKG"
adb shell input keyevent KEYCODE_HOME

# 2) Enable and select the keyboard, then walk every settings screen.
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1
sleep 6
dump; cp "$OUT/.ui.xml" "$OUT/after-enable.xml"
shot wizard-after-enable
# Get past whatever the wizard still shows.
for t in "Finished" "Finish" "Close" "Done" "Skip"; do tap_text "$t" && break; done
sleep 2
shoot_scrolled main-settings

for screen in "Languages & Layouts" "Preferences" "Appearance" "Toolbar" "Gesture Typing" \
              "Text correction" "Secondary layouts" "Dictionaries" "Advanced" "About"; do
  adb shell am force-stop "$IME_PKG"
  adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1; sleep 5
  found=0
  for i in 1 2 3; do
    if tap_text "$screen"; then found=1; break; fi
    scroll_down
  done
  [ $found = 1 ] || continue
  slug=$(echo "$screen" | tr 'A-Z &' 'a-z--' | tr -s '-')
  dump; cp "$OUT/.ui.xml" "$OUT/$slug.xml"
  shoot_scrolled "settings-$slug"
done
adb shell am force-stop "$IME_PKG"
adb shell input keyevent KEYCODE_HOME

# 3) The keyboard in use, in a normal text box (new contact form, else Settings search).
adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact
sleep 6
XY=$(find_xy EDIT)
if [ -z "$XY" ]; then
  adb shell input keyevent KEYCODE_BACK
  adb shell am start -a android.settings.APP_SEARCH_SETTINGS || adb shell am start -a android.settings.SETTINGS
  sleep 5; XY=$(find_xy EDIT)
fi
echo "text box at: $XY"
[ -n "$XY" ] && adb shell input tap $XY
sleep 3
shot keyboard-open
adb shell input text "I%sam%sso%shappy%sto%ssee%syou"
sleep 3
shot keyboard-typed
adb shell input text "%sthe%sweath"
sleep 3
shot keyboard-suggestions
adb shell cmd uimode night yes
sleep 4
shot keyboard-dark-mode
adb shell cmd uimode night no

adb logcat -d -b crash > "$OUT/crash-log.txt" || true
adb logcat -d | grep -iE "AndroidRuntime|FATAL|helium314" | tail -300 > "$OUT/app-log.txt" || true
rm -f "$OUT/.ui.xml"
ls -la "$OUT"
