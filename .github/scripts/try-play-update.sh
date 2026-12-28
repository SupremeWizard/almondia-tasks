#!/usr/bin/env bash
# On an emulator: installs the released app, opens it, updates it with the APK made from the Google Play bundle and
# opens it again. Its data has to survive and nothing may crash.
set -euo pipefail
P=com.almond5.tasks
field() { adb shell dumpsys package "$P" | sed -n "s/.*$1=\([^ ]*\).*/\1/p" | head -1; }
start() { adb shell am start -W -n "$P/com.baer.hado.ui.MainActivity"; sleep 6; adb shell pidof "$P"; }

adb root; adb wait-for-device; sleep 2
adb install installed.apk
start
OLD=$(field versionCode); FIRST=$(adb shell dumpsys package "$P" | sed -n 's/.*firstInstallTime=//p' | head -1)
adb shell "echo kept > /data/data/$P/files/before-update"
adb install -r from-bundle.apk
NEW=$(field versionCode); AFTER=$(adb shell dumpsys package "$P" | sed -n 's/.*firstInstallTime=//p' | head -1)
echo "version $OLD -> $NEW, first installed $FIRST -> $AFTER"
[ "$NEW" -gt "$OLD" ]
[ "$FIRST" = "$AFTER" ]
[ "$(adb shell cat /data/data/$P/files/before-update | tr -d '\r')" = kept ]
start
for w in TodoWidgetReceiver PeopleWidgetReceiver MoneyWidgetReceiver; do
  adb shell dumpsys appwidget | grep -q "$w" || { echo "$w not registered"; exit 1; }
done
if adb logcat -d -b crash | grep -q "$P"; then adb logcat -d -b crash; exit 1; fi
echo "UPDATE PASS the bundle's app updates the released one in place and keeps its data"
