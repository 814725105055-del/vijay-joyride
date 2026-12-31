#!/usr/bin/env bash
# Disposable Android emulator only. Actual on-screen editable field, injected transcript, not acoustic ASR.
set -euo pipefail
api="$1"
[[ "$api" = 30 || "$api" = 31 || "$api" = 36 ]]
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
pkg=com.vijay.joyride.beta
adb shell pm path "$pkg" | grep '^package:'
adb shell pm grant "$pkg" android.permission.RECORD_AUDIO
adb shell am instrument -w -r -e dictationUi true "$pkg.test/com.vijay.joyride.LaunchRegression" | tee "dictation-ui-api${api}.txt"
grep -Fx 'INSTRUMENTATION_RESULT: stream=DICTATION UI PASSED: 14 (actual editable UI, injected final text, not ASR)' "dictation-ui-api${api}.txt"
! grep -F 'DICTATION UI FAILED:' "dictation-ui-api${api}.txt"
{ echo "Android API $api post-dictation runtime errors:"; adb logcat -d -s AndroidRuntime:E; } > "dictation-runtime-api${api}.txt"
! grep -F 'FATAL EXCEPTION' "dictation-runtime-api${api}.txt"
