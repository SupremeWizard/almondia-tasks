#!/usr/bin/env bash
# Runs the ScreenshotTest instrumentation on the booted emulator and pulls the PNGs into ./shots.
set -x
APP_ID=com.almond5.tasks.debug
APP_APK=$(ls app/build/outputs/apk/debug/*.apk | head -1)
TEST_APK=$(ls app/build/outputs/apk/androidTest/debug/*.apk | head -1)
mkdir -p shots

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

adb install -r -g "$APP_APK"
adb install -r -g -t "$TEST_APK"
adb shell appwidget grantbind --package "$APP_ID" --user 0 || true
adb shell rm -rf /sdcard/Download/almond5-shots || true
# The emulator's Chrome was never opened, and its welcome screen would cover a page opened from a widget.
adb shell "echo 'chrome --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line" || true
adb shell am set-debug-app --persistent com.android.chrome || true
adb shell am force-stop com.android.chrome || true
adb logcat -c || true

timeout 1800 adb shell am instrument -w -r \
  -e class com.baer.hado.ScreenshotTest \
  "$APP_ID.test/androidx.test.runner.AndroidJUnitRunner" | tee shots/instrumentation.txt

adb pull /sdcard/Download/almond5-shots/. shots/ || true
mkdir -p shots/appdata
adb pull "/sdcard/Android/data/$APP_ID/files/shots/." shots/appdata/ || true
adb logcat -d > shots/logcat.txt || true
adb logcat -d -b crash > shots/crash.txt || true
adb exec-out screencap -p > shots/zz_last_screen.png || true
ls -la shots shots/appdata
set +x
echo "===== screenshot errors ====="
for f in shots/*.error.txt; do [ -f "$f" ] && { echo "--- $f"; head -40 "$f"; }; done
echo "===== A5Shots logcat ====="
grep -E "A5Shots|AndroidRuntime|FATAL|AppWidget" shots/logcat.txt | grep -v "A5Shots : [0-9][0-9]_\|won.t be persisted" | head -600
echo "===== widget update sizes ====="
grep -E "A5Shots : update size|updateSize failed" shots/logcat.txt || echo "no update size lines"
echo "===== widget render and tap checks ====="
grep -E "widget render |widget look |widget tap |feed tap |feed content |refresh spinner |safety net: |checkbox tap|is too large, limiting to" shots/logcat.txt || echo "no widget render lines"
echo "===== widget update errors ====="
grep -E "TransactionTooLarge|Direct widget render failed|Error in Glance App Widget|exceeds maximum bitmap|FAILED BINDER" shots/logcat.txt | head -40 || true
grep -A 12 -E "Direct widget render failed|Error in Glance App Widget" shots/logcat.txt | head -80 || true
echo "===== row order end-to-end ====="
grep "rowOrder e2e" shots/logcat.txt || echo "rowOrder e2e line not found"
# The settings checks, on lines of their own: the list above is cut after 600 lines.
grep -E "A5Shots : settings " shots/logcat.txt || echo "no settings lines"
echo "out-of-date screen descriptions: $(grep -c "A5Shots : tree: " shots/logcat.txt || true)"
grep -E "A5Shots : tree: " shots/logcat.txt | head -12 || true
echo "===== crash buffer ====="
head -100 shots/crash.txt
# The artifact store may be unreachable for the reviewer; also print each image as base64.
for f in shots/*.png; do
  [ -f "$f" ] || continue
  echo "@@@BEGIN $(basename "$f")"
  base64 -w 0 "$f"; echo
  echo "@@@END $(basename "$f")"
done
exit 0
