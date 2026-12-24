# Buddy Tamil voice → English text (research only)

Base: B20 privacy branch; do not merge or ship until voice/accuracy/device tests pass.

## Sources and permission checks

- [Whisper](https://github.com/openai/whisper): upstream code and original model weights MIT, including multilingual speech translation. Retain upstream copyright/license when redistributing; prefer multilingual tiny or base, not English-only .en or turbo for translation. No asset copied or downloaded in this experiment. No paid license purchase required for MIT materials under the license terms.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx): engine Apache-2.0; model assets, converted checkpoints, Android binaries and their dependencies need separate provenance/license review. No model selected or redistributed.
- [IndicTrans2 200M](https://huggingface.co/ai4bharat/indictrans2-indic-en-dist-200M): model card MIT but access requires account consent. Do not click acceptance or disclose user information without a user-approved review. Not downloaded.
- [ML Kit](https://developers.google.com/ml-kit/language/translation/android) supports Tamil translation, but proprietary SDK usage terms are distinct from open-source model rights; not adopted.
- Training script uses original synthetic text; dependencies scikit-learn and numpy, both BSD-family licensing, not bundled. No personal recordings, messages or contact names.
- Keep source/weights license notices and record exact pinned revision and SHA-256 before any redistribution. No payment, credentials, access permissions or terms acceptance performed.

## How to reproduce

Run `python research/ta_en_voice_research.py` with numpy and scikit-learn. Output: metrics and int8 coefficients; only predicts requested output mode, does not translate speech or execute actions.
Measured 376 unique synthetic training rows, 44 distinct evaluation rows, 72.7% accuracy (including int8), 7 above 0.85 confidence, 6 correct and one unsafe false suggestion. **Reject autonomous use and APK integration**. The evaluation is synthetic, not an independent real-user test.

The local Whisper evaluation program accepts only an existing multilingual MIT checkpoint and a local JSON manifest of consented audio and reference translations. It does not attempt downloads. Run `python research/whisper_ta_en_benchmark.py --help`. Then supply approved files via --model and --manifest, and --output for aggregate metrics. No recordings/checkpoint and no voice inference available in this runtime. Compare at least 30 diverse clean/noisy and code-switched Tamil samples, with human semantic review (word error rate against one reference is not enough).

Example intended outputs, not observed model results:

- நான் நாளைக்கு வருகிறேன் → English translation: I will come tomorrow.
- நான் நாளைக்கு வருகிறேன் → Tamil script: நான் நாளைக்கு வருகிறேன்.
- நான் நாளைக்கு வருகிறேன் → Tanglish: Naan naalaikku varugiren.

Next: test Whisper tiny and base on local non-personal samples; measure model disk footprint, RAM and latency on HONOR X9c before deciding Android engine. Explicit mode selection, translated text preview and user confirmation precede typing into a permitted focused field; don't automatically send or access payment, lock, password or OTP screens. No continuous mic change or third-party audio sharing. Do not request permissions until needed for phone testing. No claim of voice weights fine-tuning or APK completion.
