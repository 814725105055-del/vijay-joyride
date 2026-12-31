#!/usr/bin/env bash
# Disposable Android14 CI emulator only. No app-failure retries.
set -euo pipefail
package=com.vijay.joyride.beta
component="$package/com.vijay.joyride.MainActivity"
fork_error="/system/bin/am[9]: can't fork - try again"
: > android14-readiness.txt
: > android14-fork-diagnostics.txt
: > clean-launch-android14.txt

diagnostics() {
  echo "UTC $(date -u +'%Y-%m-%dT%H:%M:%SZ')"
  echo "Host memory / emulator processes:"
  free -m || true
  ps -eo pid,comm,rss | awk '$2 ~ /qemu-system|emulator/' || true
  echo "ADB devices:"
  timeout 10s adb devices || true
  echo "Guest memory / load:"
  timeout 10s adb shell cat /proc/meminfo | grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree):' || true
  timeout 10s adb shell cat /proc/loadavg || true
}
ready() {
  # Boot flag alone can precede responsive activity/package services.
  local attempt boot user framework
  for attempt in 1 2 3 4 5 6; do
    boot="$(timeout 5s adb shell getprop sys.boot_completed 2>&1 | tr -d '\r' || true)"
    user="$(timeout 5s adb shell cmd activity get-current-user 2>&1 | tr -d '\r' || true)"
    framework="$(timeout 5s adb shell cmd package path android 2>&1 | tr -d '\r' || true)"
    printf 'Readiness %s: boot=%s current-user=%s framework=%s\n' "$attempt" "$boot" "$user" "$framework" | tee -a android14-readiness.txt
    if [[ "$boot" == 1 && "$user" == 0 && "$framework" == package:* ]]; then return 0; fi
    sleep 3
  done
  diagnostics | tee -a android14-readiness.txt
  echo "Android14 system services did not become ready" >&2
  return 1
}
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 34
diagnostics | tee -a android14-readiness.txt
ready
installed="$(adb shell pm list packages --user 0 | tr -d '\r')"
if grep -Fx "package:$package" <<< "$installed"; then echo 'Expected clean emulator'; exit 1; fi
adb install Buddy-B20-debug.apk | tee clean-install-android14.txt
grep -Fx Success clean-install-android14.txt

# Reattempt ONLY the exact shell fork error, where the original am script never
# dispatched an activity. Never retry an app error, timeout, partial or accepted
# launch, even if a second attempt might appear good. Keep each attempt separate.
for attempt in 1 2 3; do
  rc=0
  if [[ "$attempt" == 1 ]]; then
    output="$(timeout 45s adb shell am start -W -n "$component" 2>&1)" || rc=$?
  else
    # Replace shell with cmd directly, avoiding the nested /system/bin/am fork.
    output="$(timeout 45s adb shell "exec cmd activity start-activity -W -n $component" 2>&1)" || rc=$?
  fi
  output="$(printf '%s' "$output" | tr -d '\r')"
  printf '%s\n' "$output" | tee "clean-launch-android14-attempt${attempt}.txt"
  if grep -Eq '^Warning: Activity not started|^Error:' "clean-launch-android14-attempt${attempt}.txt"; then
    echo "Android14 clean launch not accepted as new activity. No retry." >&2
    exit 1
  fi
  if [[ "$rc" == 0 ]] && grep -Fxq 'Status: ok' "clean-launch-android14-attempt${attempt}.txt"; then
    cp "clean-launch-android14-attempt${attempt}.txt" clean-launch-android14.txt
    grep -Fx 'Status: ok' clean-launch-android14.txt
    adb shell pm path "$package" | grep '^package:'
    exit 0
  fi
  if [[ "$output" != "$fork_error" ]]; then
    echo "Android14 launch failed (exit $rc); not the exact pre-dispatch fork error. No retry." >&2
    exit 1
  fi
  {
    echo "Attempt $attempt exact pre-dispatch shell fork error (exit $rc); no accepted launch output."
    diagnostics
  } | tee -a android14-fork-diagnostics.txt
  if [[ "$attempt" == 3 ]]; then echo 'Android14 launch fork retries exhausted' >&2; exit 1; fi
  sleep 5
  ready
done
exit 1
