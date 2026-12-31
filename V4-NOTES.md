# Buddy Beta — V4 Isolated Candidate Notes

- **Parent baseline:** Isolated copy of V3 (`Buddy-Beta-Candidate-v3-Source.zip`, SHA-256 `7c2e712dfd5c604cffb92f152bcc929ca662be24f0b6c9c20eabf7e226c1ea87`). V3 is separately in external GitHub B22 CI; V4 is an independent local candidate, not an automatic update.
- **Identity preserved:** `com.vijay.joyride.beta`, `app/build.gradle`, `app/src/main/AndroidManifest.xml`, and `frontend/src/main/res/xml/controls.xml` unchanged. Zero new permissions.

## V4 Changes
1. **Strict RFC 8259 JSON parser & schema validator** (`StrictJsonParser.java`, `AiResponseDecoder.java`): replaced partial regex extraction in `BuddyToolRouter.parseStructuredModelToolCall()`. Rejects duplicate keys, multiple payloads/trailing tokens, comments, single quotes, unquoted keys, lone surrogates, unescaped control characters, excessive nesting/keys/size, extra/unknown fields, non-allowlisted tools (`SHELL`, `RUN_CODE`, `ACCESSIBILITY`, `SEND_MESSAGE`, `SEND_EMAIL`, `DELETE_NOTE`, `CLICK`, `TYPE`, `PAY`), duplicate call IDs, stale tokens, and financial/credential/browser targets.
2. **Testable AI provider transport boundary** (`AiTransport.java`, refactored `AiClient.java`): removes `org.json` dependency so the full Gemini/OpenAI envelope extraction and validation run on host JVM against synthetic mock fixtures. Preserves `setInstanceFollowRedirects(false)`, `PrivacyPolicy.cloudTextAllowed`, session-only API key (no persistence/extraction), and zero images/history. Clears reply and tool proposal on malformed, HTTP error, network, timeout, cancel, or locked responses.
3. **Reviewed AI tool flow in `MainActivity.java`**: displays text reply (available for preview/copy/code export, never claimed executed), adds `Cancel AI request` button and `Test AI tool flow (synthetic • not live AI)` button, presents explicit user review dialog before dispatching only `OPEN_APP`, `LOCAL_WORK`, `ADD_NOTE`, or `LIST_NOTES` with a fresh safety-gate and lock check.
4. **Opt-in local reminder** (`LocalReminderSpec.java`, `ScheduledMessageReceiver.java` `ALARM_REMINDER = 1702`, `MainActivity.java` `Local reminder (opt-in)`): private local notification only, explicit confirmation, truthful inexact-delivery disclosure (`setAndAllowWhileIdle`, no `SCHEDULE_EXACT_ALARM` permission), cancel button, no background sending, rejects credentials/banking/payment text.
5. **New host test suites** (`AiStructuredClientTest.java`, `BuddyVoicePathTest.java`, `LocalReminderSpecTest.java`) added to `.github/workflows/stable-beta.yml` alongside all prior suites.

## Research Catalog Alignment
Informed by `Buddy-Research-Catalog-50.md` (#1 Panther Raj, #5 Alia, #7–11 Gemini Live/function calling/async cancel, #14 IAM isolation, #15 structured JSON validation, #19–22 SpeechRecognizer/TTS/FGS, #27–32 Canvas face/generation tokens/UI state, #34–38 local notes/inexact alarms/notifications, #39–42 SAF/Media3 non-edit-list trim, #46–50 signing/CI discipline). No external code, assets, keys, or media copied.

## Still Unverified / Remaining Gates
- **Android Gradle APK build, lint, signature/permission diff vs B21.1:** blocked offline (no AGP `8.7.3` / Gradle `8.9` cache, no GitHub access).
- **Android emulator / `LaunchRegression` / `MediaExportUiTest` runtime:** not tested (no `/dev/kvm`).
- **Real HONOR X9c voice wake, mixed-script acoustic ASR, `onRmsChanged`, TTS playback, overlay motion, local reminder delivery, and `MediaTrimEngine` `MediaCodec` execution:** not tested.
- **Live Gemini / OpenAI API calls:** not tested (no authorized user API key; Antigravity entitlement not used).
