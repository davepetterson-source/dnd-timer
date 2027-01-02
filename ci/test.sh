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
tab() { adb shell input tap $(( W*(2*$1+1)/8 )) 2260; sleep ${2:-5}; }
# tap something by its label
press() {
  for n in 1 2 3; do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null
    XY=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -iE "(text|content-desc)=\"$1\"" | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{print int(($1+$3)/2), int(($2+$4)/2)}')
    [ -n "$XY" ] && { adb shell input tap $XY; return 0; }
    sleep 3
  done
  echo "could not find $1"; return 1
}
shot 1-aurora
press "What the colours mean" || exit 1
sleep 2; shot 1b-key
press "Close" || exit 1
sleep 1
press "Share a picture of this screen" || exit 1
sleep 6; shot 1c-share
adb root; sleep 4; adb wait-for-device
adb exec-out cat /data/data/$PKG/cache/share.png > shots/1d-shared-picture.png
file shots/1d-shared-picture.png | grep "PNG image" || { echo "no shared picture"; exit 1; }
adb shell input keyevent BACK; sleep 3
adb shell dumpsys window | grep mCurrentFocus
adb shell input swipe 950 1200 120 1200 200; sleep 20; shot 2-map
adb shell input swipe 950 1200 120 1200 200; sleep 15; shot 4-forecast
adb shell input swipe 950 1200 120 1200 200; sleep 4; shot 5-settings
# three more laps at different speeds: every swipe must land
on() { for n in 1 2 3; do adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -q "$1" && return 0; sleep 2; done; shot 5x-missed; echo "swipe missed: expected $1"; exit 1; }
for MS in 120 250 500; do
  adb shell input swipe 200 1700 950 1700 $MS; sleep 2; on "30 minute forecast"
  adb shell input swipe 200 1700 950 1700 $MS; sleep 2; on "Show or hide cloud"
  adb shell input swipe 200 1700 950 1700 $MS; sleep 2; on "Last 24 hours"
  for k in 1 2 3; do adb shell input swipe 950 1700 200 1700 $MS; sleep 2; done; on "Send a test alert"
done
press "Send a test alert[^\"]*" || exit 1
sleep 3
adb shell cmd statusbar expand-notifications; sleep 3; shot 6-test-alert
adb shell cmd statusbar collapse
# The sleep setting: first tap asks, and once allowed a tap must open the phone's settings page
sleep 2
exempt() { adb shell dumpsys deviceidle whitelist | grep -q $PKG; }
exempt && { echo "already exempt before asking"; exit 1; }
press "Check while phone is asleep[^\"]*" || exit 1
sleep 4; shot 7-asks
press "Allow" || { echo "no permission question appeared"; exit 1; }
sleep 4; shot 8-on
exempt || { echo "permission did not take"; exit 1; }
press "Check while phone is asleep[^\"]*" || exit 1
sleep 5; shot 9-phone-settings
adb shell dumpsys window | grep mCurrentFocus | grep -q com.android.settings || { echo "second tap did nothing"; exit 1; }
adb shell input keyevent BACK; sleep 3
adb shell am broadcast -a check -n $PKG/.Checker
sleep 10
# Astronomy alert: pretend it is 9pm and allow any amount of cloud, so it must go off once and only once
adb shell dumpsys package $PKG >/dev/null
P=/data/data/$PKG/shared_prefs/nw.xml
adb shell am force-stop $PKG
OWN=$(adb shell stat -c %u:%g /data/data/$PKG)
adb shell "cat $P" > nw.xml 2>/dev/null || true
grep -q "<map>" nw.xml || echo "<map></map>" > nw.xml
BEFORE=$(adb logcat -d | grep -c 'sky: cloud')
sed -i '/skyTold/d' nw.xml
sed -i 's#</map>#<int name="skyCloud" value="100" /></map>#' nw.xml
adb push nw.xml $P; adb shell "chown $OWN $P; chmod 660 $P; restorecon $P"
adb shell settings put global auto_time 0; adb shell setprop persist.sys.timezone Europe/London
adb shell date $(date +%m%d)2100.00
adb shell am start -W -n $PKG/.MainActivity; sleep 8
press "Settings"; sleep 3; shot 10-slider
adb shell am broadcast -a check -n $PKG/.Checker; sleep 12
adb shell cmd statusbar expand-notifications; sleep 3; shot 11-clear-sky
adb shell cmd statusbar collapse
adb shell am broadcast -a check -n $PKG/.Checker; sleep 10
adb shell dumpsys notification --noredact | grep -q "telescope weather" || case $(date +%m) in 05|06|07|08) ;; *) adb logcat -d | grep NorthernWatch | tail; echo "no clear sky alert"; exit 1;; esac
adb logcat -d | grep "sky: cloud"
[ "$(adb logcat -d | grep -c 'sky: cloud')" -le $((BEFORE+1)) ] || { echo "asked twice in one night"; exit 1; }
adb logcat -d | grep -E "NorthernWatch|FATAL|E AndroidRuntime" > shots/log.txt
echo "end of log" >> shots/log.txt
adb shell pidof $PKG || { echo "app is not running"; exit 1; }
! grep -q "FATAL EXCEPTION" shots/log.txt
