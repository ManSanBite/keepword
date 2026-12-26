#!/usr/bin/env bash
# Checks beyond the main test, on a running emulator: a phone set to Arabic, typing in Arabic and in
# English, a long message, and a long run of random taps looking for crashes. Results go to extra-test/.
set -u
OUT=${OUT:-extra-test}
mkdir -p "$OUT"
IME_PKG=${IME_PKG:-io.github.mansanbite.keepword}
IME_ID="$IME_PKG/helium314.keyboard.latin.LatinIME"
N=0
. "$(dirname "$0")/emulator-lib.sh"

# Arabic letters on the first two rows of the Arabic layout (11 keys each, Pixel 6).
type_ar() {
  local cmds
  cmds=$(python3 - "$1" <<'PY'
import sys
rows = [("ضصثقفغعهخحج", 1716), ("شسيبلاتنمكط", 1868)]
pos = {" ": (648, 2180)}
for keys, y in rows:
    for i, k in enumerate(keys):
        pos[k] = (round(49 + i * 98.2), y)
print(";".join(f"input tap {pos[c][0]} {pos[c][1]}" for c in sys.argv[1] if c in pos))
PY
)
  adb shell "$cmds"
  sleep 4
}
globe() { adb shell input tap 324 2180; sleep 3; }

# Changes the phone's language and restarts Android so that everything sees it.
set_language() {
  adb shell settings put system system_locales "$1"
  adb shell setprop persist.sys.locale "$1"
  adb shell setprop sys.boot_completed 0
  adb shell stop
  adb shell start
  sleep 10
  until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 5; done
  sleep 40
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
  adb shell settings put secure show_ime_with_hard_keyboard 1
}

