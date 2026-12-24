# Tamil → English speech dictation: verified research assets

2026-12-24, B20-derived research branch only. No Android app code changed.

## Exact upstream origins

OpenAI Whisper release `v20250625`, commit [31243bad24cc746f07d4c8bfdd2d974872cb1803](https://github.com/openai/whisper/tree/31243bad24cc746f07d4c8bfdd2d974872cb1803). [LICENSE](https://github.com/openai/whisper/blob/31243bad24cc746f07d4c8bfdd2d974872cb1803/LICENSE) (MIT, OpenAI 2022); pinned README explicitly includes weights in MIT release. The [_MODELS registry](https://github.com/openai/whisper/blob/31243bad24cc746f07d4c8bfdd2d974872cb1803/whisper/__init__.py) encodes expected SHA-256 in source download URL. Both original multilingual weights downloaded locally from official HTTPS host and compared byte-for-byte by SHA-256.

| Model | Bytes locally verified | Expected and measured SHA-256 |
|---|---:|---|
| tiny.pt | 75,572,083 | 65147644a518d12f04e32d6f3b26facc3f8dd46e5390956a9424a650c0ce22b9 |
| base.pt | 145,262,807 | ed3a0b6b1c0edf879ad9b11b1af5a0e6ab5db9205f891f668f8b0e6c6326e34e |

Official URL form: `https://openaipublic.azureedge.net/main/whisper/models/<SHA-256>/<filename>`.
Neither English-only .en checkpoints nor turbo are selected.

Runtime candidate: [ggml-org/whisper.cpp v1.8.2](https://github.com/ggml-org/whisper.cpp/tree/4979e04f5dcaccb36057e059bbaed8a2f5288315), commit `4979e04f5dcaccb36057e059bbaed8a2f5288315`; [MIT license](https://github.com/ggml-org/whisper.cpp/blob/4979e04f5dcaccb36057e059bbaed8a2f5288315/LICENSE), ggml authors 2023–24. [Android Java example](https://github.com/ggml-org/whisper.cpp/tree/4979e04f5dcaccb36057e059bbaed8a2f5288315/examples/whisper.android.java) declares arm64-v8a/armeabi-v7a/x86/x86_64, NDK 25.2.9519653, minSdk 21/target 31. Buddy B20 uses compile/target 35, minSdk 30. This establishes a native Android reference, not tested Buddy compatibility.

Source archive hashes observed locally (archives retrieved by pinned commit; GitHub-generated tarballs need not remain byte-identical over time):
- OpenAI Whisper: `7d02b5dfe1d70d41cef35e6934af14118d6fef44674d01775362902ead7ff966`.
- whisper.cpp: `ec8e33f4c838ed459ad0a23da255c0262f150a6f54839a17e504ddf1495305d5`.

Converted verified PyTorch weights locally with pinned whisper.cpp `models/convert-pt-to-ggml.py`, using pinned OpenAI source's tokenizer/mel assets; PyTorch 2.8.0+cpu. Conversion is not training. Measured outputs:

| Local GGML F16 file | Bytes | SHA-256 |
|---|---:|---|
| tiny/ggml-model.bin | 77,691,713 | a38bcb31dcd68cf7d9a630e2148ccf0656f95ac87c5bcbc4064a689f383b2059 |
| base/ggml-model.bin | 147,951,465 | 46efeef38ca82aca008ed8edf3cc8e0865b4c793b38ae69d69d11b3aaf00f1b8 |

No weights, source archives, dataset, recordings, transcripts, or compiled binaries committed or redistributed. Before distribution retain both licenses and audit bundled dependencies/notices. No account, payment or gated terms accepted.

## Benchmark dataset and reproducibility

FLEURS (Conneau et al., [paper](https://arxiv.org/abs/2205.12446)), [Google FLEURS data card pinned revision](https://huggingface.co/datasets/google/fleurs/tree/70bb2e84b976b7e960aa89f1c648e09c59f894dd), CC BY 4.0, [license](https://creativecommons.org/licenses/by/4.0/). The released benchmark consists of native-speaker read-aloud recordings explicitly collected for speech corpus research, paired to the FLoRes multilingual benchmark. No new recordings, personal contacts, phone access or user data: audio is locally downloaded from publicly available research artifacts only. No claim to have inspected individual participant consent forms; use limited to published benchmark evaluation and aggregate results. No speech identity analysis or voice cloning.

Fetched from the above pinned dataset revision: `data/ta_in/test.tsv`, `data/en_us/test.tsv`, `data/ta_in/audio/test.tar.gz`; exact SHA-256 in `prepare_fleurs_eval.py`. SHA-256 verified prior to extraction. The script selects 30 distinct parallel prompt IDs with duration 2–12s and seed 20261224, takes the first released Tamil recording per prompt, matches English reference by prompt ID, converts source WAVs to mono PCM16 at 16kHz via ffmpeg, verifies durations/hashes, never extracts arbitrary tar paths. Actual selected 30 samples, 279.9s, manifest SHA-256 `bb80fb769c178fa37096778a7b67c6155e9ee7308bab6e6e97808c8d92167552`. Dataset and manifest remain local, not in repo. Not representative of spontaneous Tamil, Tanglish/code-switching, headset or noise. Translation word edit rate is a strict single-reference metric, not semantic accuracy.

## Host setup

Linux x86_64, Python 3.12, CPU only, GCC 14.2.0, CMake 3.31.6, PyTorch 2.8.0+cpu, tiktoken 0.11.0, numba 0.61.2, NumPy 2.2.6. Native build command:

```sh
cmake -S <pinned-cpp-source> -B cppbuild -DCMAKE_BUILD_TYPE=Release \
  -DGGML_NATIVE=ON -DWHISPER_BUILD_TESTS=OFF -DWHISPER_BUILD_EXAMPLES=ON \
  -DWHISPER_BUILD_SERVER=OFF
cmake --build cppbuild --target whisper-cli -j 6
# quantization target name in this revision: quantize (not whisper-quantize)
python <pinned-cpp-source>/models/convert-pt-to-ggml.py tiny.pt <pinned-whisper-source> <tiny-output-directory>
python research/prepare_fleurs_eval.py --source <local-fleurs-files> --out <new-eval-dir>
python research/whisper_host_benchmark.py --model <verified-ggml-file> \
  --model-id tiny.ggml.f16 --cpp-cli <cppbuild/bin/whisper-cli> \
  --manifest <new-eval-dir/manifest.json> --output <aggregate-results.json> --threads 4
python research/test_whisper_host_benchmark.py
```

For original PyTorch model use `--model-id tiny.pt` or `base.pt` (without `--cpp-cli`); set PYTHONPATH to the verified source checkout. Both models must match the locally verified official hash before load. `--mode translate` (default) produces English meaning; `--mode transcribe` measures Tamil script, a separate task. Existing Tanglish Java class is an approximate romanizer with some colloquial mappings, not semantic translation; do not route translated text through it. Model and sample checks reject incorrect hashes and path traversal.

## Provisional gates (not passed, not user requirements)

Before any Android integration: independently validate clean/noisy/code-switched speech and human semantic preservation, explicitly check negation/numbers/names, reject ambiguous results, and avoid interpreting dictated text as a device command. Provisional engineering target: at least 90% reviewed meaning-preservation on representative held-out utterances; zero critical negation/number errors in that limited set; post-speech P95 under 2s for short utterances on HONOR X9C and additional memory PSS under 250 MiB; no sustained microphone or battery regression. These are proposed targets, not measured facts. Test ABI, minSdk/API35/Android 16 compatibility, 16KB page-size alignment, release native dependencies and local lifecycle before considering integration.

Explicit mode chosen by user; show exact final editable text; Cancel/Confirm only, confirmation tied to same destination app **and specific focused field**, single-use and expiring; on lock, changed focus, protected window, revoked permission, or expired preview, cancel. Never submit/send automatically, never access banking/payment/password/OTP windows or invoke commands from model output. Research-only classifier is not used for mode authorization; previous synthetic experiment had false positive modes even at high confidence. Android app untouched until gate passes. No new permissions or APK delivery.
