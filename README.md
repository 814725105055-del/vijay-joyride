# Buddy B6 — puffy floating pointer companion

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
