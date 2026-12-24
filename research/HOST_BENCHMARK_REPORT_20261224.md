# 2026-12-24 — Buddy Whisper host benchmark

**NO GO for Android integration.** Actual multilingual models downloaded, SHA-256 verified, converted, and run on public Tamil benchmark audio. The data show poor translation performance for both candidate weights/decoding configurations. No new Android permissions, integration, APK, or paid/gated model usage.

See [provenance](WHISPER_PROVENANCE.md), [aggregate results](whisper_host_results_20261224.json).

## Native candidate: whisper.cpp F16, CPU only, 4 threads

Same 30 distinct FLEURS Tamil clips with parallel English reference (279.9 seconds total); model cold-start each utterance; no previous context; temperature fallback disabled, beam/best-of 1.

| Model | English word edit rate | Exact normalized matches | Median / P95 cold time | Peak child RSS |
|---|---:|---:|---:|---:|
| Tiny | 217.25% (1,297/597 edits) | 0/30 | 3.210 / 7.563 s | 146.1 MiB |
| Base | 248.91% (1,486/597 edits) | 0/30 | 6.018 / 12.636 s | 236.1 MiB |

Edit rates can exceed 100% when output insertions occur. They are **not accuracy percentages or semantic-review scores**. Median per-utterance edit rate was 93.84% for both candidates. There were no empty outputs; this does not establish useful recognition. Aggregate RTF: tiny 0.4100, base 0.7269. The timings include cold process/model load. Earlier compilation/Python inference partly overlapped with native timing; these are indicative host numbers and not a controlled physical comparison or PSS. No physical HONOR measurement.

Original official .pt reference smoke (first three of the 30; 27.06s):
- Tiny: 132.39% word edits, median 7.262s, P95 8.852s, peak RSS 643.1 MiB.
- Base: 92.96% word edits, median 9.426s, P95 10.525s, peak RSS 799.1 MiB.
- Different implementations and subset sizes are not directly comparable. Both loaded correctly as multilingual models. Translation is not reliable enough to ship.

Base native Tamil-script transcription smoke: 3 clips, 43.52% normalized Unicode letter/mark/number edit rate (168/386), 0/3 exact, 6.612s median, 9.287s P95. Not English translation. Tanglish is the existing B20 offline approximate romanization; the B20 CI's BuddyB17Test includes five Tanglish examples. New local Java smoke was not run because javac is absent; no claim of new Tanglish audio evaluation.

## Code and CI

- Fixed the prior text-mode experiment's double-escaped token regex and invalid JSON literal suffix; same 376 train / 44 evaluation templates: 68.18% exact classifier accuracy, eight predictions at ≥0.85, six correct and two high-confidence false suggestions. No deployment; no new independent evaluation. 
- Added deterministic, SHA-256-checked local research-only sample preparation; strict PT/GGML model hashes before inference; distinct translation and Tamil-script tasks; aggregate-only outputs; six unit tests passed locally.
- Native CLI build succeeded. Initial combined build call used an incorrect quantization target; the correct target is `quantize`. Quantization not attempted because quality failed.
- [B20 baseline CI](https://github.com/814725105055-del/vijay-joyride/actions/runs/51391340509) passed source, Java, build/lint/signature and emulator cursor checks (not voice translation). 
- [Research CI](https://github.com/814725105055-del/vijay-joyride/actions/runs/51492741301) passed checks on research commit `2ff414c6da38b5bd8b94a9ef4b3c0b4979513f08`. Model weights/audio/dependencies are not downloaded or uploaded by research CI.

## Next experiment

Investigate stronger multilingual MIT Whisper (small as a quality ceiling only), or a separately licensed Tamil ASR + English translator if available without gated terms. Use fresh colloquial Tamil, code-switch, noise and negation/number review before any phone integration. The read-speech FLEURS corpus is a useful first benchmark, but not a guarantee for conversational Tamil. Human semantic and critical-meaning tests still pending. Do not optimize failed tiny/base candidates into the app; do not claim a stable APK. Keep explicit user mode selection, preview and confirmation; only consider physical permission/testing when a host quality candidate merits it. No raw reference/output text or audio in this repo.
