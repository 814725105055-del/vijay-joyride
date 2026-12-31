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
# The API30 Google APIs image's unrelated preinstalled YouTube Music process
# crashed at application startup in run 52895195817. Isolate this exact app
# ONLY on our fresh disposable CI emulator before the existing test log reset.
# No runtime error suppression: the post-test global fatal gate remains strict.
test "${GITHUB_ACTIONS:-}" = true
serial="$(adb get-serialno | tr -d '\r')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
preflight="compat-preflight-api${api}.txt"
unrelated=com.google.android.apps.youtube.music
{
  echo "Disposable API $api emulator $serial: only the previously crashing unrelated preinstalled app is isolated."
  installed="$(adb shell pm list packages --user 0 | tr -d '\r')"
  if grep -Fx "package:$unrelated" <<< "$installed"; then
    adb shell am force-stop --user 0 "$unrelated"
    adb shell pm disable-user --user 0 "$unrelated"
    disabled="$(adb shell pm list packages -d --user 0 | tr -d '\r')"
    grep -Fx "package:$unrelated" <<< "$disabled"
    pids="$(adb shell "pidof $unrelated || true" | tr -d '\r')"
    test -z "$pids"
    echo "Verified exact unrelated app disabled and no process: $unrelated"
  else
    echo "Exact unrelated app not installed: $unrelated"
  fi
  echo "Pre-test crash/error history (preserved before original log reset):"
  adb logcat -d -s AndroidRuntime:E
} | tee "$preflight"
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
