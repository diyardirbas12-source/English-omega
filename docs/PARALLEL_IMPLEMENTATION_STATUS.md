# ENGLISH Ω — parallel implementation status

This branch advances all five workstreams together. A source file or a successful APK build is not evidence that native inference, speech quality, or device behaviour has been validated.

## Workstreams

1. **Native AI:** pin and compile upstream llama.cpp and whisper.cpp for Android ABIs; implement JNI lifecycle and streaming inference/transcription; validate a small GGUF and Whisper model on a physical device. Until the JNI methods are backed by upstream APIs, local inference is not complete.
2. **Voice:** download Kokoro model assets into private storage, verify their layout and checksums, initialize sherpa-onnx, connect its suspend speech API to Emma, and provide Android TTS fallback.
3. **Learning:** retain all six CEFR levels; build placement, skill-specific exercises, deterministic grading, mistake persistence, spaced repetition, and adaptive recommendations based on sufficient attempts.
4. **Emma/UI:** expose idle/listening/thinking/speaking states, report model installation/readiness, prevent blocking the UI, and add waveform/viseme timing only after reliable audio callbacks exist.
5. **Release:** run CI for debug/release variants, unit tests, ABI checks, model-free install tests, then install and exercise the APK on a physical Android device. A signed release requires a user-provided signing configuration and must never commit credentials.

## Offline model storage

All model files are downloaded on demand into app-private storage. The app does not bundle multi-gigabyte weights. Downloads require HTTPS, have a caller-defined size cap, are written to temporary files, and optionally verify SHA-256. ZIP extraction rejects path traversal.

## Current limitations

- The JNI bridge currently reports unavailable and must be replaced with actual llama.cpp/whisper.cpp calls.
- GGUF and Whisper model files are not included in the repository.
- Kokoro's Android AAR and adapter exist, but the upstream API signature and a real Kokoro archive still need build/runtime verification.
- CEFR level labels exist; this branch adds adaptive domain logic but does not yet constitute a complete curriculum or validated placement test.
- No physical-device test can be claimed from GitHub Actions alone.
