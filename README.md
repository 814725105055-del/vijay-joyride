# Vijay Joyride — Buddy B16

Full Android Java source is in [frontend](frontend) and [backend](backend). Automated tests are in [tests](tests), build workflow in [.github/workflows/build.yml](.github/workflows/build.yml). See [CHANGELOG.md](CHANGELOG.md) for version history.

## B6 — puffy floating pointer companion

B6 refines the curved pointer into a soft, plump, pearl-mint character with a 60dp floating window, bigger eyes, stronger smiling/crying expressions, breathing and spin. It remains a small floating Android accessibility overlay with blinking eyes,
smiling, tearful, tired, listening and working expressions. While processing it spins; the same eyes and mouth animate. The Preview Buddy animation button cycles through five expressions without any API key. The animation is
procedural status feedback, not AI training or actual feelings. Drag it to any
visible position; tap to open Buddy voice and capture a permitted screen,
or to execute an already approved action. Hold while idle to pause the overlay.
Tap during motion to cancel. Screenshot transmission still requires approval.
The cursor visibly moves toward the actual resolved UI node before an approved
click, text entry or scroll. If the app, target window or target bounds change,
the action cancels. Intent-based app launches are not fake pointer taps.

Open YouTube with "Buddy YouTube" or use "Buddy YouTube search: song title" /
"Buddy YouTube play song title" to open a search page; select the video yourself.
The app does not claim to have watched the song or automatically play it.
All B3 capabilities remain; see B3-REFERENCE.md for setup and restrictions.

A visible overlay works only while the user-enabled accessibility service is
running. This is still tap-to-talk, not always-on microphone wake-word detection.
The icon is not displayed through protected device locks as a way to bypass them.
No root is required. Cloud chat uses the user's own supported API credentials.

GitHub Actions builds the debug APK, runs local command tests, checks the APK
signature and checksum, and tests launch/greeting/cursor dragging on an Android
16 emulator. Real-device microphone and other app-specific interactions require
device testing. See workflow results for the actual current test status.

## B7 financial protection
Payment/UPI/banking apps are excluded from app discovery, direct launch and share destinations. Screen access is denied in detected financial apps, browsers, password fields and screens with recognized payment/banking labels. Browsers can be opened manually or by name but Buddy will not read or control them. Rules are local and best-effort: novel apps and image-only financial content may evade identification. Never use Buddy on financial screens or share financial information. Disable accessibility when not needed. No lock-screen bypass or automatic sending.

## B8 — more offline commands
Open any discoverable non-financial launcher app by name: Buddy open Gemini,
Buddy open Google, Buddy open ChatGPT, or Tamil app aliases. Google search
requires the installed Google app. No login bypass or free-tier quota bypass.
Click the floating Buddy after opening a permitted app and focusing the intended
text field. Use "Buddy type: வணக்கம்", "Buddy click: Search",
"Buddy scroll down", "Buddy scroll up", "Buddy go back" or "Buddy go home".
These local commands need no model or API key, but require a permitted fresh
screen capture, explicit action confirmation, and a final tap on the Buddy
cursor. Text is inserted, not automatically submitted. Browser, financial,
password, system security and locked screens remain restricted.
The command examples and regression tests are rule-based expansions, not model
weight training. Remote Gemini and OpenAI chat still require supported API keys.

## B9 — train known shortcuts locally

Use `Teach: my assistant = Buddy open Gemini` or `Learn reply: my nickname = Vijay`; approve the lesson once. Then say the phrase, or type it offline. Up to 100 exact-match lessons persist in private local app preferences; remove them using Saved offline lessons. Only known commands may be taught; no recursion, finance or safety overrides. Do not store secrets. This is user-taught phrase mapping, not model weight training.

Offline-only mode disables Buddy cloud chat and uses Android's on-device recognizer on API 31+ only if supported for the chosen language. If Tamil speech is not supported or a language pack is absent, it fails closed to typed input. It does not silently switch to cloud speech. Opening other apps does not disable those apps' internet access. TTS depends on installed device voices.

