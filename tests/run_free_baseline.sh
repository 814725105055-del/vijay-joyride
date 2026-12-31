#!/usr/bin/env bash
# Dedicated disposable local-only acceptance. No release, credentials, account or provider.
set -euo pipefail
api="$1"
[[ "$api" == 30 || "$api" == 31 ]]
test "${GITHUB_ACTIONS:-}" = true
serial="$(adb get-serialno | tr -d '\r')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
test "$(adb shell am get-current-user | tr -d '\r')" = 0
package=com.vijay.joyride.beta
fixture=org.buddy.fixture.playback
candidate=app/build/outputs/apk/debug/app-debug.apk
log="free-baseline-api${api}.txt"
if adb shell pm path "$package" | grep -q '^package:'; then echo 'Expected clean emulator, Buddy already installed'; exit 1; fi
if adb shell pm path "$fixture" | grep -q '^package:'; then echo 'Expected clean fixture install'; exit 1; fi
# Only ordinary Android shell control on a disposable emulator; CI host network untouched.
adb shell svc wifi disable
adb shell svc data disable
# Disable Wi-Fi before airplane to avoid WIFI_DISABLED_AIRPLANE_ON saved-state ambiguity.
sleep 2
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
state_ok(){
  test "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 1 &&
  test "$(adb shell settings get global wifi_on | tr -d '\r')" = 0 &&
  test "$(adb shell settings get global mobile_data | tr -d '\r')" = 0 &&
  test "$(adb shell "dumpsys connectivity | grep -E '^[[:space:]]*Active default network:'" | tr -d '\r')" = 'Active default network: none'
}
for attempt in $(seq 1 20); do if state_ok; then break; fi; sleep 2; done
state_ok
# Filter at source: account names/types and other raw dumpsys data never returned.
counts="$(adb shell "dumpsys account | grep -E '^[[:space:]]*Accounts: [0-9]+[[:space:]]*$'" | tr -d '\r' | sed -E 's/^[[:space:]]+//;s/[[:space:]]+$//')"
test "$counts" = 'Accounts: 0'
{
  echo "FREE PREFLIGHT api=$api requestedRamMb=2048 cores=2 serial=$serial airplane=1 wifi=0 mobileData=0 defaultNetwork=none accountCount=0"
  adb shell cat /proc/meminfo | grep -m1 '^MemTotal:'
  echo "Candidate APK bytes: $(stat -c%s "$candidate")"
  sha256sum "$candidate"
  echo 'Clean install: no pre-existing Buddy or playback fixture'
} | tee "$log"
# No mic/contacts/account/network-state permission grants, no paid/provider configuration.
adb shell wm size 720x1280
adb shell wm density 160
adb shell input keyevent 82
adb shell settings put global animator_duration_scale 1.0
test "$(adb shell settings get global animator_duration_scale | tr -d '\r')" = 1.0
test "$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')" = null || test -z "$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')"
adb install "$candidate" | tee -a "$log"
adb install tests/fixtures/build/outputs/apk/playback/debug/fixtures-playback-debug.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
trap 'adb shell am force-stop org.buddy.fixture.playback >/dev/null 2>&1 || true' EXIT
# UiAutomationConnection uses Runtime.exec and does not interpret shell pipes. A
# fixed script runs as disposable emulator shell, filters raw account/network data
# entirely on-device, and prints only the six expected allowlisted result lines.
cat > free-state-probe.sh <<'PROBE'
#!/system/bin/sh
set -eu
test "$(settings get global airplane_mode_on)" = 1
test "$(settings get global wifi_on)" = 0
test "$(settings get global mobile_data)" = 0
test "$(dumpsys connectivity | grep -E '^[[:space:]]*Active default network:' | sed -E 's/^[[:space:]]+//;s/[[:space:]]+$//')" = 'Active default network: none'
test "$(dumpsys account | grep -E '^[[:space:]]*Accounts: [0-9]+[[:space:]]*$' | sed -E 's/^[[:space:]]+//;s/[[:space:]]+$//')" = 'Accounts: 0'
test "$(am get-current-user)" = 0
printf '%s\n' 'airplane=1' 'wifi=0' 'mobileData=0' 'defaultNetwork=none' 'accountCount=0' 'currentUser=0'
PROBE
adb push free-state-probe.sh /data/local/tmp/buddy-free-state.sh
adb shell chmod 644 /data/local/tmp/buddy-free-state.sh
expected_probe="$(printf '%s\n' 'airplane=1' 'wifi=0' 'mobileData=0' 'defaultNetwork=none' 'accountCount=0' 'currentUser=0')"
test "$(adb shell sh /data/local/tmp/buddy-free-state.sh | tr -d '\r')" = "$expected_probe"
echo 'FREE HOST shell probe verified account/network state before instrumentation' | tee -a "$log"
# Re-use exact B28 action assertions, with dedicated branch selecting typed UI and clean onboarding.
adb logcat -d -s AndroidRuntime:E > "free-preflight-runtime-api${api}.txt"
adb logcat -c
state_ok
echo 'FREE HOST network verified immediately before instrumentation' | tee -a "$log"
adb shell am instrument -w -r -e freeBaseline true "$package.test/com.vijay.joyride.LaunchRegression" | tee -a "$log"
if state_ok; then echo 'FREE HOST network still disabled immediately after instrumentation' | tee -a "$log"; else echo 'FREE HOST network state changed or unknown after instrumentation' | tee -a "$log"; exit 1; fi
grep -Fx "INSTRUMENTATION_RESULT: stream=FREE BASELINE PASSED: 34 (API${api}, five approved typed UI clicks, actual local AudioTrack, no default network/accounts/API key/mic; no ASR)" "$log"
if grep -F 'PLAYBACK DEMO FAILED:' "$log"; then exit 1; fi
grep -F "FREE ONBOARD api=$api cleanProfile=true typingSelected=true microphoneGranted=false" "$log"
for phase in before-onboarding before-step-{1..5} after-step-{1..5} after-all; do
  grep -F "FREE ENV api=$api phase=$phase airplane=1 wifi=0 mobileData=0 defaultNetwork=none accountCount=0" "$log"
done
for ordinal in {1..5}; do grep -F "PLAYBACK STEP $ordinal " "$log"; done
state_ok
adb logcat -d -s AndroidRuntime:E > "free-runtime-api${api}.txt"
if grep -F 'FATAL EXCEPTION' "free-runtime-api${api}.txt"; then exit 1; fi
echo "FREE BASELINE API $api VERIFIED: no provider/account/paid entitlement configuration, typed local action path, five actual fixture outcomes, no ASR; Android emulator only" | tee -a "$log"
# Keep offline until this disposable emulator is destroyed; no host setting changed.
