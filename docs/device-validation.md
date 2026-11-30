# ENGLISH Ω — Physical-device validation

Run this checklist on the target Android phone after installing the APK produced from the latest `main` commit. A successful CI build is not a substitute for these checks.

## Emma 3D / WebGL
- [ ] Emma renders as a 3D head with visible nose, eyes, brows, eyelids, lips and chin; no portrait plane covers the face.
- [ ] Eyes blink without flicker; brow movement is visible in listening/thinking states.
- [ ] Head motion remains subtle and does not clip the avatar container.
- [ ] Speaking opens/closes the mouth; `rest` returns the mouth to a closed neutral pose.
- [ ] Hide the app and return; WebGL resumes without a black canvas or duplicate render loop.
- [ ] Rotate the device / resize the WebView; the face remains centered and proportionate.
- [ ] Check GPU load, heat and battery drain over a 10-minute conversation.

## In-app model manager
- [ ] Install the lightweight APK and confirm that Qwen, Whisper and Kokoro weights are not embedded in it.
- [ ] Open Settings → Local models and verify that each engine reports its installed/ready state accurately.
- [ ] Download Qwen and confirm SHA-256 verification succeeds; start a chat and confirm Qwen loads on first use.
- [ ] Download Whisper and confirm SHA-256 verification succeeds; start transcription and confirm Whisper loads on first use.
- [ ] Download Kokoro and confirm the archive extracts the model, tokens, voices, lexicon and eSpeak data into the runtime directory.
- [ ] Interrupt a download and confirm the partial file is discarded without damaging a previously installed model.
- [ ] Re-download an installed model and confirm a failed replacement restores the previous working model.
- [ ] After installing the required models, enable airplane mode and verify that all installed engines still work.

## Offline conversation (Qwen)
- [ ] Send the first chat message and confirm Qwen loads on demand without loading Whisper or Kokoro at app startup.
- [ ] Enable airplane mode; send an A2-level English question and receive a coherent answer.
- [ ] Send a follow-up that depends on the previous answer; confirm context is retained.
- [ ] Close/reopen the app; confirm conversation history persists.
- [ ] Check that an English correction is stored in the mistakes list when appropriate.

## Microphone / Whisper
- [ ] Grant microphone permission; deny once and confirm the app shows a recoverable error.
- [ ] Record a clear English sentence in a quiet room and verify transcription.
- [ ] Repeat in a moderately noisy room; record transcription quality and latency.
- [ ] Confirm recording ends and the microphone indicator clears after each attempt.
- [ ] Repeat at least five times to detect recorder initialization or resource-release failures.

## Kokoro speech / lip movement
- [ ] Play a short answer and a longer paragraph; verify clean audio start/end.
- [ ] Press stop during playback; confirm audio and mouth animation stop promptly.
- [ ] Compare mouth opening with plosive/rounded/wide sounds; record visible drift.
- [ ] Confirm playback and chat remain responsive during TTS.
- [ ] Repeat with Bluetooth headphones and the phone speaker.

## Camera scope
The current app has no camera feature, no `CAMERA` permission, and no camera stream integration. Camera validation is therefore **not applicable** to this build. Do not request camera permission until a camera-dependent feature is actually added.

## Record results
Record device model, Android version, APK commit, pass/fail, crash details, approximate response latency, and whether the phone becomes hot. A screen recording of Emma speaking is useful for tuning facial proportions and lip timing.
