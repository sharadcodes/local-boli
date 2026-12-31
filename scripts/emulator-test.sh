#!/usr/bin/env bash
# One real dictation on a running emulator: installs the app, lets it download its speech model, speaks a clip and
# checks that the words arrive in the text field. Needs an APK built with -PtestClip. Leaves screenshots in shots/.
# The clip is from John F. Kennedy's inaugural address (public domain).
set -euo pipefail
cd "$(dirname "$0")/.."
apk="$1"
app=in.sharadraj.localboli
data=/data/data/$app
mkdir -p shots

say() { echo "::notice::$*"; }
shot() { adb exec-out screencap -p >"shots/$1.png"; }
screen() { adb exec-out uiautomator dump /dev/tty 2>/dev/null; }
# Taps what has this text or description, waiting for it to appear.
tap() {
  for _ in $(seq 30); do
    at="$(screen | python3 -c '
import re, sys
for node in re.findall(r"<node [^>]*>", sys.stdin.read()):
    if re.search(r"(?:text|content-desc)=\"" + sys.argv[1], node):
        a = list(map(int, re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node).groups()))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
        break' "$1")"
    # shellcheck disable=SC2086
    if [ -n "$at" ]; then adb shell input tap $at; return; fi
    sleep 1
  done
  shot failed
  echo "::error::\"$1\" did not appear"
  exit 1
}

adb root >/dev/null; sleep 3; adb wait-for-device
adb install -r "$apk"
adb shell pm grant $app android.permission.RECORD_AUDIO
adb shell pm grant $app android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $app/.ui.MainActivity
sleep 3; shot welcome
tap "Download"
tap "Next"; sleep 2; shot guide
tap "Skip"
python3 -c '
import array, sys
s = array.array("h", open("scripts/test-clip.s16", "rb").read())
sys.stdout.buffer.write(array.array("f", [x / 32768 for x in s]).tobytes())' >shots/test-clip.f32
adb push shots/test-clip.f32 $data/files/test-clip.f32
adb shell "chmod 644 $data/files/test-clip.f32; restorecon $data/files/test-clip.f32"
rm shots/test-clip.f32
adb shell settings put secure enabled_accessibility_services $app/.service.BoliService
adb shell settings put secure accessibility_enabled 1
tap "Your words appear here"; sleep 3; shot typing
# uiautomator does not show the button, which belongs to an accessibility service, so it is tapped by position.
read -r w h < <(adb shell wm size | tail -1 | grep -oE '[0-9]+x[0-9]+' | tr x ' ')
density="$(adb shell wm density | tail -1 | grep -oE '[0-9]+')"
x=$((w - 32 * density / 160)) y=$((h * 42 / 100 + 26 * density / 160))
# asking uiautomator for the screen can restart accessibility services
sleep 3
adb shell input tap $x $y; sleep 6; shot listening
sleep 6; adb shell input tap $x $y
for _ in $(seq 30); do
  sleep 1
  heard="$(adb shell "cat $data/no_backup/history.json 2>/dev/null" || true)"
  [ -n "$heard" ] && break
done
sleep 1; shot written
adb logcat -d | grep -A12 -E "FATAL EXCEPTION|Fatal signal" | head -30 || true
say "History: $heard"
grep -q "ask not what your country can do for you" <<<"$heard" || { echo "::error::The words were not recognized"; exit 1; }
field="$(screen | grep -oE 'class="android.widget.EditText"[^>]*' | head -1 || true)"
screen | grep -oE 'text="[^"]*country[^"]*"' | head -2 || true
[ "$(screen | grep -oE 'ask not what your country' | wc -l)" -ge 2 ] || { echo "::error::The words did not arrive in the field: $field"; exit 1; }
say "The words arrived in the text field"

# pictures for the README
adb shell input keyevent BACK; sleep 1
adb shell cmd uimode night yes; sleep 4; shot dark
adb shell cmd uimode night no; sleep 3
tap "Button and look"; sleep 2; shot look
