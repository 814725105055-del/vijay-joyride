# Buddy B2 — Vijay Joyride

Lightweight Tamil/English Android personal assistant for Android 11+ (API 30).
This beta extends the standalone Vijay Joyride B1 source; it is not a trained
replacement for the original proprietary Skydive service.

## What works by design in this source

- No app account or ChatGPT login. Local simple commands work without an AI API key.
- Tap the microphone, say Buddy (or படி) with a command, and the installed Android
  speech recognizer returns text. Offline recognition is requested but depends
  on the phone's installed recognition engine. Spoken replies are enabled by
  default when the installed TTS engine supports the language.
- Enter `Buddy`, `படி`, `Buddy open WhatsApp`, `படி வாட்ஸ்அப் ஓபன் பண்ணு`,
  `Buddy what time is it`, or `படி மணி என்ன`.
- Draft a WhatsApp message with `Buddy WhatsApp message: Hello, how are you?` or
  `படி வாட்ஸ்அப் செய்தி: வணக்கம்`. Review it, open WhatsApp, select a recipient
  and tap Send yourself. No hidden or automatic sending.
- Optional general cloud chatbot using the user's Gemini API key (free tier when
  eligible and within quotas) or OpenAI API key. Default model ID:
  `gemini-3.1-flash-lite`; change it if unavailable. Buddy does not share or reuse
  someone else's credentials. Cloud usage is subject to provider limits and fees.
  A free-tier Gemini account may use prompts to improve products; don't send
  confidential data. Recent text-only exchanges (up to three) can be sent for
  context. Clear conversation discards local history. Provider switching clears it.
- Original B1 on-demand screen analysis and separately approved accessibility
  actions remain available. No capture/control while device is securely locked.

## Limitations

This is tap-to-talk, not always-on wake-word detection. Saying Buddy without
starting speech recognition does not wake the app. Background wake-word detection
requires an appropriate local engine/model and explicit foreground microphone
session, platform compatibility testing and visible stop control. Do not loop
Android SpeechRecognizer as a covert continuous listener. A secure device lock
requires user authentication; do not bypass it or access messages while locked.
No provider offers guaranteed no-lag, unlimited free general AI. Local commands
are rule-based, not an offline trained general-purpose chatbot.

## Build and install

Use JDK 17, Android SDK 35, Gradle 8.9:
```bash
gradle :app:assembleDebug :app:lintDebug
```
Or upload the complete extracted source (including the hidden .github directory)
to your repository. GitHub Actions > Build Buddy B2 APK > Run workflow. On
successful completion download Buddy-B2-APK, extract Buddy-B2-debug.apk and
install on a trusted device. The workflow verifies the signature and creates the
SHA-256 checksum. Android may require uninstalling a differently signed B1 APK,
which removes its data. See B1-REFERENCE.md for original upload and accessibility
setup instructions; its version-specific names apply to B1 only.

## Verification

The project integrity check is runnable with `python3 tests/check_project.py`.
The CI also runs nine Java local command routing tests before building. The
authoring environment has no Java compiler/Android SDK, so these Java tests and
APK runtime tests are pending. No APK or GitHub push has been verified.

References:
- https://ai.google.dev/gemini-api/docs/pricing
- https://developer.android.com/reference/android/speech/SpeechRecognizer
- https://developer.android.com/reference/android/app/KeyguardManager
- https://developer.android.com/develop/background-work/services/fgs/service-types
