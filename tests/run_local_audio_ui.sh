#!/usr/bin/env bash
# Actual DocumentsUI Downloads and native MediaPlayer, synthetic nonmusical local audio only.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
[[ "$(adb get-serialno | tr -d '\r')" =~ ^emulator-[0-9]+$ ]]
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
api="$1"
[[ "$api" == 30 || "$api" == 31 || "$api" == 36 ]]
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = "$api"
export BUDDY_AUDIO_EVIDENCE_DIR="local-audio-evidence-api$api"
package=com.vijay.joyride.beta
# Separate local UI gate after existing strict B28 actions. Do not leave their overlay covering DocumentsUI.
current="$(adb shell settings get secure enabled_accessibility_services | tr -d '\r')"
case "$current" in
  "$package/com.vijay.joyride.JoyControls")
    adb shell "settings put secure enabled_accessibility_services ''"
    adb shell settings put secure accessibility_enabled 0
    ;;
  null|'') ;;
  *) echo 'Unexpected enabled service; refusing diagnostic harness changes'; exit 1;;
esac
mkdir -p "$BUDDY_AUDIO_EVIDENCE_DIR"
python3 - <<'PY'
import math,struct,wave,os
from pathlib import Path
folder=Path(os.environ['BUDDY_AUDIO_EVIDENCE_DIR'])
p=folder/'b29_original_tone.wav'
rate=16000
with wave.open(str(p),'wb') as out:
 out.setnchannels(1);out.setsampwidth(2);out.setframerate(rate)
 # Technical original nonmusical 440 Hz tone, 60s to accommodate UI actions.
 block=b''.join(struct.pack('<h',int(400*math.sin(2*math.pi*440*i/rate))) for i in range(rate))
 for _ in range(60):out.writeframesraw(block)
with wave.open(str(p),'rb') as src:assert src.getnframes()==rate*60 and src.getframerate()==rate
(folder/'b29_bad.wav').write_bytes(b'Not an audio file; synthetic corruption fixture')
PY
adb shell mkdir -p /sdcard/Download
adb push "$BUDDY_AUDIO_EVIDENCE_DIR/b29_original_tone.wav" /sdcard/Download/b29_original_tone.wav
adb push "$BUDDY_AUDIO_EVIDENCE_DIR/b29_bad.wav" /sdcard/Download/b29_bad.wav
# Request standard Android media scan. Actual picker visibility remains a strict gate.
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/b29_original_tone.wav
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/b29_bad.wav
sha256sum "$BUDDY_AUDIO_EVIDENCE_DIR/b29_original_tone.wav" "$BUDDY_AUDIO_EVIDENCE_DIR/b29_bad.wav" > "local-audio-host-before-api${api}.txt"
adb shell sha256sum /sdcard/Download/b29_original_tone.wav /sdcard/Download/b29_bad.wav | tr -d '\r' > "local-audio-device-before-api${api}.txt"
# The existing test permission is needed only to exercise the injected manual speech callback.
adb shell pm grant "$package" android.permission.RECORD_AUDIO
trap 'adb shell input keyevent 224 >/dev/null 2>&1 || true; adb shell input keyevent 82 >/dev/null 2>&1 || true' EXIT
# Capture only emulator synthetic picker/fixture diagnostics, even on failure.
adb shell content query --uri content://media/external/file --projection _display_name:mime_type --where "\"_display_name LIKE 'b29_%'\"" > "local-audio-mediastore-api${api}.txt" 2>&1 || true
adb shell am instrument -w -r -e localAudioUi true "$package.test/com.vijay.joyride.LaunchRegression" | tee "local-audio-ui-api${api}.txt"
if grep -F 'LOCAL AUDIO UI FAILED:' "local-audio-ui-api${api}.txt"; then
  adb shell dumpsys activity activities > "local-audio-failure-activity-api${api}.txt"
  adb logcat -d -s AndroidRuntime:E MediaPlayer:E MediaPlayerNative:E > "local-audio-failure-native-api${api}.txt"
  # Screenshot only taken when real synthetic DocumentsUI was foreground.
  if adb exec-out run-as "$package" cat cache/b29-picker-failure.png > "local-audio-evidence-api${api}/picker-failure.png"; then
    : 
  else
    rm -f "local-audio-evidence-api${api}/picker-failure.png"
  fi
  exit 1
fi
grep -Fx 'INSTRUMENTATION_RESULT: stream=LOCAL AUDIO UI PASSED: 17 (real SAF Downloads, actual MediaPlayer, typed and injected final, not ASR)' "local-audio-ui-api${api}.txt"
if grep -F 'LOCAL AUDIO UI FAILED:' "local-audio-ui-api${api}.txt"; then exit 1; fi
adb shell sha256sum /sdcard/Download/b29_original_tone.wav /sdcard/Download/b29_bad.wav | tr -d '\r' > "local-audio-device-after-api${api}.txt"
cmp "local-audio-device-before-api${api}.txt" "local-audio-device-after-api${api}.txt"
diff -u <(awk '{print $1}' "local-audio-host-before-api${api}.txt") <(awk '{print $1}' "local-audio-device-before-api${api}.txt")
adb pull /sdcard/Download/b29_original_tone.wav "$BUDDY_AUDIO_EVIDENCE_DIR/b29_original_readback.wav"
cmp "$BUDDY_AUDIO_EVIDENCE_DIR/b29_original_tone.wav" "$BUDDY_AUDIO_EVIDENCE_DIR/b29_original_readback.wav"
echo 'LOCAL AUDIO INDEPENDENT READBACK PASSED: original local audio and corrupt fixture unchanged' | tee "local-audio-readback-api${api}.txt"
adb logcat -d -s AndroidRuntime:E > "local-audio-runtime-api${api}.txt"
if grep -F 'FATAL EXCEPTION' "local-audio-runtime-api${api}.txt"; then exit 1; fi
