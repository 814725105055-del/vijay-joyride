# Buddy Beta — V5 Isolated Candidate Notes

- **Parent baseline:** Isolated copy of V4 (`Buddy-Beta-Candidate-v4-Source.zip`, SHA-256 `316fe5fc8a5f9ad6d54b8615a9f15337c6ef97078a369b8b3d313477107347e5`). Separate from B22 CI; V4 and earlier snapshots untouched.
- **Identity preserved:** `com.vijay.joyride.beta`, `app/build.gradle`, `app/src/main/AndroidManifest.xml`, and `frontend/src/main/res/xml/controls.xml` unchanged. Zero new permissions.

## V5 Changes
1. **Single-mic-owner voice reliability (`VoiceSessionController.java`, `BuddyListenService.java`, `JoyControls.java`)**:
   - Enforces serial half-duplex turns (one mic owner; awaits terminal `onResults`/`onError` before starting next bounded turn).
   - **Own-TTS half-duplex pause/resume:** `JoyControls` notifies `BuddyListenService.onTtsStarted()` to immediately release the mic while Buddy speaks (no self-activation, no fake barge-in), and resumes via `onTtsFinished(token)` only on matching `utteranceId` (`onDone`/`onError`/`onStop`) and a fresh safe awake window.
   - Maps `SpeechRecognizer` errors explicitly (`NO_MATCH`/`SPEECH_TIMEOUT` → `READY`; `RECOGNIZER_BUSY` → `800/1600/3200 ms` bounded backoff; `NETWORK`/`NETWORK_TIMEOUT`/`SERVER_DISCONNECTED` → `1000/2000/4000 ms` bounded backoff; `LANGUAGE_*` → fallback profile; `INSUFFICIENT_PERMISSIONS` → stop with actionable fallback text).
   - Monotonic generation tokens discard stale/duplicate callbacks; Stop/protected/locked windows cancel mic, TTS, motion, and pending tool immediately.
2. **Verified SAF file sharing (`SafeFileShare.java`, `MainActivity.java`)**:
   - Adds **`Share file (verified • SAF)`** button using `Intent.ACTION_OPEN_DOCUMENT` (`FILE_SHARE_PICK=51`, zero new storage permissions).
   - Enforces `content://` scheme only (rejects `file://` and network URIs), allowlisted text/code/media MIME types, bounded reads (`256 KB` text/code, `25 MB` media), SHA-256 digest, preview + credential/private-key scan for text/code, `"unknown"` when provider omits display name, and stale/duplicate request guards.
   - Opens Android Sharesheet (`Intent.ACTION_SEND`, `EXTRA_STREAM`, `ClipData.newRawUri`, `FLAG_GRANT_READ_URI_PERMISSION`, `Intent.createChooser`) — user selects destination and sends manually; Buddy truthfully reports `"Android Sharesheet opened (NOT sent or delivered)."`
3. **New host tests** (`VoiceSessionControllerTest.java`, `SafeFileShareTest.java`) added to `.github/workflows/stable-beta.yml` without weakening any prior test.
4. **Preserved:** V4 strict `StrictJsonParser` + `AiResponseDecoder` + `AiTransport` + reviewed AI tool flow, fresh bounded fail-closed `passwordVisible()`, opt-in local notes/reminders, verified code export, and video trim/mute SAF UI.

## Real HONOR X9c Acceptance Checklist (Manual, After Authorized Build)
- [ ] Awake, unlocked phone; only **Buddy Beta** listener enabled (old Buddy OFF). Optional: review MagicOS **App launch** guidance (`https://www.honor.com/global/support/content/en-us00685514/`).
- [ ] Tap **Start Buddy** once → say **`"Hey Buddy, YouTube open பண்ணு"`** → observe exact YouTube foreground once, face smile+check only after foreground, TTS speaks without self-triggering the mic.
- [ ] Test no-wake (`"open YouTube"`), negation (`"don't open YouTube"`), own TTS playback, and spoken stop (`"Buddy வேண்டாம்"` / `"Hey Buddy stop listening"`).
- [ ] Leave running 5 minutes awake/unlocked, toggle airplane mode briefly to observe bounded network recovery, and measure **real** acoustic accuracy & latency on hardware.
- [ ] Test **`Share file (verified • SAF)`** with a harmless `.py` / `.mp4` sample → confirm review dialog shows actual name/MIME/size/SHA-256 and Sharesheet opens without auto-sending.
- [ ] Do **not** test banking apps, real payments, or unsolicited external messages.

## Still Unverified / Remaining Gates
- **Gradle APK build, lint, signature/permission diff vs B21.1:** blocked offline (no AGP `8.7.3` / Gradle `8.9` cache, no GitHub access).
- **Android emulator (`LaunchRegression`, `MediaExportUiTest`) & `MediaTrimEngine` `MediaCodec` runtime:** not tested (no `/dev/kvm`).
- **Physical HONOR X9c acoustic wake/ASR/TTS/5-min background/network recovery & live Gemini/OpenAI API calls:** not tested.