### Considered free/open-source upstream projects (not bundled or copied)
- https://github.com/k2-fsa/sherpa-onnx — Apache-2.0 offline speech engine; Android models and ABI packages require model/license validation, size and latency testing.
- https://github.com/ggml-org/llama.cpp — local LLM runtime; quantized language model requires separate model licensing, storage and RAM compatibility checks.
- https://github.com/google-ai-edge/LiteRT-LM — Apache-2.0 on-device inference runtime. Model license and device support are separate.
- https://developer.android.com/reference/android/speech/SpeechRecognizer — Android on-device recognition API used now.
No external source code or model weights are copied into B9. This tiny build intentionally avoids large native LLM/speech model downloads until compatibility can be established.

## B10 — offline teaching form and gesture regression fixes

Use Teach Buddy a shortcut to enter your phrase and either a known command or a canned reply. Review and save. The same restrictions as B9 apply. B10 also explicitly handles touch down, move, up, cancel and long press on the floating cursor, and improves emulator test diagnostics.

## B11 — first-run gift and permission setup

The gift opens, Buddy spins twice, then a setup page shows microphone, accessibility and optional battery settings separately. No automatic permission grants. Skip any step, start Buddy, and replay setup any time. Code is physically split into frontend and backend source sets compiled into one APK. Backend means local device logic and approved API clients, not a separately deployed server.

## VS Code development

See [VS-CODE.md](VS-CODE.md). The project includes VS Code tasks for prerequisite checks, source tests, APK build/lint, and authorized ADB installation.

## B12 — HONOR guidance and manual payment assist

Use the explicit command Buddy pay 500 to Sudarshan, or open Prepare payment draft. A name is only a label; the user must independently verify and enter the exact UPI ID. Confirm the separate draft, then choose a trusted payment app if it supports generic UPI intent. Buddy clears screen data and disables its accessibility service before the handoff; re-enable it manually afterward. It never reads payment screens, enters PINs, authenticates, sends money or verifies transaction success. No payment data is stored or sent to AI. UPI app compatibility and fingerprint/PIN behavior are controlled by the payment app, not Buddy. No live payment test. HONOR MagicOS guidance is conditional on device manufacturer; physical X9c testing remains pending.

## B13 — quick start

Start → microphone (optional) → accessibility (optional) → Buddy. Gift animation is short. The main screen shows Start Buddy, voice, text command and Settings. Advanced controls and API keys are collapsed. Cursor size is adjustable from 44–100 dp. Local commands and lessons never require a paid model; consumer ChatGPT/Gemini can be opened normally, while integrated AI replies require provider-supported API access. No account sign-in or API key required for startup.

## B15 — language, speaker, image sharing

Settings offers Tamil, English, Telugu and Tanglish. Language preference controls recognition and supported local/AI reply styles; Tanglish uses Tamil recognition and English-India speech for approximate pronunciation. Installed speech engine voices and language packs determine actual audio. Android media routing controls Bluetooth/headphone/speaker output. Turn Speaker off for text-only; no microphone changes. Use Buddy share photo to select one image via Android photo picker and choose a non-financial destination; no storage permission, no automatic sending. Call requests with explicit phone numbers open a review dialog and dialer only; user presses Call.

B15: natural spoken local commands without a required colon; visible speech
transcript and timeout; one microphone request at a time; voice fallback when
screen capture fails; direct photo shortcut. Named messages show intended
recipient and draft; user chooses the matching chat and confirms Send.
No new storage or contacts permissions. Protected-screen safeguards retained.


