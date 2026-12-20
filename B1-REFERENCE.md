# Vijay Joyride

A standalone, independently implemented Android assistant inspired by the workflow of
[joyride-import](https://github.com/814725105055-del/joyride-import). Intended for
[814725105055-del/vijay-joyride](https://github.com/814725105055-del/vijay-joyride).

## What changed from the original?

The original Joyride README (reviewed on December 20, 2026, repository commit 27703b0)
describes a Skydive port with ChatGPT sign-in, accessibility controls, screen and
microphone sharing, JDK 21/Android SDK 37, and ARM64 Android 13+ support.
Vijay Joyride is an independent Java project rather than a line-by-line fork.
It replaces the Skydive/ChatGPT login and continuous session with documented
OpenAI Responses or Gemini generateContent requests. No private endpoints,
root, kernel module, WebRTC, ChatGPT subscription or original signing key required.

## Requirements

- Android 11 (API 30) or newer; Android 13+ recommended.
- Internet, a working speech recognition app and a text-to-speech engine (optional).
- Your own API key for one provider. API account access, billing and model availability
  are separate from ChatGPT subscriptions. Providers may charge for requests.
- For personal sideloaded testing only. The app is not reviewed for Play Store
  accessibility requirements and is not a production credential-management solution.

## Build without a PC using GitHub Actions

1. Extract the ZIP so that `settings.gradle`, `app/`, and hidden `.github/` are at
   the root of the repository. Do not upload the ZIP itself as the only repository file.
2. Commit the files to your empty `vijay-joyride` repo. If it already has important
   files, use a separate branch and review conflicts rather than overwriting them.
3. In GitHub, go to **Actions → Build Vijay Joyride APK → Run workflow → Run workflow**.
   A push to main also starts a build. Actions must be enabled in repository settings.
4. Open the run; after success, download the **VijayJoyride-APK** artifact. Extract it.
5. Install `VijayJoyride-debug.apk` on your phone. Android may ask you to allow
   installation from the browser or file manager; review the permission and only
   install builds from your repository. Revoke the permission afterwards if desired.

The CI builds a debug APK, runs Android lint, verifies the APK signature, and
provides a SHA-256 checksum. A debug APK from another run may have a different
signing key; Android may require uninstalling the old version first. This will
remove old app data. For stable updates, use a private release-signing key in a
proper signing pipeline; never publish a keystore or passwords.

### Upload from Android with Termux

Install Termux from a trusted official distribution. Place the downloaded ZIP in
Downloads, and run:

```sh
pkg update
pkg install git unzip gh
termux-setup-storage
gh auth login --hostname github.com --git-protocol https --web
gh auth setup-git
cd ~
git clone https://github.com/814725105055-del/vijay-joyride.git
mkdir -p joyride-unpacked
unzip ~/storage/downloads/vijay-joyride-source.zip -d joyride-unpacked
cd vijay-joyride
git status
```

If this is an empty repository, run the following. Otherwise create a new branch,
review the existing files and resolve conflicts before copying/committing.

```sh
cp -a ~/joyride-unpacked/vijay-joyride/. .
git add .
git commit -m "Build standalone Vijay Joyride Android assistant"
git branch -M main
git push -u origin main
```

If Git asks for an identity, set your own using `git config user.name` and
`git config user.email`. Never use a force push or post a GitHub token in chat.
You can also use the GitHub web interface to upload the extracted files, but make
sure the hidden workflow directory is included.

## Build on a computer

Install JDK 17, Android SDK platform 35/build-tools 35.0.0 and Gradle 8.9.
This source distribution intentionally has no binary Gradle wrapper JAR.
Use Gradle 8.9 directly or import the root folder in Android Studio and select
Gradle 8.9 with JDK 17. To generate a wrapper later, run
`gradle wrapper --gradle-version 8.9` using your trusted Gradle installation.

```sh
gradle --version
gradle :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Using the assistant

1. Launch Vijay Joyride. Select OpenAI or Gemini. Enter a model ID that your
   account supports and your own API key. Example defaults are editable.
   Create keys at https://platform.openai.com/api-keys or
   https://aistudio.google.com/apikey. The key is held only in the current Activity
   and request memory, never committed or written to disk by this app. For any
   distributed/production app, put provider credentials behind a secure backend.
2. Choose Tamil (India) or English (India). Type a command or tap **Speak command**.
   The Android speech recognizer transcribes the command; the user must tap Ask AI.
   Speech recognition and TTS availability and their privacy behavior depend on
   the installed Android speech engines.
3. For screen analysis, tap **Enable Android accessibility controls** and enable
   Vijay Joyride Controls in Settings. Android 13+ may restrict sideloaded apps.
   Follow your device's official instructions and only enable access if you
   trust the exact APK and understand that an accessibility service has broad access.
   The service does not attempt to bypass Android restrictions.
4. Open another app (e.g. a calculator or notes app), then tap **Joy • capture**.
   The app shows a local preview of the screenshot. Secure screens may fail;
   password fields are rejected where Android identifies them. If the screen
   contains private data, discard the snapshot instead of sending it.
5. Turn on **Include this snapshot in the next request**, ask a question such as
   "Explain this screen in Tamil", and confirm transmission to the provider.
   Without the switch enabled, only your command is sent. Tap **Read response
   aloud** to use TTS. A screenshot expires after five minutes.
6. For an action, try "Tap the button labeled About", "Scroll down",
   "Go back", or "Type hello in the currently focused text field".
   The model can propose one action, not run it. Review the proposal, tap
   **Approve one action and return to app**, confirm, and then tap
   **Joy • run approved** on the original app within 45 seconds.
7. The service rechecks the package, expiry, visible password fields, and unique
   compatible nodes. If an exact target cannot be resolved it does nothing.
   Always verify that the target screen is still the one you intended before
   executing. No coordinate injection or fallback blind tapping.
8. Long-press the Joy overlay to pause and discard pending work. Use **Show Joy
   capture button** to resume, or turn off Vijay Joyride Controls in Android
   accessibility settings to revoke access completely.

## Architecture and boundaries

| File | Responsibility |
|---|---|
| MainActivity.java | UI, speech recognition via installed recognizer, TTS, preview and approval |
| AiClient.java | HTTPS JSON requests for documented OpenAI and Gemini APIs |
| JoyControls.java | Opt-in accessibility overlay, screenshot, exact label click, focused text entry, scroll, back/home |
| Session.java | In-memory screenshot and expiring, schema-validated, one-shot action |
| controls.xml | Service capabilities; no keylogging, background AI or automatic screenshot transmission |
| .github/workflows/build.yml | CI compile, lint, debug-signature verification and APK artifact |

No background listening, automatic taps or hidden recording. This version does
not reproduce Skydive realtime voice/video streaming, widgets or autonomous
multi-step sessions. Some apps expose no usable accessibility nodes; secure
surfaces may not be capturable; model suggestions may be inaccurate. The AI prompt
discourages consequential actions, but it cannot guarantee them: review the exact
action and current screen before approving. Do not use the assistant for payments,
authentication, sensitive data, or consequential submissions. Screenshots or prompts
sent to providers are subject to their own data policies; the app's local memory
expiry does not erase provider-side data. Android may remove the overlay, revoke
the service, or reject background launches on some manufacturer builds.

## Verification and test plan

The source was generated with static XML/manifest/endpoint/workflow integrity checks
passed; no Android SDK, Gradle, live API keys or device were available in the
authoring environment. Therefore this is uncompiled/unverified-on-device source,
not a tested APK. Use the first GitHub Actions result to confirm build compatibility.

Before relying on it, run these manual tests on a spare test device:
- Launch on Android 11, 13 and 15; rotate the screen; verify key remains session-only.
- Send text to each provider using a real key; test incorrect key and model.
- Try Tamil and English voice input and spoken replies.
- Capture a non-sensitive screen; cancel send; check no network request occurs.
- Capture a secure/password screen; verify refusal or Android failure.
- Approve an exact unique button, a scroll, and typing into a focused test field.
- Reject ambiguous labels; change apps before tapping an approved action; wait 45 seconds;
  discard capture; disable controls. Confirm no action occurs.
- Check activity launch and overlay positioning across your phone vendor's Android UI.

Local static checks: `python3 tests/check_project.py`.

Official API and Android references:
- https://developers.openai.com/api/docs/guides/images-vision
- https://developers.openai.com/api/docs/quickstart
- https://ai.google.dev/gemini-api/docs/image-understanding
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService

This project is independent and not affiliated with OpenAI or the original Joyride team.
