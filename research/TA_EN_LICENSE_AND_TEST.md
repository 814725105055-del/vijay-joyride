# Buddy Tamil voice → English text (research only)

Base: B20 privacy branch; do not merge or ship until voice/accuracy/device tests pass.

## Sources and permission checks

- [Whisper](https://github.com/openai/whisper): upstream code and original model weights MIT, including multilingual speech translation. Retain upstream copyright/license when redistributing; prefer multilingual tiny or base, not English-only .en or turbo for translation. Original checkpoints now downloaded and locally SHA-256-verified; see [WHISPER_PROVENANCE.md](WHISPER_PROVENANCE.md). No asset redistributed. No paid license purchase required for MIT materials under the license terms.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx): engine Apache-2.0; model assets, converted checkpoints, Android binaries and their dependencies need separate provenance/license review. No sherpa-onnx model selected or redistributed.
- [IndicTrans2 200M](https://huggingface.co/ai4bharat/indictrans2-indic-en-dist-200M): model card MIT but access requires account consent. Do not click acceptance or disclose user information without a user-approved review. Not downloaded.
- [ML Kit](https://developers.google.com/ml-kit/language/translation/android) supports Tamil translation, but proprietary SDK usage terms are distinct from open-source model rights; not adopted.
- Training script uses original synthetic text; dependencies scikit-learn and numpy, both BSD-family licensing, not bundled. No personal recordings, messages or contact names.
- Keep source/weights license notices and record exact pinned revision and SHA-256 before any redistribution. No payment, credentials, access permissions or terms acceptance performed.

## How to reproduce

Run `python research/ta_en_voice_research.py` with numpy and scikit-learn. Output: metrics and int8 coefficients; only predicts requested output mode, does not translate speech or execute actions.
The original research accidentally used a double-escaped word token regex and literal backslash-n at the end of both JSON outputs. Corrected tokenizer and JSON serialization, reran the same 376 training / 44 held-out rows: 68.18% accuracy (including int8), 8 above 0.85 confidence, 6 correct and 2 high-confidence other-as-mode false suggestions. The previous 72.7% result was not a valid word+character tokenizer comparison. **Reject autonomous use and APK integration**. This is the same synthetic evaluation, not new independent real-user evidence.

The local evaluation now verifies exact official .pt or locally converted GGML weights before loading, and requires a checksum-verified WAV-only manifest. See [WHISPER_PROVENANCE.md](WHISPER_PROVENANCE.md) for pinned model, runtime and dataset information. Run `python research/whisper_host_benchmark.py --help`; the older benchmark entry point delegates to it. Host inference is tested separately from device and human-review gates. A published FLEURS read-speech subset is not representative of noisy or code-switched real usage.

Example intended outputs, not observed model results:

- நான் நாளைக்கு வருகிறேன் → English translation: I will come tomorrow.
- நான் நாளைக்கு வருகிறேன் → Tamil script: நான் நாளைக்கு வருகிறேன்.
- நான் நாளைக்கு வருகிறேன் → Tanglish: Naan naalaikku varugiren.

Next: evaluate quality and latency on independent representative non-personal samples; only consider Android integration if quality and resource targets are met. Physical HONOR X9c memory and latency remain unmeasured. Explicit mode selection, translated text preview and user confirmation precede typing into a permitted focused field; don't automatically send or access payment, lock, password or OTP screens. No continuous mic change or third-party audio sharing. Do not request permissions until needed for phone testing. No claim of voice weights fine-tuning or APK completion.