## B16 candidate — hands-free, local-first
From the visible Buddy activity, enable Accessibility, microphone and notifications, then Start Buddy. The foreground service uses Android on-device speech recognition in repeated sessions with short restart gaps. Android's recognizer is not a dedicated continuous wake-word engine; device speech packs, mic contention and OEM process management affect reliability, power and latency. No cloud background audio, no boot auto-start, no recording storage. Keep notification visible and stop from the notification or app. Wake word + command or wake word and a seven-second follow-up. No action on lock screen or detected financial apps. Existing screenshot approval remains for manually requested AI screen actions.

- Say Hey Buddy open WhatsApp; Hey Buddy type hello; Hey Buddy click Search; Hey Buddy scroll down.
- Grant Contacts in Buddy Settings for WhatsApp named messages. Say Hey Buddy message Hari saying Hi. Exact saved display name plus one distinct valid international phone number required; Tamil name must match the saved name. WhatsApp deep link opens the chat and prefilled body; send only after verified header and exact body, no automatic retry; return home after composer clears. This is submission, not delivery proof.
- Experimental Instagram: Hey Buddy instagram message @username saying Hi. Strict visible username and known layout IDs; fails closed on unknown layout, a nonempty existing draft or ambiguity. Not verified on real Instagram.
- Optional notification access: Hey Buddy read message from Hari on Instagram / WhatsApp. Reads only the latest matching active notification (not deleted notifications, chat history, or private archives). Notification access is wide at OS level; the code filters to these apps and exact requested sender and does not store content. Disable permission any time.
- No paid subscription required for supported local routes; existing optional provider API UI remains for chat. Background unknown commands do not invoke external AI. Financial automation/payment handoff disabled.
- APK and emulator checks via GitHub Actions; speech recognition reliability, actual app UI, end-to-end latency/battery and HONOR X9C validation remain pending until tested. 

## B17 candidate: on-demand group notices, Tanglish, search, schedule
- Say “Hey Buddy, check notifications” for active WhatsApp/Instagram notice counts. “Hey Buddy, read messages in Second Year EEE on WhatsApp” reads the latest available exact conversation notification, including sender when MessagingStyle supplies it. It does not open an arbitrary chat or recover dismissed notices. No automatic reading, storage or cloud sharing. Notification access is granted separately by the user.
- Direct voice type/send converts Tamil script to approximate offline Tanglish; English and recipient names are preserved. This is transliteration, not model training. Verify the message where accuracy matters.
- “Hey Buddy, search Google for ...” or “Hey Buddy, search YouTube for ...” opens native search. “Hey Buddy, follow Instagram @username” attempts one exact verified profile follow; unrecognized layouts stop. No sign-in, password, OTP or other protected-screen automation; Android password manager/user confirmation remains manual. Search result selection, image/video download and automated media sharing are not implemented in this candidate.
- “Hey Buddy, schedule WhatsApp message to Hari saying Hi at 18:30 tomorrow” schedules one inexact local alarm, replacing any previous schedule. “Cancel scheduled message” cancels it. Android may delay alarm delivery; after 10 minutes, while locked, without running services or when busy, Buddy posts a failure notice instead. No retry; schedules are lost on reboot, force stop or app removal. Notification permission required. Actual app submission/delivery not verified by tests.
- Runs 20 repeated parser/transliteration/schedule regression suites and the existing emulator smoke test. Host parser benchmark is not phone speed. Offline recognition speed, power consumption and app-specific UI remain device-test items.

## B18 candidate — general commands, not named-person hardcoding
Synthetic tests use diverse names and 500 generated contacts; no real address book is used. WhatsApp still requires one exact contact with one valid international number; Instagram requires a spelled exact username. Examples never restrict allowable recipients. Say "Hey Buddy, share link https://github.com/owner/repo to NAME on WhatsApp" (or "on Instagram" using exact username). Links are sent as text; no guessed search result, media download, or arbitrary browser automation. "Search Instagram for @username" opens and verifies an exact profile when known UI fields are available. "Sign in to APP" opens and verifies the app, but delegates passwords, saved password selection, biometrics and OTP to the user. Short status messages are spoken only when sound setting is enabled. Launch verification uses a bounded poll, not a false claim of successful login or search results. This is rule-based coverage, not a trained neural network.

