# ENGLISH Ω

## Web edition (phone-first)

A progressive web app is available in [`docs/`](docs/). It is designed for Chrome on Android and can be installed from the browser after GitHub Pages is enabled. See [Arabic setup instructions](docs/README_AR.md). The web edition includes an early Emma conversation UI, CEFR level selector, vocabulary review, local persistence, optional Ollama-compatible LLM connection, and optional Supabase sync. It is an MVP, not yet a full real-time voice AI tutor.


Native Android English-learning application built with Kotlin, Jetpack Compose and Material 3.

## Implemented in the repository

- Android application module and Gradle configuration
- Kotlin + Jetpack Compose + Material 3 dark interface
- Initial conversation screen for the Emma tutor concept
- Local demonstration replies, clearly marked as demo behaviour
- Minimum Android SDK 26; Java 17 toolchain target

## Not implemented yet

This is an early scaffold, not a finished AI tutor. The following still need implementation and verification:

- Real LLM provider (local GGUF/llama.cpp or a secure remote provider)
- Speech recognition (STT) and speech synthesis (TTS)
- Emma portrait asset, expression states and lip synchronization
- Room persistence, vocabulary notebook, spaced repetition and CEFR assessment
- Automated tests, CI build verification and a signed release APK

No API keys, passwords or private credentials belong in this repository.

## Build

Open the project in Android Studio with JDK 17 and Android SDK 36 installed, sync Gradle, then run the `:app` configuration. The project has not yet been verified by a successful Android build.

## Licensing

The project source is intended to use MIT or Apache-2.0 compatible components. Verify each dependency's license before distribution.

## Native engine integration status (0.3.1)

- A JNI boundary and Android CMake shared-library target have been added.
- The JNI functions currently return explicit unavailable/empty results. They are **not** llama.cpp or whisper.cpp inference implementations yet.
- The Android app still uses the configurable OpenAI-compatible HTTP endpoint for LLM requests.
- Speech input still uses Android SpeechRecognizer. Offline Kokoro TTS is being integrated through the Apache-2.0 sherpa-onnx Android runtime; the voice model is downloaded separately into app-private storage.
- GGUF model files and Whisper model files are not bundled. They must be selected/downloaded into app-private storage after a compatible native backend is integrated.
- Room schema v2 adds SM-2-style review metadata (repetitions, interval and ease factor), a migration from schema v1, and DAO operations for due words and review scheduling.
- The vocabulary notebook UI allows adding words and grading due reviews (Again / Good / Easy).

### Offline TTS licensing

Piper is not used. The selected alternative is sherpa-onnx (Apache-2.0) with the Kokoro-82M model weights (Apache-2.0). The integration uses a supplied pronunciation lexicon and does not add the separate piper-phonemize package. The model is not bundled in the APK; users/build automation must place the model files in app-private storage. Review upstream notices and the exact model package contents before redistribution.

### Native build

The JNI bridge is built with Android NDK/CMake for arm64-v8a and x86_64. This bridge is only scaffolding until the upstream llama.cpp and whisper.cpp source libraries and their model-loading/inference calls are linked and tested on-device.