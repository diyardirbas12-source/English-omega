# ENGLISH Ω — parallel implementation status

This branch now contains implementation work across all five workstreams. The status below distinguishes committed source code from successful build evidence and physical-device validation.

## 1. Native AI engines

- CMake FetchContent pins upstream `ggml-org/llama.cpp` at `v1.1.0` and `ggml-org/whisper.cpp` at `v1.9.6`.
- JNI bridge implements GGUF loading, prompt tokenization/decoding and greedy token generation through llama.cpp.
- JNI bridge implements Whisper model loading and transcription of mono 16 kHz PCM16 audio.
- Kotlin `OfflineNativeEngines` owns native handles and runs inference on IO dispatchers.
- The UI can discover and load installed GGUF/Whisper files; Emma chat uses local llama.cpp when a model has been loaded, otherwise it uses the configured OpenAI-compatible endpoint.
- Microphone input uses a six-second AudioRecord capture and Whisper when a local model is loaded; Android SpeechRecognizer remains the fallback.
- **Not yet verified:** Android NDK compilation against both pinned upstream tags, inference on a physical device, model compatibility, memory/performance on the target phone, and audio transcription quality. A JNI implementation in source is not proof of runtime success.

## 2. Voice and model management

- In-app model manager supports HTTPS downloads for GGUF, Whisper and Kokoro ZIP archives, size caps, temporary files and optional SHA-256 verification.
- ZIP extraction rejects path traversal.
- sherpa-onnx/Kokoro adapter is connected to Emma's speak action, with Android TextToSpeech fallback.
- Models are stored in app-private storage and are not bundled in the APK.
- **Not yet verified:** the actual archive layout for a selected Kokoro release, sherpa-onnx runtime initialization with that archive, naturalness/latency, and alignment callbacks. Emma's state changes are not phoneme/viseme lip-sync.

## 3. CEFR and adaptive learning

- Six CEFR levels (A1–C2), a short 18-item diagnostic quiz with Arabic explanations, and estimated placement.
- Room schema v3 persists exercise attempts with a 2→3 migration.
- Adaptive practice records attempts and recommends a focus skill; promotion requires at least ten recent attempts and the configured accuracy thresholds.
- Existing vocabulary review and mistake logging remain in place.
- **Not yet complete:** comprehensive curriculum coverage, skill-balanced validated item bank, listening/reading/writing/speaking rubrics, calibration against a recognized CEFR assessment, and AI-generated exercise quality controls. The diagnostic is indicative, not a certificate.

## 4. Emma and UI

- Emma can use the local LLM when loaded, configured remote API otherwise, Kokoro speech when installed, and system TTS as fallback.
- UI exposes model management, CEFR placement, adaptive practice, and microphone status.
- **Not yet implemented:** reliable phoneme timing, lip-sync/visemes, expressive animation states driven by playback callbacks, and accessibility/usability testing.

## 5. Build and release validation

- GitHub Actions builds a debug APK and publishes it as an artifact.
- Superseded pull-request builds are cancelled to reduce duplicate native compilation.
- **Release is not complete until** the current branch build and unit tests pass, APK is installed on a physical Android device, both native engines and Kokoro are exercised with real model files, ABI/package contents are checked, and a signed release is configured without committing secrets.

## Model storage and security

All model weights are user-selected and downloaded on demand. The installer requires HTTPS, applies a caller-defined maximum size, writes temporary files, optionally verifies SHA-256, and safely extracts ZIP paths. No model URL or checksum should be treated as trusted merely because a user entered it; use official project releases and verify published hashes.

## Current evidence

The source changes are committed to `feature/parallel-ai-learning-release` and remain in draft PR #1. The latest CI run must be checked against the exact PR head SHA before any APK is distributed. No physical-device test has been performed by this workflow.
