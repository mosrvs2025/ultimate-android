#!/usr/bin/env bash
# On a running Wear OS emulator: installs each style, makes it the watch face, and takes two pictures a moment apart, then one at rest.
P=app.ultimate.face; B="adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE"
adb shell settings put global stay_on_while_plugged_in 3; adb shell input keyevent KEYCODE_WAKEUP; sleep 20
bad=0
for i in 0 1 2 3 4; do
  adb uninstall $P > /dev/null 2>&1; adb install -r shots/face-$i.apk || bad=1; sleep 3
  adb logcat -c; $B --es operation set-watchface --es watchFaceId $P; sleep 12
  adb shell input keyevent KEYCODE_WAKEUP; sleep 2
  adb exec-out screencap -p > shots/style-$i-a.png; sleep 2; adb exec-out screencap -p > shots/style-$i-b.png
  $B --es operation current-watchface | tee shots/current-$i.txt; grep -q $P shots/current-$i.txt || bad=1
  adb logcat -d | grep -iE "watchface|wff|dwf|$P" | tail -150 > shots/log-$i.txt
done
adb shell input keyevent KEYCODE_SLEEP; sleep 6; adb exec-out screencap -p > shots/ambient.png
exit $bad
