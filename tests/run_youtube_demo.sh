#!/usr/bin/env bash
# Actual official Android app demonstration; no fixture substitutes or real ASR.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 36
pkg=com.google.android.youtube
system_packages="$(adb shell pm list packages -s "$pkg" | tr -d '\r')"
if ! grep -Fxq "package:$pkg" <<< "$system_packages"; then
  echo 'YOUTUBE DEMO BLOCKED: official preinstalled YouTube not present; no substitute, no video, not an APK gate failure' | tee youtube-demo-status.txt
  exit 0
fi
adb shell pm path "$pkg" | grep -F 'package:' | tee youtube-demo-package.txt
# Prior dedicated diagnostic found the official app's first-run notification dialog:
# simulate a disposable emulator user denying only that optional permission before
# recording. No grant, no change to Buddy's permissions or protection code.
user="$(adb shell am get-current-user | tr -d '\r')"
test "$user" = 0
permission=android.permission.POST_NOTIFICATIONS
before="$(adb shell dumpsys package "$pkg" | tr -d '\r' | grep -F "$permission: granted=")"
test -n "$before"
printf 'YouTube notification state before fixture setup: %s\n' "$before" | tee youtube-demo-permission.txt
adb shell pm revoke --user "$user" "$pkg" "$permission"
adb shell pm set-permission-flags --user "$user" "$pkg" "$permission" user-set user-fixed
after="$(adb shell dumpsys package "$pkg" | tr -d '\r' | grep -F "$permission: granted=")"
[[ "$after" == *"$permission: granted=false"* && "$after" == *USER_SET* && "$after" == *USER_FIXED* ]]
printf 'YouTube notification state after repeated-denial fixture setup: %s\n' "$after" | tee -a youtube-demo-permission.txt
adb shell am force-stop --user "$user" "$pkg"
if [ -n "$(adb shell pidof "$pkg" | tr -d '\r' || true)" ]; then echo 'Official YouTube still running after preflight force-stop'; exit 1; fi
remote=/sdcard/Buddy-B26-YouTube-demo-ci.mp4
adb shell rm -f "$remote"
adb shell screenrecord --time-limit 75 "$remote" > youtube-demo-recorder.txt 2>&1 &
rec=$!
sleep 1
set +e
adb shell am instrument -w -r -e youtubeDemo true com.vijay.joyride.beta.test/com.vijay.joyride.LaunchRegression | tee youtube-demo.txt
inst=${PIPESTATUS[0]}
if [ "$inst" -ne 0 ] || ! grep -Fxq 'INSTRUMENTATION_RESULT: stream=YOUTUBE DEMO PASSED: 3 (official installed app, injected transcript, not ASR or physical)' youtube-demo.txt; then
  adb shell dumpsys activity activities | grep -E '(mResumedActivity|topResumedActivity|mTopResumedActivity)' | head -5 > youtube-demo-failure-activity.txt
  adb exec-out screencap -p > youtube-demo-failure-screen.png
  adb logcat -b crash -d -t 80 > youtube-demo-failure-crash.txt
fi
# Return to Home only after observed foreground/stop; do not interact with any YouTube content.
adb shell input keyevent KEYCODE_HOME
wait "$rec"
record=$?
set -e
if [ "$inst" -ne 0 ] || [ "$record" -ne 0 ] || ! grep -Fxq 'INSTRUMENTATION_RESULT: stream=YOUTUBE DEMO PASSED: 3 (official installed app, injected transcript, not ASR or physical)' youtube-demo.txt || grep -Fq 'YOUTUBE DEMO FAILED:' youtube-demo.txt; then
  echo 'YOUTUBE DEMO FAILED: no verified recording delivered' | tee youtube-demo-status.txt
  adb shell rm -f "$remote"
  exit 1
fi
adb pull "$remote" youtube-demo-unverified.mp4
adb shell rm -f "$remote"
ffprobe -v error -show_streams -show_format -of json youtube-demo-unverified.mp4 > youtube-demo-probe.json
python3 - <<'PY'
import json
p=json.load(open('youtube-demo-probe.json')); s=p['streams']; assert len(s)==1 and s[0]['codec_type']=='video' and float(p['format']['duration'])>=3
PY
ffmpeg -v error -xerror -i youtube-demo-unverified.mp4 -f null -
mv youtube-demo-unverified.mp4 Buddy-B26-YouTube-demo.mp4
sha256sum Buddy-B26-YouTube-demo.mp4 | tee youtube-demo.sha256
echo 'YOUTUBE DEMO PASSED: official app foreground and stop proven; silent actual emulator capture; transcript injected, not acoustic ASR or physical HONOR' | tee youtube-demo-status.txt
