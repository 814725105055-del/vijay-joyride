# Local V8 media candidate (not an APK or Android runtime result)

Based on verified V7 source only. No account, provider, copyright audio, dependency,
manifest permission, production signing or GitHub changes. Existing app identity
is intentionally unchanged; the integrator must choose the next version and
rebase the appropriate passing CI workflow before a release.

## Actual edit implementation

The trim/mute picker now offers original dimensions or 288 × 512 (9:16) centre
crop/fit, a deterministic limited-range SDR YUV moody green/warm highlight grade,
and a short optional ASCII caption (A–Z, numbers, spaces, max 12; rendered by an
original tiny bitmap alphabet, no external fonts). The enhanced path transforms
actual decoder YUV planes into the encoder's writable YUV Image respecting
row/pixel stride; it does not embed metadata effects or hide frames with an edit
list. Fit adds neutral black bars; crop removes side content. Grade is a modest
fixed preset, not AI relighting or a per-scene colourist. Native dimensions
288 × 512 are deliberately modest for HONOR memory/performance. Enhanced export
caps selected trim at 60 seconds, source dimension at 1920 each, output original
dimension at 1280 each and fps at 30. It rejects recognized HDR/full-range/rotated
sources and incompatible YUV encoder; original trim/mute option remains,
retaining the existing original input path. No join/transition/music implementation.

Only user-selected content URI is read. Input fingerprint (up to 256 MiB) is
checked before/after staging and before/after save; destination must be a
separate empty document from the system create-document picker. Alias/nonempty
destinations are refused. Hash readback proves destination equals private stage;
track probe checks one video/no audio/timing, enhanced path separately decodes
a frame and verifies vertical dimensions. Device-specific support, content
appearance and independent sample-wise Android pixel verification need runtime.
Provider refusing cleanup is reported; blocked provider reads can still stall
an I/O worker until return. Never overwrite original.

## Actual local verification

- Java 21 bundled compiler used with source/target 17 (this environment lacks
  Java 17 release symbols). 29 distinct host suite invocations; 48 executions
  including repeat B17. New MediaPixelTransformTest passes 4710 per-pixel and
  validation assertions using non-zero buffer positions, padded rows and
  interleaved pixel stride; cancellation/timeout/invalid filename/duration
  guards and existing trim/helper suites pass.
- Reproducible synthetic fixture script tests/media_pixel_fixture_verify.py:
  original 320 × 180 / 10s / one silent audio track, independently decoded I420,
  actual Java production transform, independent FFmpeg H.264 output and decode.
  Crop AND fit MP4 outputs are 288 × 512, 5.0s, 120 frames, zero audio;
  temporal markers excluded, crop side markers excluded, fit sides/black bars
  retained, centre grade each frame, warm highlight probe, 765 caption
  white pixels on first and last frames; original SHA-256 unchanged. This is
  host proof, not Android MediaCodec, DocumentsUI or physical device testing.
- Source integrity and exact old-package parser self-test pass; Java syntax parse
  only for Android code. No local Android SDK/Gradle/emulator.

## Required next gates

1. Build/lint Android with actual SDK; preserve all prior safety, install,
   upgrade/coexistence and synthetic voice tests, stable signer outside GitHub.
2. On disposable emulator use the provided synthetic input via system picker,
   pick 2–7 s crop and fit separately, grade and caption V8 TEST, then independently
   fetch/decode exported output. Require exact 288×512, ~5 s, 0 audio, 120 kept
   frames at 24 fps, temporal/side marker and grade/caption probes as in host
   script, and original SHA unchanged. Test cancel before destination and during
   copy, same URI/alias/nonempty destination refusal, and no completed output
   after cancellation. A native failed/unavailable encoder is not a successful
   edit. Never test on a real banking app or actual private video.
3. Repeat modest synthetic sample on physical HONOR while awake/unlocked,
   verify visually/readback and track actual elapsed time and memory. No claims
   of codec success, professional grading, or device speed until these pass.
