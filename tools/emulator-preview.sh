#!/usr/bin/env bash
# Installs the keyboard debug APK on a running emulator, makes it the active keyboard,
# opens a text field, types a little and saves screenshots + a screen recording to preview/.
set -u
OUT=preview
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "saved $1.png"; }

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk
ls app/build/outputs/apk/debug/*.apk >/dev/null 2>&1 && adb install -r -g app/build/outputs/apk/debug/*.apk

adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
adb shell settings get secure default_input_method

# Open the keyboard's own settings screen.
adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1
sleep 6
shot 01-keyboard-settings
adb shell input keyevent KEYCODE_HOME
sleep 2

# Record the typing part.
adb shell screenrecord --time-limit 40 /sdcard/typing.mp4 &
REC=$!
sleep 1

# Find a screen with a text box: new contact form first, then Settings search.
adb shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact
sleep 6
tap_first_edit() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > "$OUT/ui.xml"
  python3 - "$OUT/ui.xml" <<'PY'
import re, sys
xml = open(sys.argv[1], encoding="utf-8", errors="ignore").read()
for node in re.findall(r"<node [^>]*>", xml):
    if 'class="android.widget.EditText"' in node:
        m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            break
PY
}
XY=$(tap_first_edit)
if [ -z "$XY" ]; then
  echo "no text box in contacts, trying Settings search"
  adb shell input keyevent KEYCODE_BACK
  adb shell am start -a android.settings.APP_SEARCH_SETTINGS || adb shell am start -a android.settings.SETTINGS
  sleep 5
  XY=$(tap_first_edit)
fi
echo "text box at: $XY"
[ -n "$XY" ] && adb shell input tap $XY
sleep 3
shot 02-keyboard-open
adb shell dumpsys input_method | grep -E "mInputShown|mCurMethodId" || true

adb shell input text "I%sam%sso%shappy%sto%ssee%syou"
sleep 3
shot 03-typed-text

# Long-press-free symbol view: switch to the numbers/symbols layer is not scripted;
# just show the end state once more after a pause.
adb shell input text "%sagain"
sleep 3
shot 04-more-text

sleep 3
kill -INT $REC 2>/dev/null; sleep 4
adb pull /sdcard/typing.mp4 "$OUT/typing.mp4" || true
ls -la "$OUT"