install() {
  adb install -r -g "$KEYBOARD_APK" || { say "keyboard APK did not install"; exit 1; }
  adb install -r -g app/build/outputs/apk/debug/*.apk || { say "app APK did not install"; exit 1; }
}

# The welcome screens, as a new user sees them. $1, $2: the two button texts; $3: name for screenshots.
welcome() {
  adb shell monkey -p "$IME_PKG" -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 15; shot "$3-welcome"
  adb shell ime enable "$IME_ID"
  adb shell ime set "$IME_ID"
  ui_tap "$1"
  ui_tap "$2"; sleep 5; adb shell input keyevent KEYCODE_BACK; sleep 5; shot "$3-done"
}

# The practice app with an empty text field and the keyboard open.
practice() {
  adb shell am force-stop org.learningkeyboard.app
  adb shell am start -n org.learningkeyboard.app/.MainActivity >/dev/null; sleep 6
  read -r fx fy _ <<<"$(field)"
  if [ -n "${fx:-}" ]; then adb shell input tap "$fx" "$fy"; else say "  (the text field was not found)"; fi
  sleep 4
}

adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 5; done
adb root; sleep 5; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
pip3 install --quiet pillow 2>/dev/null || true
adb logcat -G 16M
sleep 30
adb logcat -c
KEYBOARD_APK=${KEYBOARD_APK:-$(ls keyboard/app/build/outputs/apk/debug/*.apk)}

# 1. a phone that is set to Arabic only
adb shell ime reset >/dev/null
adb uninstall "$IME_PKG" >/dev/null 2>&1
set_language ar-EG
install
say "ARABIC PHONE (language $(adb shell getprop persist.sys.locale | tr -d '\r'))"
welcome "بدء الاستخدام" "تفعيل في الإعدادات" arabic-phone
adb shell input keyevent KEYCODE_HOME; sleep 2
practice; shot arabic-phone-keyboard
type_text "hello"
say "  the places of h e l l o type, at first: '$(field_text)'"
globe; practice; shot arabic-phone-after-globe
type_text "hello"
say "  and after the globe key: '$(field_text)'"
case "$(field_text)" in *[a-z]*) ;; *) globe ;; esac   # English for the next check
practice
type_text "i am so tired today"; sleep 3; shot arabic-phone-typed
if tap_yellow offer && tap_yellow confirm; then
  sleep 1; shot arabic-phone-replaced
  say "  offer in English on the Arabic phone -> '$(field_text)'"
else
  say "  nothing offered in English on the Arabic phone: '$(field_text)'"
fi
globe; practice; type_ar "انا تعبان"; shot arabic-phone-arabic-typed
say "  Arabic typing (expect انا تعبان): '$(field_text)'"
if tap_yellow offer; then say "  FAILED? something was offered for Arabic words"; else say "  nothing offered for Arabic words"; fi

# 2. a phone set to English, with the Arabic keyboard added from the welcome screen
adb shell ime reset >/dev/null
adb uninstall "$IME_PKG" >/dev/null
set_language en-US
install
say "ENGLISH PHONE, Arabic added from the welcome screen"
welcome "Get started" "Enable in Settings" english-phone
ui_tap "Add the Arabic keyboard" && shot english-phone-added
adb shell input keyevent KEYCODE_HOME; sleep 2
practice; shot english-with-globe
type_text "pack my box"
say "  English typing: '$(field_text)'"
practice; globe; shot arabic-layout
type_ar "انا تعبان"; shot arabic-typed
say "  Arabic typing (expect انا تعبان): '$(field_text)'"
if tap_yellow offer; then say "  FAILED? something was offered for Arabic words"; else say "  nothing offered for Arabic words"; fi
globe
type_text " i am so tired"; sleep 3; shot mixed-typed
if tap_yellow offer && tap_yellow confirm; then
  sleep 1; shot mixed-replaced
  say "  English after Arabic, offer taken -> '$(field_text)'"
else
  say "  English after Arabic: nothing offered, text '$(field_text)'"
fi

# 3. a long message, typed with the English keyboard
practice
type_text "hello"
case "$(field_text)" in *[a-z]*) ;; *) globe ;; esac
practice
for _ in 1 2 3 4 5 6 7; do adb shell input text "Yesterday%swe%shad%sa%smeeting%swith%sthe%snew%smanager%sabout%sthe%ssummer%splans.%s"; done
sleep 3
type_text "i am so tired"; sleep 3; shot long-typed
say "LONG MESSAGE: $(field_text | wc -m) characters"
if tap_yellow offer && tap_yellow confirm; then
  sleep 1; shot long-replaced
  say "  offer taken at the end -> '...$(field_text | tail -c 45)'"
else
  say "  nothing offered at the end"
fi

# 4. random taps, swipes and long presses all over the keyboard
practice
pid=$(adb shell pidof "$IME_PKG" | tr -d '\r')
restarts=0
for round in $(seq 1 25); do
  adb shell 'i=0; while [ $i -lt 80 ]; do
    r=$((RANDOM % 100)); x=$((RANDOM % 1080)); y=$((1520 + RANDOM % 760))
    if [ $r -lt 82 ]; then input tap $x $y
    elif [ $r -lt 94 ]; then input swipe $x $y $((RANDOM % 1080)) $((1520 + RANDOM % 760)) $((60 + RANDOM % 240))
    else input swipe $x $y $x $y 700; fi
    i=$((i + 1)); done'
  now=$(adb shell pidof "$IME_PKG" | tr -d '\r')
  [ "$now" = "$pid" ] || { restarts=$((restarts + 1)); say "  restart seen in round $round"; pid=$now; shot "restart-$round"; }
  adb shell input keyevent KEYCODE_HOME; sleep 1
  adb shell ime set "$IME_ID" >/dev/null
  practice
done
shot stress-end
type_text "still here"
case "$(field_text)" in *[a-z]*) ;; *) globe; practice; type_text "still here" ;; esac
say "STRESS: 2000 random taps, swipes and long presses; keyboard restarts: $restarts"
say "  typing afterwards: '$(field_text)'"

adb shell dumpsys meminfo "$IME_PKG" > "$OUT/memory.txt" 2>/dev/null
say "keyboard memory: $(grep -m1 -E 'TOTAL( PSS)?' "$OUT/memory.txt" | tr -s ' ')"
adb logcat -d -b crash > "$OUT/crash-log.txt" || true
adb logcat -d | grep -E "AndroidRuntime|FATAL|ANR in|$IME_PKG.*(died|crash)" | tail -200 > "$OUT/learning-log.txt" || true
say "crash log lines: $(grep -c . "$OUT/crash-log.txt")"
say "keyboard not responding: $(grep -c "ANR in $IME_PKG" "$OUT/learning-log.txt")"
rm -f "$OUT/.screen.png" "$OUT/.ui.xml"
cat "$OUT/summary.txt"
