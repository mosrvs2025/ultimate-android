#!/usr/bin/env bash
# On a running Wear OS emulator: installs each style, makes it the watch face, and takes two pictures a moment apart, then one at rest.
P=app.ultimate.face; B="adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE"
# On a charger the watch shows its own charging screen over the face, so take it off the charger.
adb shell dumpsys battery unplug; adb shell dumpsys battery set level 72; adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP; sleep 20
bad=0
for i in 1 2 3 4 5 6 7 8; do
  adb uninstall $P > /dev/null 2>&1; adb install -r shots/face-$i.apk || bad=1; sleep 3
  adb logcat -c; $B --es operation set-watchface --es watchFaceId $P; sleep 8
  adb shell input keyevent KEYCODE_WAKEUP; sleep 5
  adb exec-out screencap -p > shots/style-$i-a.png; sleep 2; adb exec-out screencap -p > shots/style-$i-b.png
  $B --es operation current-watchfaceid | tee shots/current-$i.txt; grep -q $P shots/current-$i.txt || bad=1
  adb logcat -d | grep -v WearServices | grep -iE "watchface|wff|dwf|$P" | tail -200 > shots/log-$i.txt
done
adb shell input keyevent KEYCODE_SLEEP; sleep 6; adb exec-out screencap -p > shots/ambient.png
# The watch app's own screens: Wave while it learns, and where you get the face.
adb root > /dev/null; sleep 4; adb wait-for-device; adb install -r -g shots/watch.apk || bad=1
for a in Main Wave Face Pad Devices Glance; do
  adb shell input keyevent KEYCODE_WAKEUP; adb shell am start -W -n app.ultimate.plus/app.ultimate.wear.${a}Activity | grep -E "Status|Error"; sleep 5
  adb exec-out screencap -p > shots/screen-$a.png
done
adb logcat -d | grep -A12 "FATAL EXCEPTION" > shots/crashes.txt; [ -s shots/crashes.txt ] && { cat shots/crashes.txt; bad=1; }
# Two pictures of a living face can't be the same.
for i in 1 2 3 4 5 6 7 8; do cmp -s shots/style-$i-a.png shots/style-$i-b.png && { echo "style $i did not move"; bad=1; }; done
exit $bad