Upstream research (no external code or model artifacts incorporated):
- Dicio: https://github.com/DicioTeam/dicio-android — modular on-device skills, GPL-3.0; Tamil is not in the referenced supported-language list.
- sherpa-onnx: https://github.com/k2-fsa/sherpa-onnx — Android streaming speech and keyword spotting; investigate a licensed custom Hey Buddy model, benchmark before bundling.
- Vosk: https://github.com/alphacep/vosk-api — offline speech; official main language list does not establish Tamil support. Validate model provenance, license, Tamil accuracy and RAM.
- openWakeWord Android port: https://github.com/msnilsen/openwakeword-android — model and runtime licensing differ; no bundled pretrained model adopted.
Keep current small native recognizer path until a wake-word model and real low-end-device tests demonstrate a benefit.

## B19 candidate — speech recovery for HONOR language error
The B18 physical screenshot showed Android on-device language error; floating Buddy worked but speech service stopped. B19 tries the selected offline locale and English India/US fallback. On explicit per-start consent it can also try the installed system speech service, which may transmit ambient microphone audio to that provider while listening. Offline-only never creates the network-capable recognizer. Candidate selection is finite, with bounded retries; the persistent notification shows provider mode and language, and a separate recovery notification remains when all providers fail. No device data collected or uploaded by Buddy's local commands. Real device speech provider, voice latency, battery impact and Tamil availability still need testing. Android system recognizer is not a dedicated continuous wake-word engine. Use “Allow online fallback” only if you accept the selected recognizer's audio handling.
Added exact-name contact dialing (dialer opens; user presses Call). No CALL_PHONE permission. Login, full chat history, automatic search-to-media delivery and unrestricted cross-app planner are not completed.


## B20 internal privacy candidate — not a final release

Supersedes earlier screenshot and cloud-history descriptions. Buddy no longer requests screenshot capability or captures pixels. Floating-icon context contains only the destination package and monotonic timestamp for 60 seconds. Local navigation is based on accessibility nodes, checked against the destination package, and no cloud model can propose or execute UI actions. Cloud AI is text-only, review-per-request, no prior conversation or attachment; heuristic credential/email/number filters fail closed for obvious secrets but cannot guarantee all personal data is identified. All TTS uses installed offline voices. Offline speech is default; system speech remains explicitly opt-in (may transmit audio to the selected Android provider). Background recognition is paused with screen off or protected window, resumes when unlocked and eligible, and requires the full Hey Buddy prefix outside an armed follow-up.
Photo selection uses Android's picker, not broad storage access. Only one selected photo URI is forwarded to allowlisted WhatsApp or Instagram packages; recipient review and final manual send remain necessary. Generic click-send/share/upload controls are blocked; explicit message flows still need exact target and body checks. No screenshot uploads, no application telemetry, no personal data used in tests or training. No promise of zero leakage by third-party apps, Android speech provider, keyboard or OS.
Release gate: physical HONOR test with consent and synthetic data; verified hands-free latency/RAM/battery, recipient verification and negative tests for wrong recipient, notification content, permissions revoked, screen off, lock, and banking exclusion; dedicated keyword model and media/scheduled workflows are still pending. Do not present internal APK as stable until gate passes.

Offline model recovery: Settings → Check / install offline speech language asks Android (API 33+) whether the selected locale is installed, pending, supported or unavailable. Download is explicitly approved, does not start the mic, and reports model-provider success/pending/error. Physical provider support still needs verification.

Latency: common app names resolve their known launch package directly (no installed-app inventory scan on that path), with security policy rechecked at launch. Other/OEM apps use existing discovery. IME requests no personalized learning; this is an Android keyboard hint, not a guarantee. CI records aggregate emulator memory after cursor smoke test, not an HONOR physical measurement or a live microphone soak.
