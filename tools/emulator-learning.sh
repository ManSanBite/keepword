#!/usr/bin/env bash
# Tries the learning features on a running emulator: saves words with the "+ word" button,
# then types sentences that should offer a saved word in place of a typed one.
# Saves screenshots and the keyboard's learning log to learning-test/.
set -u
OUT=learning-test
mkdir -p "$OUT"
IME_PKG=helium314.keyboard.debug
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0

shot() { N=$((N+1)); f=$(printf "%02d-%s.png" "$N" "$1"); adb exec-out screencap -p > "$OUT/$f"; echo "saved $f"; }

# Types text; spaces as %s, as `adb shell input text` needs.
type_text() { adb shell input text "$(printf '%s' "$1" | sed 's/ /%s/g')"; sleep 2.5; }

# Taps the "+ word" button: the yellow pill at the end of the suggestion bar, found by its color.
tap_save_pill() {
  adb exec-out screencap -p > "$OUT/.screen.png"
  local xy
  xy=$(python3 - "$OUT/.screen.png" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert("RGB")
w, h = im.size
xs, ys = [], []
for y in range(h // 2, h, 2):
    for x in range(w // 2, w, 2):
        r, g, b = im.getpixel((x, y))
        if r > 230 and 190 < g < 225 and 80 < b < 125:   # #FFD166 stroke
            xs.append(x); ys.append(y)
if xs:
    print((min(xs) + max(xs)) // 2, (min(ys) + max(ys)) // 2)
PY
)
  if [ -z "$xy" ]; then echo "no save button found"; return 1; fi
  echo "tapping save button at $xy"
  adb shell input tap $xy
  sleep 2
}

clear_field() { adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 60); do adb shell input keyevent KEYCODE_DEL; done; sleep 1; }

adb wait-for-device
unzip -l keyboard/app/build/outputs/apk/debug/*.apk | grep -E "learning/" || echo "no learning assets in the APK"
# keep the screen on and unlocked for the whole test
adb shell svc power stayon true
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 1800000
pip3 install --quiet pillow 2>/dev/null || true
adb install -r -g keyboard/app/build/outputs/apk/debug/*.apk || { echo "keyboard APK did not install"; exit 1; }
adb shell ime enable "$IME_ID"
adb shell ime set "$IME_ID"
adb shell setprop log.tag.Replacement DEBUG
adb shell setprop log.tag.QuickSave DEBUG
adb logcat -c

# The companion app's "Try the keyboard here" box.
adb install -r -g app/build/outputs/apk/debug/*.apk || { echo "app APK did not install"; exit 1; }
adb shell monkey -p org.learningkeyboard.app -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 8
adb shell input tap 540 580  # the text box on a Pixel 6 screen: focus alone does not open the keyboard
sleep 4
shot keyboard-open

# 1) Save "exhausted" with the button.
type_text "exhausted "
shot typed-exhausted
tap_save_pill && shot saved-exhausted
clear_field

# 2) A misspelled word: which fix does the button offer, and what do the suggestions show?
type_text "Purches"
shot typing-purches
type_text " "
shot typed-purches
clear_field

# 3) Save "purchase" by long-pressing it in the suggestions is hard to script, so type a less
#    common word and save it, then check the swap for a sentence.
type_text "I am so tired"
shot typing-tired
type_text " "
shot typed-tired-space
clear_field

type_text "I want to buy"
shot typing-buy
type_text " "
shot typed-buy-space
type_text "a car"
shot typed-buy-a-car

adb logcat -d -s Replacement:V QuickSave:V AndroidRuntime:E > "$OUT/learning-log.txt" || true
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
rm -f "$OUT/.screen.png"
ls -la "$OUT"
cat "$OUT/learning-log.txt"
