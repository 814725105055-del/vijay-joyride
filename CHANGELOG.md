# Buddy version history
All versions are committed to the repository. Current source is the main branch.

| Version | Feature |
|---|---|
| B1–B3 | Non-root Android assistant, local commands, speech, user-authorized screen and AI APIs |
| B4–B6 | Draggable, animated floating companion and visible cursor movement |
| B7 | Finance app and screen restrictions; Android 16 emulator passed |
| B8 | Google/Gemini app names, offline dictation, clicks, scrolling and navigation |
| B9 | Private, exact-match lessons; on-device speech option |
| B10 | Visual teaching form; explicit gesture handling and stronger emulator diagnostics |
| B11 | First-run gift animation and optional permission setup; split source tree |

B8/B9 built and passed command/policy unit tests but their emulator smoke runs failed at cursor drag (B8) and lesson confirmation (B9). B10 addresses both; consult the B10 GitHub Actions result before calling it verified. No physical-device validation or full offline LLM model training has been performed.

| B12 | HONOR onboarding guidance, locally reviewed payment draft and manual UPI handoff |
