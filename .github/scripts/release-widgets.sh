#!/usr/bin/env bash
# Installs the release build next to the debug build, lets the emulator trust this run's test certificate
# authority, and runs the one ScreenshotTest method that draws the release build's widgets from a made-up feed.
# Fails when a "release build" check fails or did not run.
set -x
RELEASE_ID=com.almond5.tasks
HOST_ID=com.almond5.tasks.debug
OUT=shots-release
mkdir -p "$OUT"

adb root
sleep 3
adb wait-for-device
CA=$(ls ca/*.0 | head -1)
adb shell 'rm -rf /data/local/tmp/cacerts && mkdir -p /data/local/tmp/cacerts && cp /system/etc/security/cacerts/* /data/local/tmp/cacerts/'
adb push "$CA" /data/local/tmp/cacerts/
adb shell 'mount -t tmpfs tmpfs /system/etc/security/cacerts && cp /data/local/tmp/cacerts/* /system/etc/security/cacerts/ && chown root:root /system/etc/security/cacerts/* && chmod 644 /system/etc/security/cacerts/* && chcon u:object_r:system_file:s0 /system/etc/security/cacerts/*'
adb shell "ls /system/etc/security/cacerts | wc -l; ls -l /system/etc/security/cacerts/$(basename "$CA")"

# The emulator says it has booted before its services have finished starting. A widget placed in that window
# can stay on its first layout, so wait until the widget service has finished its start-up pass.
for i in $(seq 1 60); do
  adb logcat -d -s AppWidgetServiceImpl:I | grep -q "Processing of handleUserUnlocked" && break
  sleep 2
done
adb shell svc power stayon true || true
adb shell input keyevent KEYCODE_WAKEUP || true
adb shell wm dismiss-keyguard || true
adb shell settings put system screen_off_timeout 1800000 || true
# A slow emulator shows "... isn't responding" over the screen under test; keep those dialogs away.
adb shell settings put global hide_error_dialogs 1 || true

adb install -r release-ci.apk
adb install -r -g "$(ls app/build/outputs/apk/debug/*.apk | head -1)"
adb install -r -g -t "$(ls app/build/outputs/apk/androidTest/debug/*.apk | head -1)"
adb shell appwidget grantbind --package "$HOST_ID" --user 0 || true
adb shell rm -rf /sdcard/Download/almond5-shots || true
adb logcat -c || true

timeout 900 adb shell am instrument -w -r \
  -e class 'com.baer.hado.ScreenshotTest#r01_releaseBuildWidgets' \
  -e serverKey "$(base64 -w 0 ca/leaf.p12)" \
  "$HOST_ID.test/androidx.test.runner.AndroidJUnitRunner" | tee "$OUT/instrumentation.txt"

adb pull /sdcard/Download/almond5-shots/. "$OUT/" || true
adb logcat -d > "$OUT/logcat.txt" || true
adb logcat -d -b crash > "$OUT/crash.txt" || true
set +x
echo "===== release build checks ====="
grep -E "A5Shots *: " "$OUT/logcat.txt" | grep -v "Saved /" | cut -c1-600 || echo "no release build lines"
echo "===== errors ====="
for f in "$OUT"/*.error.txt; do [ -f "$f" ] && { echo "--- $f"; head -60 "$f"; }; done
grep -E "AndroidRuntime|FATAL EXCEPTION|Error in Glance App Widget|CertPathValidatorException|SSLHandshakeException" "$OUT/logcat.txt" | head -40
echo "===== the release build's own log ====="
grep -E "Glance|WM-|WorkerWrapper|AppWidgetService|SessionWorker|com\.almond5\.tasks[^.]" "$OUT/logcat.txt" | grep -v "A5Shots\|UiDevice\|HibernationPolicy\|won.t be persisted" | cut -c1-320 | tail -150
echo "===== the release build's own process ====="
for p in $(grep -oE "Start proc [0-9]+:com\.almond5\.tasks/" "$OUT/logcat.txt" | grep -oE "[0-9]+" | sort -u); do
  grep -E "^[0-9-]+ +[0-9:.]+ +$p " "$OUT/logcat.txt" | grep -v "ziparchive\|nativeloader\|GraphicsEnvironment" | cut -c1-300 | tail -80
done
echo "===== crash buffer ====="
head -60 "$OUT/crash.txt"
for f in "$OUT"/*.png; do
  [ -f "$f" ] || continue
  echo "@@@BEGIN $(basename "$f")"
  base64 -w 0 "$f"; echo
  echo "@@@END $(basename "$f")"
done
PASSED=$(grep -cE "A5Shots *: release build .* PASS$" "$OUT/logcat.txt")
FAILED=$(grep -cE "A5Shots *: release build .* FAIL$" "$OUT/logcat.txt")
echo "release build checks: $PASSED passed, $FAILED failed"
# 2 on the package, 2 settings screens, 2 connects, 2 widgets, 4 tabs, 1 on coming back after a reset, 1 on the reads.
[ "$FAILED" -eq 0 ] && [ "$PASSED" -ge 14 ]
