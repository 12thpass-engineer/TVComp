#!/usr/bin/env bash
# Drives TVComp Mobile with adb, takes screenshots and fails on a crash. Uses made-up data only.
set -u
name=$1
app=com.example.tvcomp.mobile
main=$app/com.example.tvremote.MainActivity
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }

# Taps the element that has this text or description. Prints a warning when it is missing.
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  xy=$(adb shell cat /sdcard/u.xml | python3 -c '
import re, sys
want = sys.argv[1]
for n in re.findall(r"<node [^>]*>", sys.stdin.read()):
    t = re.search(r" text=\"([^\"]*)\"", n)
    if t and t.group(1) == want:
        a = list(map(int, re.search(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n).groups()))
        print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2); break' "$1")
  if [ -z "$xy" ]; then echo "MISSING: $1"; missing=1; return 1; fi
  adb shell input tap $xy; sleep 2
}
missing=0

adb install -r TVComp-Mobile-to-sign.apk
adb logcat -c
adb shell am start -W -n $main | grep -E 'Status|TotalTime'
sleep 4; shot 01-pin
for i in 1 2; do adb shell input text 4826; sleep 2; done
shot 02-home
tap Settings; shot 03-settings; tap Done
tap About; shot 04-about; tap Back
tap 'Add computer'; sleep 1; shot 05-wizard
adb shell input text TestPC; tap Next; sleep 1; shot 06-address
adb shell input text 10.0.2.2; tap Next
adb shell input text tester; tap Next
adb shell input text made-up; sleep 1; shot 07-password; tap Connect
sleep 1; shot 08-home-with-computer
adb shell input keyevent 111 >/dev/null; tap TestPC; sleep 5; shot 09-connecting
adb logcat -d | grep -iE 'UnsatisfiedLink|dlopen|winpr.*Setting up|freerdp' | head -8
adb shell input keyevent 4; sleep 2

if [ "$name" = phone ]; then
  adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1
  sleep 3; shot 10-rotated; adb shell settings put system user_rotation 0; sleep 2
fi
if [ "$name" != old-phone ]; then
  # A second screen, the way DeX-style desktop modes show apps on a monitor.
  adb shell settings put global enable_freeform_support 1
  adb shell settings put global force_desktop_mode_on_external_displays 1
  adb shell settings put global overlay_display_devices 1920x1080/160
  sleep 5
  second=$(adb shell dumpsys display | grep -oE 'mDisplayId=[0-9]+' | grep -oE '[0-9]+' | sort -un | tail -1)
  echo "second display: $second"
  adb shell am force-stop $app
  adb shell am start -W --display "$second" -n $main | grep -E 'Status|Error'
  sleep 4
  adb shell input -d "$second" text 4826; sleep 3
  adb exec-out screencap -p -d "$(adb shell dumpsys SurfaceFlinger --display-id | grep -oE '^Display [0-9]+' | tail -1 | cut -d' ' -f2)" > shots/11-second-screen.png 2>/dev/null
  shot 12-main-while-second
  adb shell dumpsys activity activities | grep -E "Display #|ResumedActivity" | head -8
fi

echo "crashes:"; adb logcat -d -b crash | tail -40
adb logcat -d -b crash | grep -q "$app" && exit 1
[ "$missing" = 0 ]