# ENGLISH Omega Online for Android

- Package ID: `com.englishomega.online`
- A lightweight WebView shell that loads the live PWA from GitHub Pages.
- No local LLM, Whisper, Kokoro, Room database, NDK/CMake or model weights.
- Lessons and interface updates are served online without reinstalling the APK.
- Microphone permission is requested only when the website asks for audio capture.
- Internet access is required. Generative AI chat requires a compatible online endpoint configured in PWA settings; without it, only limited local corrections are available.

Build: `gradle --no-daemon :app-online:assembleDebug`

GitHub Actions publishes the `english-omega-online-apk` artifact.
