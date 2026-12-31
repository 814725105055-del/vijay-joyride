#!/usr/bin/env bash
# No real accounts or financial apps; disposable emulator only.
set -euo pipefail
api="$1"
test "$api" = 30 || test "$api" = 31
package=com.vijay.joyride.beta
log="compat-api${api}.txt"
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
if adb shell pm path "$package" | grep -q '^package:'; then echo 'Expected clean emulator'; exit 1; fi
adb shell wm size 720x1280
adb shell wm density 160
adb shell input keyevent 82
adb logcat -c
# Keep animation enabled for the explicit UI onboarding and existing app response.
adb shell settings put global animator_duration_scale 1.0
test "$(adb shell settings get global animator_duration_scale | tr -d '\r')" = 1.0
{
  echo "Android API $api / emulator requested RAM 2048 MB, 2 cores, software renderer"
  echo "Candidate APK bytes: $(stat -c%s Buddy-B20-debug.apk)"
  sha256sum Buddy-B20-debug.apk
  adb shell cat /proc/meminfo | grep -m1 '^MemTotal:'
  adb install Buddy-B20-debug.apk
  adb shell am start -W -n "$package/com.vijay.joyride.MainActivity" | tee "compat-launch-api${api}.txt"
  grep -F 'Status: ok' "compat-launch-api${api}.txt"
  adb shell pm path "$package" | grep '^package:'
  adb install tests/fixtures/build/outputs/apk/notebook/debug/fixtures-notebook-debug.apk
  adb install tests/fixtures/build/outputs/apk/notebookextra/debug/fixtures-notebookextra-debug.apk
  adb install tests/fixtures/build/outputs/apk/protectedwindow/debug/fixtures-protectedwindow-debug.apk
  adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb shell am instrument -w -r -e compatibility true "$package.test/com.vijay.joyride.LaunchRegression"
} | tee "$log"
grep -Fx "INSTRUMENTATION_RESULT: stream=COMPATIBILITY PASSED: 14 (API${api}, synthetic, not physical)" "$log"
if grep -F 'COMPATIBILITY FAILED:' "$log"; then exit 1; fi
for phase in idle-after-onboarding active-synthetic-listener after-stop; do
  grep -F "COMPAT MEMORY api=${api} phase=${phase} appPssKiB=" "$log"
done
adb logcat -d -s AndroidRuntime:E > "compat-runtime-api${api}.txt"
if grep -F 'FATAL EXCEPTION' "compat-runtime-api${api}.txt"; then exit 1; fi
echo "COMPAT API $api: clean install / launch / 14 synthetic checks / measured PSS / strict fatal gate PASS" | tee -a "$log"
