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
