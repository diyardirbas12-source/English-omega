# Offline English TTS setup

ENGLISH Ω uses sherpa-onnx (Apache-2.0) as the Android inference runtime and Kokoro-82M (Apache-2.0) as the English speech model. Piper and the separate piper-phonemize package are not used.

## Model files

Download the sherpa-onnx English Kokoro v0.19 model archive from the upstream sherpa-onnx `tts-models` release:

- `kokoro-en-v0_19.tar.bz2`
- `lexicon-en-us.txt`

Extract the archive. Copy the following files into the app's private files directory:

```
files/tts/kokoro-en-v0_19/
  model.onnx
  voices.bin
  tokens.txt
  lexicon-en-us.txt
```

The app-specific directory is `context.filesDir/tts/kokoro-en-v0_19`. The app must not request broad storage permission; a future in-app model installer should download and extract these files into this private directory with checksum verification.

## Runtime

- Android dependency: `app/libs/sherpa-onnx-2.0.3.aar`
- Upstream release: sherpa-onnx v2.0.3
- Kotlin adapter: `SherpaKokoroSpeaker`
- Inference is local after the model files have been installed. No network request is required for synthesis.
- Current adapter expects a valid English lexicon and the v0.19 English model layout.

## Voice and limitations

The current adapter defaults to speaker ID 0. Confirm the speaker-ID mapping against the selected model's upstream metadata before choosing a production voice for Emma. This adapter currently synthesizes English; it is not an Arabic TTS implementation.

## Licenses

- sherpa-onnx runtime: Apache-2.0
- Kokoro-82M model: Apache-2.0
- Do not add Piper or piper-phonemize to this application without a separate license review.
- Preserve upstream copyright and NOTICE files when redistributing the AAR or model weights.

## APK size

The model is deliberately not packaged in the APK. The app package contains the inference runtime; model weights are installed separately. The first-run model installer is still to be implemented.
