# Develop Buddy in VS Code

Open this repository folder (not the individual frontend directory). The
app Gradle module compiles the Java source in frontend and backend together.

## Prerequisites
- JDK 17
- Gradle 8.9 on PATH
- Android SDK platform 35 and build-tools 35.0.0
- Python 3
- Android platform-tools on PATH for device installation

Run VS Code's **Tasks: Run Task** and select **Buddy: Check development environment**.
Resolve only missing project tools; never disable machine security or grant unrelated permissions.
Run **Buddy: Run source checks**, then **Buddy: Build debug APK and lint**.
The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

For phone testing, explicitly enable Android developer options/USB debugging,
connect your own phone and approve its device authorization prompt. Run
**Buddy: Check connected Android devices** and **Buddy: Install debug APK (authorized device)**.
The install task requires exactly one connected/authorized Android device;
otherwise adb will refuse or ask you to select a device. Do not bypass Android
permission prompts. Payment, banking and protected screens remain excluded.
Normal Android onboarding still requires the user's choices.

GitHub Actions can build and run Android 16 emulator tests independently of
your VS Code desktop. The B11 workflow run 50609221666 passed on 23 December
2026, including gift onboarding, Tamil greeting, saved offline reply, detected
GPay command denial, non-financial app launch and draggable overlay. No
physical Honor X9C or cloud chat/voice test is established by that run.
