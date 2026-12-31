#!/usr/bin/env bash
# Genuine DocumentsUI flow on disposable CI emulator and synthetic private fixture only.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
package=com.vijay.joyride.beta
fixture=org.buddy.fixture.safdocs
# Previous coexistence/43 and native checks already completed. Remove only the
# disposable exact Buddy accessibility setting so overlay can't obscure picker.
current="$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')"
case "$current" in
  "$package/com.vijay.joyride.JoyControls")
    adb shell "settings put secure enabled_accessibility_services ''"
    adb shell settings put secure accessibility_enabled 0
    ;;
  null|'') ;;
  *) echo 'Unexpected enabled services; refusing SAF harness changes'; exit 1 ;;
esac
adb install tests/fixtures/build/outputs/apk/safdocs/debug/fixtures-safdocs-debug.apk
adb shell am instrument -w -r -e safUi true "$package.test/com.vijay.joyride.LaunchRegression" | tee saf-ui.txt
grep -Fx 'INSTRUMENTATION_RESULT: stream=SAF UI PASSED: 7 (actual DocumentsUI, synthetic fixture, not physical)' saf-ui.txt
if grep -F 'SAF UI FAILED:' saf-ui.txt; then exit 1; fi
mkdir -p saf-ui-evidence
adb exec-out run-as "$fixture" cat files/safdocs/b25_source.mp4 > saf-ui-evidence/b25_source.mp4
adb exec-out run-as "$fixture" cat files/safdocs/b25_saved_crop.mp4 > saf-ui-evidence/b25_saved_crop.mp4
adb exec-out run-as "$fixture" cat files/safdocs/b25_sample.py > saf-ui-evidence/b25_sample.py
adb exec-out run-as "$fixture" cat files/saf-events.txt > saf-ui-evidence/saf-events.txt
adb exec-out run-as "$fixture" ls -1 files/safdocs > saf-ui-evidence/directory.txt
test -s saf-ui-evidence/b25_source.mp4
test -s saf-ui-evidence/b25_saved_crop.mp4
test -s saf-ui-evidence/b25_sample.py
python3 tests/saf_ui_readback.py saf-ui-evidence | tee saf-ui-readback.txt
grep -F 'SAF UI INDEPENDENT READBACK PASSED:' saf-ui-readback.txt
adb logcat -d -s AndroidRuntime:E > saf-ui-runtime.txt
if grep -F 'FATAL EXCEPTION' saf-ui-runtime.txt; then exit 1; fi
