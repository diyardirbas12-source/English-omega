# ENGLISH Ω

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

## Native engine integration status (0.3.0)

- A JNI boundary and Android CMake shared-library target have been added.
- The JNI functions currently return explicit unavailable/empty results. They are **not** llama.cpp or whisper.cpp inference implementations yet.
- The Android app still uses the configurable OpenAI-compatible HTTP endpoint for LLM requests.
- Speech input/output still use Android SpeechRecognizer and Android TextToSpeech.
- GGUF model files and Whisper model files are not bundled. They must be selected/downloaded into app-private storage after a compatible native backend is integrated.
- Room schema v2 adds SM-2-style review metadata (repetitions, interval and ease factor), a migration from schema v1, and DAO operations for due words and review scheduling.
- The vocabulary notebook UI allows adding words and grading due reviews (Again / Good / Easy).

### Licensing decision required for Piper

The maintained Piper Android application currently declares GPL-3.0. This repository's stated MIT/Apache-2.0-only compatibility goal conflicts with incorporating GPL-3.0 code into the same distributed application. Piper is therefore not copied or linked in this change. A deliberate project license change or a different TTS engine is required before shipping Piper.

### Native build

The JNI bridge is built with Android NDK/CMake for arm64-v8a and x86_64. This bridge is only scaffolding until the upstream llama.cpp and whisper.cpp source libraries and their model-loading/inference calls are linked and tested on-device.