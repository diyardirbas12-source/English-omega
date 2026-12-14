# ENGLISH Ω

ENGLISH Ω has two separate clients:

1. **Native Android app** in the repository root — Kotlin, Jetpack Compose and local AI engines.
2. **Phone-first PWA** in the docs/ folder — installable from Chrome on Android and deployable through GitHub Pages.

## Native Android implementation

- Kotlin + Jetpack Compose + Material 3 dark interface.
- Emma portrait asset with animated idle/listening/thinking/speaking states.
- **llama.cpp** linked through Android NDK/CMake/JNI for local GGUF inference.
- **whisper.cpp** linked through Android NDK/CMake/JNI for local English speech transcription.
- sherpa-onnx + Kokoro offline English TTS, with local English MFA forced alignment feeding phone intervals into Emma's viseme scheduler on Android.
- Room persistence for conversation history, vocabulary, mistakes, exercise attempts and learning progress.
- Vocabulary review scheduling with Again / Good / Easy grades.
- CEFR A1–C2 level selection and placement assessment, plus adaptive practice planning.
- Optional OpenAI-compatible chat-completions endpoint; no paid API is required when local models are used.

### Android build pipeline

The GitHub Actions workflow at .github/workflows/android-build.yml fetches the sherpa-onnx Android AAR, builds a debug APK, runs unit tests, verifies the JNI entry points for both ABIs, and uploads the APK as an Actions artifact.

Large AI model weights are **not embedded in the base APK**. Open **Settings → Local models** inside the Android app to download and install Qwen2.5 0.5B Instruct GGUF, Whisper tiny.en, and Kokoro English individually. Qwen and Whisper downloads are SHA-256 verified; the Kokoro archive is checked for its required runtime files and safe extraction. Models are stored in app-private storage and remain available offline after installation. To reduce startup time and memory pressure, each engine is loaded only when the learner first uses chat, transcription, or speech.

**Build verification status:** check the latest [Android debug build](https://github.com/diyardirbas12-source/English-omega/actions/workflows/android-build.yml). A successful CI build verifies packaging and compilation, but does not replace installation and runtime testing on a physical Android device. The debug APK is not a signed production release.

### Native limitations

- The local Qwen model is deliberately small; response speed and quality depend on the phone's RAM, CPU and thermal limits.
- Whisper model included by CI is English-only (tiny.en).
- Android Kokoro attempts local English MFA phone alignment against the generated waveform and schedules visemes against the AudioTrack playback head. If alignment installation or computation fails, it reports a fallback and uses estimated grapheme timing. This path still requires physical-device timing validation; the procedural Emma face is not a photorealistic GLB model.
- Model weights are downloaded on demand from the in-app model manager and stored in app-private storage; they are not bundled in the base APK or committed to Git history.
- Verify upstream model and runtime licenses and notices before redistribution.

## PWA implementation

The browser edition in docs/ includes:
- Arabic RTL responsive interface and Emma coach screen.
- CEFR level and topic selection.
- Context-aware conversation requests through an optional OpenAI-compatible endpoint.
- Limited local fallback corrections when no LLM is configured.
- Browser speech recognition and speech synthesis where supported.
- Vocabulary notebook with SM-2-style scheduling.
- Local persistence, JSON export, optional Supabase sync, PWA manifest and service worker.
- Automated smoke tests for the manifest, required UI elements and JavaScript syntax.

The PWA is not equivalent to the native offline AI client: browser speech support varies by device, and a generative LLM endpoint must be provided separately. The in-app local model manager is available only in the Android app.

### Publish the PWA

1. Open repository **Settings → Pages**.
2. Set **Build and deployment → Source** to **GitHub Actions**.
3. Wait for the Deploy ENGLISH Omega PWA workflow to complete.
4. Open the Pages URL shown in Settings → Pages.

The deployment workflow runs the smoke tests before attempting deployment. The GitHub Actions integration cannot enable Pages for this repository on the user's behalf; the Pages setting must be enabled once in repository settings.

## Build native Android locally

Use Android Studio with JDK 17, Android SDK 36, NDK 27.0.12077973 and CMake 3.22.1, then run:

```bash
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

The CI workflow fetches the sherpa-onnx AAR and the model assets before building. If building locally, provide those dependencies and model files in the same paths used by the workflow.

## Privacy and licensing

- No API keys or passwords are committed to the repository.
- Local model inference can run without a paid API or cloud account.
- If an external endpoint or Supabase project is configured, the relevant conversation or progress data is sent to that service.
- Source code is MIT-licensed. Model weights and third-party runtime assets have their own licenses; check the exact upstream terms before commercial distribution.


## Lightweight online edition
The PWA is online-first. Its Three.js r160 dependency is fetched from a pinned CDN only when the learner opens the speaking screen; the large local copy is removed from the web and Android asset bundles. The service worker keeps only the small application shell and refreshes navigation from the network. The browser edition does not bundle LLM or speech model weights. Generative tutoring requires a user-configured compatible endpoint; without one, only limited local correction rules are available.
