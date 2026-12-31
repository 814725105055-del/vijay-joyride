#!/usr/bin/env bash
# Dedicated actual fixture/cursor screen capture; no audio stream or protected media.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
api="$1"
[[ "$api" = 30 || "$api" = 31 || "$api" = 36 ]]
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
adb install -r tests/fixtures/build/outputs/apk/playback/debug/fixtures-playback-debug.apk
adb shell am force-stop org.buddy.fixture.playback
log="playback-demo-api${api}.txt"
if [ "$api" = 31 ]; then
  adb shell am instrument -w -r -e playbackDemo true com.vijay.joyride.beta.test/com.vijay.joyride.LaunchRegression | tee "$log"
  if ! grep -Fxq 'INSTRUMENTATION_RESULT: stream=PLAYBACK DEMO PASSED: 32 (five approved clicks, actual AudioTrack fixture and cursor, injected transcript; not ASR or third-party music)' "$log"; then
    adb shell dumpsys activity activities | grep -E '(mResumedActivity|topResumedActivity|mTopResumedActivity)' | head -5 > playback-demo-api31-failure-activity.txt || true
    adb exec-out screencap -p > playback-demo-api31-failure-screen.png
    adb logcat -b crash -d -t 80 > playback-demo-api31-failure-crash.txt
  fi
  adb shell am force-stop org.buddy.fixture.playback
  grep -Fx 'INSTRUMENTATION_RESULT: stream=PLAYBACK DEMO PASSED: 32 (five approved clicks, actual AudioTrack fixture and cursor, injected transcript; not ASR or third-party music)' "$log"
  ! grep -F 'PLAYBACK DEMO FAILED:' "$log"
  { echo "Post-playback runtime errors API $api"; adb logcat -d -s AndroidRuntime:E; } > "playback-runtime-api${api}.txt"
  ! grep -F 'FATAL EXCEPTION' "playback-runtime-api${api}.txt"
  exit 0
fi
prefix=playback-demo
output=Buddy-B28-Playback-demo.mp4
if [ "$api" = 30 ]; then prefix=playback-demo-api30; output=Buddy-B28-Playback-api30.mp4; fi
remote=/sdcard/Buddy-B28-Playback-demo-ci.mp4
adb shell rm -f "$remote"
adb shell screenrecord --time-limit 180 "$remote" > "${prefix}-recorder.txt" 2>&1 &
rec=$!
sleep 1
started=$(date +%s)
set +e
adb shell am instrument -w -r -e playbackDemo true com.vijay.joyride.beta.test/com.vijay.joyride.LaunchRegression | tee "$log"
inst=${PIPESTATUS[0]}
elapsed=$(( $(date +%s)-started ))
if [ "$inst" -ne 0 ] || ! grep -Fxq 'INSTRUMENTATION_RESULT: stream=PLAYBACK DEMO PASSED: 32 (five approved clicks, actual AudioTrack fixture and cursor, injected transcript; not ASR or third-party music)' "$log"; then
  adb shell dumpsys activity activities | grep -E '(mResumedActivity|topResumedActivity|mTopResumedActivity)' | head -5 > "${prefix}-failure-activity.txt"
  adb exec-out screencap -p > "${prefix}-failure-screen.png"
  adb logcat -b crash -d -t 80 > "${prefix}-failure-crash.txt"
fi
# End fixture playback even after a failed run; no account or third-party media involved.
adb shell am force-stop org.buddy.fixture.playback
adb shell input keyevent KEYCODE_HOME
wait "$rec"
record=$?
set -e
if [ "$elapsed" -ge 175 ] || [ "$inst" -ne 0 ] || [ "$record" -ne 0 ] || ! grep -Fxq 'INSTRUMENTATION_RESULT: stream=PLAYBACK DEMO PASSED: 32 (five approved clicks, actual AudioTrack fixture and cursor, injected transcript; not ASR or third-party music)' "$log" || grep -Fq 'PLAYBACK DEMO FAILED:' "$log"; then
  echo 'PLAYBACK DEMO FAILED: no verified recording delivered' | tee "${prefix}-status.txt"
  adb shell rm -f "$remote"
  exit 1
fi
adb pull "$remote" "${prefix}-unverified.mp4"
adb shell rm -f "$remote"
# Android 16 screenrecord includes two native mett data/metadata tracks.
# Reject audio or any unexpected stream. Copy just the original video packets
# into a clean delivery MP4; never re-encode, synthesize, or alter any frames.
ffprobe -v error -show_streams -show_format -of json "${prefix}-unverified.mp4" > "${prefix}-probe.json"
python3 - "${prefix}-probe.json" <<'PYCODE'
import json,sys
p=json.load(open(sys.argv[1])); s=p['streams']
assert sum(x['codec_type']=='video' for x in s)==1
assert all(x['codec_type']=='video' or (x['codec_type']=='data' and x.get('codec_tag_string')=='mett' and x.get('tags',{}).get('handler_name')=='MetadHandle') for x in s)
assert float(p['format']['duration'])>=3
PYCODE
cat "${prefix}-probe.json" >> "${prefix}-recorder.txt"
sha256sum "${prefix}-unverified.mp4" | tee -a "${prefix}-recorder.txt"
ffmpeg -v error -xerror -i "${prefix}-unverified.mp4" -map 0:v:0 -an -sn -dn -map_metadata -1 -map_chapters -1 -c:v copy -movflags +faststart "${prefix}-clean.mp4"
# Independently compare decoded frame hashes and timestamps; the visual proof
# cannot change due to stripping the screenrecorder's metadata tracks.
ffmpeg -v error -xerror -i "${prefix}-unverified.mp4" -map 0:v:0 -fps_mode passthrough -enc_time_base 1:90000 -f framemd5 "${prefix}-original.frames"
ffmpeg -v error -xerror -i "${prefix}-clean.mp4" -map 0:v:0 -fps_mode passthrough -enc_time_base 1:90000 -f framemd5 "${prefix}-clean.frames"
cmp "${prefix}-original.frames" "${prefix}-clean.frames"
echo 'Raw vs clean decoded frame hashes and timestamps identical' | tee -a "${prefix}-recorder.txt"
ffprobe -v error -show_streams -show_format -of json "${prefix}-clean.mp4" > "${prefix}-probe.json"
python3 - "${prefix}-probe.json" <<'PYCODE'
import json,sys
p=json.load(open(sys.argv[1])); s=p['streams']; assert len(s)==1 and s[0]['codec_type']=='video' and float(p['format']['duration'])>=3
PYCODE
ffmpeg -v error -xerror -i "${prefix}-clean.mp4" -map 0:v:0 -fps_mode passthrough -enc_time_base 1:90000 -f null -
mv "${prefix}-clean.mp4" "$output"
sha256sum "$output" | tee "${prefix}.sha256"
{ echo "Post-playback runtime errors API $api"; adb logcat -d -s AndroidRuntime:E; } > "playback-runtime-api${api}.txt"
! grep -F 'FATAL EXCEPTION' "playback-runtime-api${api}.txt"
echo 'PLAYBACK DEMO PASSED: five actual approved controls, independent AudioTrack fixture states and visible cursor; silent screen capture, injected transcript, not ASR or third-party music' | tee "${prefix}-status.txt"
