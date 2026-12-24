# Buddy next candidate — two separate speech paths

2026-12-24. Research branch only; B20 APK unchanged.

## Path 1: Whisper Small multilingual

Original OpenAI Whisper v20250625, [commit 31243bad](https://github.com/openai/whisper/tree/31243bad24cc746f07d4c8bfdd2d974872cb1803), MIT. Downloaded original `small.pt` from official URL in upstream registry, actual 483,617,219 bytes, SHA-256 matched expected `9ecf779972d90ba49c06d968637d720dd632c55bbf19d441fb42bf17a411e794`. No fine-tuning or APK inclusion. Host benchmark now accepts exact hash.

Same first three FLEURS samples (27.06 s) as earlier raw tiny/base smoke. Small: 123.94% English single-reference edits (88/71), 0/3 exact, 27.130 s median, 28.519 s P95, peak RSS 1,650.8 MiB. Warm CPU reference only; other setup activity overlapped, timing indicative. No improvement sufficient to pass low-RAM/quality gates. Word edit rate can exceed 100% and is not semantic accuracy. No 30-sample Small benchmark justified at this stage given smoke failure.

## Path 2: Tamil ASR + Tamil-to-English machine translation

- Tamil ASR: [ippocode/indic-asr-onnx](https://huggingface.co/ippocode/indic-asr-onnx/tree/1f6243ec6dffc4de2db84fe1446576d1ff52c252), pinned revision `1f6243ec6dffc4de2db84fe1446576d1ff52c252`, Apache-2.0 card, non-gated. Pack `whisper-small-ta`, source listed as [vasista22/whisper-tamil-small](https://huggingface.co/vasista22/whisper-tamil-small) Apache-2.0 fine-tune of MIT Whisper. Exact source model revision/quantization equivalence not independently demonstrated, therefore not approved for distribution. 
- Tamil→English MT: [HPLT/translate-ta-en-v2.0-hplt_opus](https://huggingface.co/HPLT/translate-ta-en-v2.0-hplt_opus/tree/7d11e392dc3fb8417cf438a19c939bd3caa06e41), pinned revision `7d11e392dc3fb8417cf438a19c939bd3caa06e41`, CC BY 4.0, non-gated Marian transformer. License attribution required. No account or gated terms accepted.
- Downloaded model assets from pinned revisions. Publisher LFS SHA-256 matched for ASR encoder (112,413,411 B), decoder (262,200,764 B), MT checkpoint (307,935,566 B) and SP model (1,999,926 B); hashes in `two_stage_ta_en_benchmark.py`. ASR tokens 816,730 B, pinned Git blob SHA1 `a4edf0b719c10d28cd83f8c294449f99ff5d5dc0`, local SHA-256 `b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126`. Combined selected files approximately 685 MB before runtime and temporary memory. Not suitable as a default installation without resource testing.
- Runtime host setup: sherpa-onnx 1.12.26 (Apache-2.0) and PyMarian 1.12.42. Attempted sherpa version 1.12.20 unavailable for selected Python; corrected installed version. Installed in scratch virtual environment, not Android or production.
- Benchmark distinguishes Tamil script ASR codepoint edits, end-to-end English translation word edits, and oracle English translation starting from clean Tamil text. This can help isolate failure stage. Same local public FLEURS first three clips. No transcripts saved to GitHub, no uploads.
- Do not use romanized Tamil as English meaning. Maintain separate explicit modes. User-confirmed output preview is required before future app typing. No model output can authorize any command or send.
- Current evidence is exploratory only, and does not certify deployment. No model files, audio or private data pushed; no APK or permission changes. Human review, fresh conversational/negation/noise holdouts and physical HONOR X9C tests remain necessary. 

### Actual two-stage smoke result

3 matching FLEURS clips, 27.06s, CPU 4 threads. ASR normalized Tamil codepoint edit rate 60.62% (234/386), English cascade word edit rate 85.92% (61/71), clean Tamil reference MT word edit rate 63.38% (45/71); all 0/3 exact. No empty outputs. Cascade warm median 11.265s, max 14.303s; peak combined process RSS 2,802.6 MiB. This is better English word edit rate than the same Small smoke (123.94%) but insufficient evidence for production, and memory is too high for a lightweight default. Absolute quality and resource gates FAIL; no app integration. [Aggregate result](two-stage-smoke3.json). No independent human semantic review, no physical phone test.

Next candidate iteration: evaluate shorter representative dictation and critical negation/number utterances on a fresh permitted audio set; use human semantic review, not single-reference word edits alone. Investigate smaller licensed ASR and translation components / runtime memory, without bundling or activating any unvalidated model. Only add language package selection and install/download flow once verified, with size shown, opt-in, checksum verification, cancellation and storage cleanup. Never silently use network speech or auto-submit translated text.
