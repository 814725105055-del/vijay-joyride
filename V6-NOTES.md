# Buddy Beta — V6 Isolated Candidate Notes

- **Parent baseline:** Isolated copy of V5 (`Buddy-Beta-Candidate-v5-Source.zip`, SHA-256 `732de9b5b585a3f50afc1261376e2690c3ace39cb2e5cdabd7a04435c53c4e94`, 141 files). V5 and all earlier snapshots remain untouched.
- **Identity & permissions preserved:** `com.vijay.joyride.beta`, `app/build.gradle`, `app/src/main/AndroidManifest.xml`, `frontend/src/main/res/xml/controls.xml`, and all 43 instrumentation assertions in `LaunchRegression.java` are byte-identical / unweakened. Zero new permissions, zero new dependencies.

## V6 Changes
1. **Mutually exclusive `COMMAND` / `DICTATE_SOURCE` / `WRITE_PROPER_ENGLISH` modes (`LanguageOutputFlow.java`, `AiClient.java`, `MainActivity.java`)**:
   - Native `RadioGroup` mode selector keeps `COMMAND` as default; `DICTATE_SOURCE` and `WRITE_PROPER_ENGLISH` treat recognized/typed text strictly as plain data and **never** route to `BuddyToolRouter`, `handleLocal`, `handleLesson`, `BuddyLocalWork`, or `JoyControls`.
   - Separate editable **Source transcript** and **Proper English output** fields, source locale indicator (`ta-IN` / `en-IN` / `te-IN` / Tanglish → English), explicit review dialog before sending exact source text to the session-only configured provider, manual edit + Copy + SAF Export (`english_output.txt` via existing read-back-verified `CodeExport`). **No direct send.**
   - `AiClient.askEnglishOnly` / `askEnglishOnlyWithTransport` use a strict JSON schema (`{"english_text","source_detected","notes"}`) — rejects `tool_call`, unknown/extra/duplicate keys, multiple payloads, malformed JSON, untranslated Indic output/echo, dropped quoted recipient names, dropped numbers/amounts/dates, dropped negations, credential/OTP/banking text, low-confidence (< 0.35), cancelled, empty, and oversized inputs.
   - Synthetic fixture button (`Test English fixture (synthetic • not live AI)`) strictly labels synthetic results and returns honest `unavailable` for non-fixture text (never misrepresents a fixed snippet as live AI).
   - Reference takeaways applied: Google Cloud Tech (Annie Wang, `pFc-HcUgFgY`) serial half-duplex discipline (no fabricated barge-in, no idle audio sent to cloud), language-availability check before translation (ML Kit concept without new SDK), transliteration/name preservation distinct from translation (IndicXlit concept without new dependency), separated observed state, and user-selected file handling. Optional `whisper.cpp` comparison is NOT bundled.
2. **B22 CI defect fix — separate TTS indicator from result state & motion (`OverlayStateTracker.java`, `BuddyFaceView.java`, `JoyControls.java`)**:
   - Adds `OverlayStateTracker` (pure Java) and independent `ttsSpeaking` / `ttsAudioLevel` wave indicator in `BuddyFaceView` (upper-right teal waves that never overlap the verified green check badge or replace the smile).
   - Matching `utteranceId` TTS `onStart` toggles **only** the speaking indicator (no longer overwrites `"Opened Sample Notebook."` with `"Buddy speaking"`).
   - Matching `onDone`/`onError`/`onStop` clear **only** the speaking indicator and call V5 `BuddyListenService.onTtsFinished(token)` (no longer calls `updateOverlay()` or cancels ongoing result pulse/motion).
   - Guarded stale `finishTts` so an old utterance callback cannot consume `activeListenTtsToken` for a newer utterance.
   - Timed result expiry resets cleanly to `IDLE`; Stop / protected screen / new accepted wake immediately invalidate pending old speech and clear the speaking indicator.
3. **V5 file share confirm-time re-verification (`SafeFileShare.java`, `MainActivity.java`)**:
   - Adds `SafeFileShare.verifyUnchangedOnConfirm(...)` and runs it on the `io` executor when the user taps **Open Sharesheet**: re-reads the `content://` URI and verifies MIME match, byte count, SHA-256, and privacy checks are unchanged. If changed, truncated, unreadable, locked, cancelled, or stale → refuses, increments `shareRequestToken`, and asks the user to reselect.
   - Preserves narrow `EXTRA_STREAM` + `ClipData.newRawUri` + `FLAG_GRANT_READ_URI_PERMISSION`, zero auto-send, and `"Android Sharesheet opened (NOT sent or delivered)."`
4. **Tests & CI workflow**:
   - Added `tests/LanguageOutputFlowTest.java` (38 checks), `tests/OverlayStateTrackerTest.java` (19 checks), and extended `tests/SafeFileShareTest.java` (21 → 28 checks).
   - Added `LanguageOutputFlowTest` and `OverlayStateTrackerTest` to `.github/workflows/stable-beta.yml` without weakening any prior assertion.

## Exact Verification Scope (`V6_SUITE_EXIT=0`)
- `PYTHONDONTWRITEBYTECODE=1 python3 tests/check_project.py`: **9 tests OK** (`CHECK_PROJECT_EXIT=0`).
- Pure Java `--release 17`: **26/26 suites passed** (13 original + 13 new, including `SafeFileShareTest` 28, `LanguageOutputFlowTest` 38, `OverlayStateTrackerTest` 19).
- Host Python Ohm's law fixture (`v6-java-tests/code-export/ohm_law_example.py`): `2 A x 12 ohm = 24 V`, `0 A x 12 ohm = 0 V`.
- Host PyAV media trim/mute fixture: `1V+1A` input unchanged → `5.0 s`, `1V+0A`, `120` GREEN frames (`RED: 0, BLUE: 0, OTHER: 0`).
- Android SDK 35 `--release 17` compile-check: main `frontend` + `backend` (`ANDROID_MAIN_COMPILE_EXIT=0`, pre-existing deprecation note only) and `androidTest` (`ANDROID_TEST_COMPILE_EXIT=0`).

## Still Unverified / Remaining Gates
- **Gradle APK build, lint, signature/permission diff vs B21.1:** blocked offline (no AGP `8.7.3` / Gradle `8.9` cache, no GitHub access).
- **Android 14/16 emulator (`LaunchRegression`, `MediaExportUiTest`, `beta_upgrade.py`, `coexistence.py`) & Android `MediaCodec` runtime:** not tested (no `/dev/kvm`). Confirm B22 CI `result overlay movement` passes on real Android 16 emulator after authorized CI run.
- **Physical HONOR X9c hardware:** real acoustic Tamil/Tanglish/English ASR, confidence scores, overlay/TTS interaction, 5-min background, network recovery, and confirm-time modified-file SAF behavior not tested.
- **Live translation / AI providers:** no live Gemini/OpenAI API calls or keys tested. Translation accuracy is NOT proven by synthetic fixtures.
- **Future scope:** V7 optional full-duplex audio remains deferred until after V6 emulator/hardware verification and separately authorized eligible provider access.
