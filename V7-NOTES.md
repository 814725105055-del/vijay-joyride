# Buddy Beta — V7 Isolated Candidate Notes

- **Parent baseline:** Isolated copy of V6 (`Buddy-Beta-Candidate-v6-Source.zip`, SHA-256 `ea05809c6e6ed9ce7292dd1f94d6b8b6825652e5be9e1051ebe96cecbf93c8d1`, 337,875 B, 146 files). V6 and all earlier snapshots remain untouched.
- **Note on separate B22 CI:** Separate GitHub commit `3883a87b892f4c7e70c77acc9e044a31c1a4a43e` (run `52883477040`) passed 43 synthetic Android 16 tests, Android 14 `27->28` clean upgrade, and B21.1 coexistence. Those results do **NOT** prove V6/V7 Android runtime or physical HONOR X9c behavior.
- **Identity & permissions preserved:** `com.vijay.joyride.beta`, `app/build.gradle`, `app/src/main/AndroidManifest.xml`, `frontend/src/main/res/xml/controls.xml`, and all 43 instrumentation assertions in `LaunchRegression.java` are byte-identical / unweakened. Zero new permissions, zero new dependencies.

## V7 Changes
1. **Explicit multi-language `CODE_WORK` mode (`CodeOutputFlow.java`, `CodeExport.java`, `LanguageOutputFlow.java`, `MainActivity.java`)**:
   - Added `CODE_WORK` as a 4th mutually exclusive mode alongside `COMMAND`, `DICTATE_SOURCE`, and `WRITE_PROPER_ENGLISH` (`allowsToolDispatch(CODE_WORK) == false`). Recognized/typed input is plain data only — never routed to Android tools, shell, or auto-execution.
   - Added `C#` (`.cs`) plus language/extension lookup helpers (`languageLabelForExtension`, `supportedLanguageLabels`, `defaultExtensionForLanguage`) in `CodeExport.java`.
   - Strict JSON schema (`{"filename","language","source","explanation"}` ONLY): rejects `tool_call`, unknown/extra/duplicate keys, multiple payloads, malformed JSON, non-string fields, path traversal, unsupported extensions (`.apk`, `.exe`, `.dex`, etc.), language/extension mismatch, secrets/PEM keys in source or explanation, oversized payloads, cancelled/low-confidence/banking/OTP requests, and stale tokens. Reuses `CodeExport.prepare(...)` directly.
   - Dedicated `Code work` panel in `MainActivity.java`: target language spinner, preserved original request box, exact provider/model/request review dialog before send, synthetic fixture button (strictly labeled), editable filename & monospace source preview, selectable explanation, explicit `Copy reviewed code`, `Export code file (SAF • verify)` (`ACTION_CREATE_DOCUMENT` with read-back hash/name/size/UTF-8 check), explicit single-retry button when retryable, and clear-on-failure state reset.
   - Zero auto-execution, zero shell, zero repo writes. Unknown prompts return honest `unavailable`.
2. **Provider transport hardening & recovery (`ProviderRecovery.java`, `AiClient.java`)**:
   - Added `ProviderRecovery` enforcing `CONNECT_TIMEOUT_MS = 15_000`, `boundedReadTimeoutMs` clamped `[1_000..60_000]`, `MAX_ENVELOPE_BYTES = 2_000_000`, secret redaction (`[REDACTED]`), typed error categories (`AUTH_401`, `RATE_LIMIT_429`, `SERVER_5XX`, `NETWORK`, `TIMEOUT`, `CANCELLED`, `STALE`, `OVERSIZED`, `MALFORMED`, `SAFETY_BLOCKED`, `UNAVAILABLE`), and explicit-only bounded retry (`maxExplicitRetries = 1`, zero automatic retry/replay, zero duplicate tool call).
   - Hardened `HTTPS_TRANSPORT` (`setInstanceFollowRedirects(false)` preserved), `askWithTransport`, `askEnglishOnlyWithTransport`, and added `askCodeOnly` / `askCodeOnlyWithTransport`. Oversized responses are rejected even from injected fake transports.
   - Active AI/translation/code requests cancel cleanly on `cancelAiRequest()`, mode switch, `onDestroy()`, and `onStop()` when device is locked.
3. **Preserved V5/V6 functionality:** V6 `WRITE_PROPER_ENGLISH` & `DICTATE_SOURCE` separation, `OverlayStateTracker` + `BuddyFaceView` independent TTS wave indicator (never overwriting result label/badge/motion), V5 `VoiceSessionController` single-mic-owner & half-duplex TTS pause/resume, V5 `SafeFileShare` confirm-time re-verification, notes, reminders, media trim/mute SAF UI, and existing `CodeExport` dialog.
4. **Tests & CI workflow**:
   - Added `tests/CodeOutputFlowTest.java` (53 checks, exports & read-back-verifies all 13 synthetic Ohm's law fixtures).
   - Added `tests/ProviderRecoveryTest.java` (19 checks using injected fake transport).
   - Added `Code work` mode radio-button assertion in `app/src/androidTest/java/com/vijay/joyride/MediaExportUiTest.java` (compile-check only; runtime NOT TESTED).
   - Updated `.github/workflows/stable-beta.yml` with both new suites without weakening any prior assertion.

## Exact Verification Scope (`V7_SUITE_EXIT=0`)
- `PYTHONDONTWRITEBYTECODE=1 python3 tests/check_project.py`: **9 tests OK** (`CHECK_PROJECT_EXIT=0`).
- Pure Java `--release 17`: **28/28 suites passed** (13 original + 15 new, including `CodeOutputFlowTest: 53`, `ProviderRecoveryTest: 19`).
- **Trusted authored synthetic Ohm's law fixtures executed on host VM** (`2 A x 12 ohm = 24 V`, `0 A x 12 ohm = 0 V`; NOT arbitrary generated code, NOT live AI):
  - **Passed:** Python (`python3`), Java (`javac`/`java`), JavaScript (`node`), C (`gcc -O2 -Wall -Wextra`), C++ (`g++ -std=c++17 -O2 -Wall -Wextra`), Go (`go build`), Rust (`rustc -O`), Shell (`bash`).
  - **Not executed (UTF-8 export/read-back verified only):** Kotlin (`kotlinc` absent on host VM), C# (single-file compile skipped).
- Host PyAV media trim/mute fixture: `1V+1A` input unchanged -> `5.0 s`, `1V+0A`, `120` GREEN frames (`RED: 0, BLUE: 0, OTHER: 0`).
- Android SDK 35 `--release 17` compile-check: main `frontend` + `backend` (`ANDROID_MAIN_COMPILE_EXIT=0`, pre-existing deprecation note only) and `androidTest` (`ANDROID_TEST_COMPILE_EXIT=0`).

## Still Unverified / Remaining Gates
- **Gradle APK build, lint, signature/permission diff vs B21.1:** blocked offline (no AGP `8.7.3` / Gradle `8.9` cache, no GitHub access).
- **Android 14/16 emulator (`LaunchRegression`, `MediaExportUiTest`, `beta_upgrade.py`, `coexistence.py`) & Android `MediaCodec` runtime:** not tested (no `/dev/kvm`).
- **Physical HONOR X9c hardware:** acoustic wake/ASR/TTS, `Code work` UI/SAF round-trip, 5-min background stability, network recovery, and real latency not tested.
- **Live Gemini/OpenAI API calls & real code-generation quality:** not tested (no live keys, no network calls). Synthetic fixtures do NOT prove live model output quality.
- **Future optional full-duplex audio:** deferred until separately authorized provider and physical device evidence.
