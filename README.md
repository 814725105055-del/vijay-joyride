# Buddy B3 — Universal Android app launcher and assistant

B3 extends B2 with an Android-wide launcher instead of hard-coding only WhatsApp.
It supports Android 11+ and keeps the original on-demand screen understanding,
voice input, speech output, optional AI providers and confirmed accessibility actions.

## Commands

Start the app and tap **Speak to Buddy**, then speak (Tamil or English), or type:
- `Buddy open Facebook`
- `Buddy open Gmail`
- `படி YouTube ஓபன் பண்ணு`
- `படி கேமரா திற`
- `Buddy list apps` (or tap Browse installed apps)
- `Buddy email: Your message` (review draft, pick mail app, choose recipient, send yourself)
- `Buddy share: Your message` (review draft and choose any compatible app)
- `Buddy WhatsApp message: Hello`

Installed launcher activities are resolved dynamically via Android PackageManager.
The user chooses if multiple apps match. The app list is handled on-device and
not uploaded to an AI provider. Work profile apps, restricted packages, or apps
without a launcher may not appear. Mail/share intent support varies by target app.

## App control

The included Android accessibility service offers explicit opt-in screen capture,
a local screenshot preview, approved screenshot submission to the user's AI
provider, and one-shot actions such as unique-label click, scroll, typing into a
focused field, home and back. This can work across apps that expose compatible
accessibility nodes. Enable it manually in Android accessibility settings.
Secure device locks, app PINs, permissions, protected content, system security
screens and app-specific limitations still apply. There is no root, secret
background access, bulk account access, silent email reading/sending, or
unattended full-device control. Email/message drafts use the normal Android
picker and sending remains in the destination app.

## Build

The root folder contains the full Android project, including .github/workflows/build.yml.
For GitHub: upload it to your repository, open Actions, then Build Buddy B3 APK.
On success download Buddy-B3-APK; extract Buddy-B3-debug.apk. The workflow
runs source checks, 15 Java command test cases, assembleDebug, lintDebug, APK
signature verification and outputs a SHA-256 digest.

Local build: JDK 17, Android SDK 35 and Gradle 8.9, then
`gradle :app:assembleDebug :app:lintDebug`.

See B2-REFERENCE.md and B1-REFERENCE.md for details of the earlier versions.
Voice activation in B3 remains tap-to-talk. General chatbot responses require
an API key (Gemini free tier where eligible). No claim of unlimited free AI.

## Status

Six local static checks passed; Java tests, Android compilation and on-device
testing are pending. GitHub target access has not been granted for writing.
Do not describe this as a tested APK or a deployed project.

Official Android documentation:
- https://developer.android.com/training/package-visibility/declaring
- https://developer.android.com/guide/components/intents-common
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService
