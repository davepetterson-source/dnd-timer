#!/bin/bash
# Installs the APK, opens each screen, saves pictures and the app's own log.
set -x
PKG=com.catstorm.northernwatch
mkdir -p shots
adb install "$1" || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 30
W=1080; H=2400
shot() { adb exec-out screencap -p > shots/$1.png; }
tab() { adb shell input tap $(( W*(2*$1+1)/10 )) 2260; sleep ${2:-5}; }
shot 1-aurora
tab 1 20; shot 2-map
tab 3; shot 3-more
adb shell input tap 540 420; sleep 20; shot 4-forecast
tab 4; shot 5-settings
adb shell input tap 540 1062; sleep 3
adb shell cmd statusbar expand-notifications; sleep 3; shot 6-test-alert
adb shell cmd statusbar collapse
# The sleep setting: first tap asks, and once allowed a tap must open the phone's settings page
sleep 2
exempt() { adb shell dumpsys deviceidle whitelist | grep -q $PKG; }
exempt && { echo "already exempt before asking"; exit 1; }
adb shell input tap 540 1188; sleep 4; shot 7-asks
adb shell uiautomator dump /sdcard/u.xml
XY=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -i 'text="allow"' | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
[ -n "$XY" ] || { echo "no permission question appeared"; exit 1; }
adb shell input tap $XY; sleep 4; shot 8-on
exempt || { echo "permission did not take"; exit 1; }
adb shell input tap 540 1188; sleep 5; shot 9-phone-settings
adb shell dumpsys window | grep mCurrentFocus | grep -q com.android.settings || { echo "second tap did nothing"; exit 1; }
adb shell input keyevent BACK; sleep 3
adb shell am broadcast -a check -n $PKG/.Checker
sleep 10
adb logcat -d | grep -E "NorthernWatch|AndroidRuntime|FATAL" > shots/log.txt
echo "end of log" >> shots/log.txt
adb shell pidof $PKG || { echo "app is not running"; exit 1; }
! grep -q "FATAL EXCEPTION" shots/log.txt
