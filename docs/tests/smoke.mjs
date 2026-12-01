import { readFileSync, existsSync, statSync, openSync, readSync, closeSync, createReadStream } from 'node:fs';
import { createHash } from 'node:crypto';
import { Script } from 'node:vm';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

const root = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const docsDir = resolve(root, 'docs');
const androidPwaDir = resolve(root, 'app/src/main/assets/english_omega_pwa');
const read = (path) => readFileSync(path, 'utf8');
const html = read(resolve(docsDir, 'index.html'));
const manifestText = read(resolve(docsDir, 'manifest.webmanifest'));
const manifest = JSON.parse(manifestText);
const sw = read(resolve(docsDir, 'sw.js'));
const emma3d = read(resolve(docsDir, 'emma-3d.js'));
const threeRuntime = read(resolve(docsDir, 'vendor/three.min.js'));
const gltfLoader = read(resolve(docsDir, 'vendor/gltf-loader.js'));
const emmaGlbDocsPath = resolve(docsDir, 'emma-assets/emma-base-rigged.glb');
const emmaGlbAndroidPath = resolve(androidPwaDir, 'emma-assets/emma-base-rigged.glb');
const emmaDetailGlbDocsPath = resolve(docsDir, 'emma-assets/emma-head-detail-candidate.glb');
const emmaDetailGlbAndroidPath = resolve(androidPwaDir, 'emma-assets/emma-head-detail-candidate.glb');

// Compare large GLB assets incrementally. Loading several full character meshes into
// Node buffers at once caused unnecessary peak memory use in CI.
async function sha256File(path) {
  const hash = createHash('sha256');
  for await (const chunk of createReadStream(path)) hash.update(chunk);
  return hash.digest('hex');
}
async function assertSameFile(left, right, message) {
  assert.equal(statSync(left).size, statSync(right).size, message + ' (size)');
  assert.equal(await sha256File(left), await sha256File(right), message + ' (SHA-256)');
}
function readGlbJson(path, label) {
  const fd = openSync(path, 'r');
  try {
    const header = Buffer.alloc(20);
    assert.equal(readSync(fd, header, 0, 20, 0), 20, label + ' has a complete GLB header');
    assert.equal(header.toString('ascii', 0, 4), 'glTF', label + ' has a GLB container header');
    assert.equal(header.readUInt32LE(4), 2, label + ' uses glTF 2.0');
    const declaredLength = header.readUInt32LE(8);
    assert.equal(declaredLength, statSync(path).size, label + ' declared byte length matches its actual size');
    const jsonLength = header.readUInt32LE(12);
    assert.ok(jsonLength > 0 && jsonLength <= declaredLength - 20, label + ' JSON chunk length is valid');
    const jsonBytes = Buffer.alloc(jsonLength);
    assert.equal(readSync(fd, jsonBytes, 0, jsonLength, 20), jsonLength, label + ' JSON chunk is complete');
    return JSON.parse(jsonBytes.toString('utf8').replace(/[\\u0000\\s]+$/g, ''));
  } finally {
    closeSync(fd);
  }
}
await assertSameFile(emmaGlbAndroidPath, emmaGlbDocsPath, 'Android embedded PWA and GitHub Pages must ship the same original Emma fallback GLB');
await assertSameFile(emmaDetailGlbAndroidPath, emmaDetailGlbDocsPath, 'Android embedded PWA and GitHub Pages must ship the same Emma head-detail candidate GLB');
const emmaDetailHeader = Buffer.alloc(12);
const emmaDetailFd = openSync(emmaDetailGlbDocsPath, 'r');
try { assert.equal(readSync(emmaDetailFd, emmaDetailHeader, 0, 12, 0), 12); }
finally { closeSync(emmaDetailFd); }
assert.equal(emmaDetailHeader.toString('ascii', 0, 4), 'glTF', 'Emma head-detail candidate has a GLB container header');
assert.equal(emmaDetailHeader.readUInt32LE(4), 2, 'Emma head-detail candidate uses glTF 2.0');
assert.equal(emmaDetailHeader.readUInt32LE(8), statSync(emmaDetailGlbDocsPath).size, 'Emma head-detail candidate declared byte length matches its actual size');
const emmaJson = readGlbJson(emmaGlbDocsPath, 'Emma base asset');
assert.ok(emmaJson.skins?.length, 'Emma base GLB includes a skin');
assert.deepEqual((emmaJson.animations || []).map(a => a.name).sort(), ['run', 'walk'], 'Emma base GLB includes run and walk animation clips');

const modelInstaller = read(resolve(root, 'app/src/main/java/com/englishomega/app/models/OfflineModelInstaller.kt'));
const kokoroSpeaker = read(resolve(root, 'app/src/main/java/com/englishomega/app/audio/SherpaKokoroSpeaker.kt'));
const forcedAligner = read(resolve(root, 'app/src/main/java/com/englishomega/app/audio/OfflineForcedAligner.kt'));
const nativeBridge = read(resolve(root, 'app/src/main/java/com/englishomega/app/PwaExperienceDialog.kt'));
const androidWorkflow = read(resolve(root, '.github/workflows/android-build.yml'));
const androidMain = read(resolve(root, 'app/src/main/java/com/englishomega/app/MainActivity.kt'));
const androidManifest = read(resolve(root, 'app/src/main/AndroidManifest.xml'));
const nativeCpp = read(resolve(root, 'app/src/main/cpp/native_bridge.cpp'));
const nativeCmake = read(resolve(root, 'app/src/main/cpp/CMakeLists.txt'));
assert.ok(threeRuntime.length > 500000 && threeRuntime.includes('REVISION'), 'Local Three.js runtime is present');
assert.ok(gltfLoader.includes('THREE.GLTFLoader = GLTFLoader') && gltfLoader.includes('material.map.colorSpace = THREE.SRGBColorSpace'), 'Offline GLTFLoader is present and patched for the local Three.js color-space API');
assert.ok(html.indexOf('./vendor/gltf-loader.js') < html.indexOf('./emma-3d.js'), 'GLTFLoader is loaded before Emma avatar initialization');
assert.ok(sw.includes('./vendor/gltf-loader.js'), 'Service worker caches the local GLTFLoader');
assert.ok(emma3d.includes('loader.load("./emma-assets/emma-head-detail-candidate.glb"') && emma3d.includes('modelRoot.visible=true') && emma3d.includes('root.visible=false'), 'Emma displays the integrated head-detail GLB candidate even when imported viseme morphs are unavailable');
assert.ok(emma3d.includes('headBone') && emma3d.includes('const scale=4.4/size.y'), 'Emma GLB is framed around the head and upper body rather than the full-body A-pose');
assert.ok(emma3d.includes('applyModelViseme') && emma3d.includes('morphTargetDictionary'), 'Emma sends viseme weights to matching GLB morph targets when present');
assert.ok(emma3d.includes('loaded-static-no-visemes') && emma3d.includes('phoneme-driven lip sync is not active'), 'Emma reports static head-detail mode honestly when facial viseme morphs are unavailable');
assert.ok(emma3d.includes('morphTargetCount') && emma3d.includes('animationClips') && emma3d.includes('modelStatus'), 'Emma exposes model, morph-target and animation diagnostics');
assert.ok(emma3d.includes('load-failed') && emma3d.includes('keeping procedural fallback'), 'Emma retains the procedural fallback if GLB loading fails');
assert.ok(sw.includes('./vendor/three.min.js') && sw.includes('./emma-3d.js'), 'Offline cache includes Emma 3D runtime');
new Script(emma3d, { filename: 'docs/emma-3d.js' });
new Script(gltfLoader, { filename: 'docs/vendor/gltf-loader.js' });
assert.ok(html.includes('./vendor/three.min.js'), 'Pinned Three.js runtime is declared');
assert.ok(html.includes('./emma-3d.js'), 'Emma 3D rig is loaded');
assert.ok(html.includes('id="nativeModels"') && html.includes('installRecommendedModel') && html.includes('onModelProgress') && html.includes('onModelResult'), 'Android PWA exposes model download, progress and result handling');
assert.ok(nativeBridge.includes('fun getModelStatus()') && nativeBridge.includes('forcedAlignerInstalled') && nativeBridge.includes('fun installRecommendedModel') && !nativeBridge.includes('BundledModelInstaller'), 'Android bridge reports on-device forced-aligner model readiness');
assert.ok(nativeBridge.includes('ensureLlamaReady()') && nativeBridge.includes('ensureWhisperReady()') && nativeBridge.includes('ensureKokoroReady()') && nativeBridge.includes('loaded lazily'), 'Large native models load only when their feature is first used');
assert.ok(androidMain.includes('PwaExperienceScreen()') && !androidMain.includes('EnglishOmegaApp()'), 'Android has one active PWA-based entry point without the obsolete duplicate tutor screen');
assert.ok(androidManifest.includes('android:hardwareAccelerated="true"') && androidManifest.includes('android:usesCleartextTraffic="false"'), 'Android enables WebGL acceleration and rejects cleartext network traffic');
assert.ok(nativeCpp.includes('llama sampler returned an invalid token') && nativeCpp.includes('llama decode failed while generating'), 'JNI reports native token and generation failures instead of silently returning partial output');
assert.ok(nativeCmake.includes('set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)'), 'llama, whisper and GGML are statically linked into the single Android JNI library');
assert.ok(modelInstaller.includes('OfflineModelKind.KOKORO_ZIP -> File(appFilesDir, "tts")'), 'Kokoro installs into the directory used by its runtime');
assert.ok(kokoroSpeaker.includes('it.isFile && it.length() > 0L') && kokoroSpeaker.includes('File(modelDir, "espeak-ng-data").isDirectory'), 'Kokoro readiness requires non-empty model assets and eSpeak data');
assert.ok(kokoroSpeaker.includes('data class AlignedPhone') && kokoroSpeaker.includes('object EnglishPhoneVisemeMapper'), 'Kokoro playback accepts explicit aligned phone intervals and maps MFA phone labels to visemes');
assert.ok(kokoroSpeaker.includes('"aa", "ae", "ah", "aw"') && kokoroSpeaker.includes('"th", "dh"'), 'English MFA ARPABET vowels and dental phones map to explicit viseme groups');
assert.ok(forcedAligner.includes('archiveSha256 = "cf6757c34ed027490399d0a08959143afcd6b58041fd38b48907493c344ea1d0"') && forcedAligner.includes('digest.update(buffer, 0, count)'), 'English MFA model archive is pinned and verified with SHA-256');
assert.ok(forcedAligner.includes('ForcedAlignerConfig') && forcedAligner.includes('aligner.compute(stream, transcript)'), 'Sherpa-ONNX ForcedAligner computes phone timings from the actual Kokoro waveform and transcript');
assert.ok(forcedAligner.includes('result.tiers.firstOrNull { it.name == "phones" }') && forcedAligner.includes('interval.start, interval.end'), 'ForcedAligner phone tier is converted to audio-relative AlignedPhone intervals');
assert.ok(forcedAligner.includes('stream.acceptWaveform(samples, sampleRate)') && !forcedAligner.includes('resampleMono'), 'ForcedAligner receives the original Kokoro waveform and its actual sample rate');
assert.ok(forcedAligner.includes('english-mfa-v3.1.0.tar.bz2') && forcedAligner.includes('final.alimdl') && forcedAligner.includes('lexicon.txt'), 'English MFA model is installed and required model files are validated');
assert.ok(kokoroSpeaker.includes('forcedAligner.align(audio.samples, audio.sampleRate, text)') && kokoroSpeaker.includes('measuredPhones'), 'Kokoro uses measured phone intervals before falling back to estimated grapheme timing');
assert.ok(kokoroSpeaker.includes('playbackSeconds = played.toFloat() / audio.sampleRate') && kokoroSpeaker.includes('alignedPhones: List<AlignedPhone>'), 'Viseme scheduling uses the AudioTrack playback clock and measured phone intervals when provided');
assert.ok(kokoroSpeaker.includes('onAlignmentProgress') && kokoroSpeaker.includes('onAlignmentStatus') && nativeBridge.includes('تنزيل نموذج محاذاة الفونيمات') && nativeBridge.includes('تُستخدم حركة فم تقديرية'), 'Android exposes alignment download progress and reports when it falls back to estimated timing');
assert.ok(kokoroSpeaker.includes('Duration-weighted grapheme timeline') && kokoroSpeaker.includes('buildVisemeTimeline(text)'), 'Estimated grapheme timing is explicitly retained only as a fallback until the forced aligner is connected');
assert.ok(modelInstaller.includes('kokoro-en-v0_19.previous') && modelInstaller.includes('if (!temp.renameTo(output))'), 'Model updates preserve the previous working model if replacement fails');
assert.ok(modelInstaller.includes('StatFs(appFilesDir.absolutePath)') && modelInstaller.includes('ensureFreeSpace(8L * 1024 * 1024)'), 'Model downloads and archive extraction reserve free device storage');
assert.ok(androidWorkflow.includes('installed on demand in-app') && !androidWorkflow.includes('Download and bundle offline AI models'), 'Android build does not package large model weights');
assert.ok(html.includes('.emma-avatar.emma-3d-ready::after{display:none}') && html.trimEnd().endsWith('</html>'), 'Emma WebGL mouth fallback rule stays inside the document style and HTML closes cleanly');
assert.ok(emma3d.includes('new T.WebGLRenderer') && emma3d.includes('PerspectiveCamera'), 'Emma 3D renderer and perspective camera exist');
assert.ok(emma3d.includes('setState') && emma3d.includes('setMouth'), 'Emma 3D rig accepts conversation and mouth states');
assert.ok(emma3d.includes('headGeo') && emma3d.includes('SphereGeometry'), 'Emma has independent 3D head geometry');
assert.ok(emma3d.includes('const eyes=[]') && emma3d.includes('const jaw=new T.Group()') && emma3d.includes('eyes.push({eye,lid,brow,side})'), 'Emma has independently rigged eyes, brows and jaw');
assert.ok(emma3d.includes('setViseme') && emma3d.includes('state.blink') && html.includes('window.Emma3D?.setViseme(shape)'), 'Emma supports visemes and eyelid animation connected to PWA');
assert.ok(emma3d.includes('visemePresets') && emma3d.includes('state.viseme==="closed"') && emma3d.includes('teeth.scale.set'), 'Emma visemes change mouth aperture, width, closed lips and visible teeth geometry');
assert.ok(emma3d.includes('const visemePresets=') && emma3d.includes('const morphAliases='), 'Emma defines procedural and imported-model viseme mappings');
assert.ok(!emma3d.includes('new T.PlaneGeometry'), 'Emma face is not a flat portrait texture');
assert.ok(emma3d.includes('visibilitychange') && emma3d.includes('webglcontextlost'), 'Emma renderer pauses in background and handles WebGL loss');
assert.ok(emma3d.includes('face.classList.add("emma-3d-ready")') && emma3d.includes('webglcontextrestored'), 'Emma restores the 3D canvas after WebGL context recovery');
assert.ok(emma3d.includes('typeof ResizeObserver!=="undefined"') && emma3d.includes('window.removeEventListener("resize",resize)'), 'Emma handles WebView resize and cleans up listeners');
assert.ok(emma3d.includes('IntersectionObserver') && emma3d.includes('prefers-reduced-motion'), 'Emma renderer respects visibility and reduced-motion preferences');
assert.ok(emma3d.includes('renderer.dispose()') && emma3d.includes('destroy()'), 'Emma renderer has explicit resource cleanup');

function validateInlineScript(source, label) {
  const start = source.indexOf('<script>');
  const end = source.indexOf('</script>', start);
  assert.ok(start >= 0 && end > start, label + ': application JavaScript block exists');
  new Script(source.slice(start + 8, end), { filename: label + ':inline-script' });
}

validateInlineScript(html, 'docs/index.html');
for (const [file, expected] of [
  ['index.html', html],
  ['manifest.webmanifest', manifestText],
  ['sw.js', sw],
  ['emma-3d.js', emma3d],
  ['vendor/three.min.js', threeRuntime],
  ['vendor/gltf-loader.js', gltfLoader]
]) {
  const embedded = read(resolve(androidPwaDir, file));
  assert.equal(embedded, expected, 'Android embedded PWA must match docs/' + file);
}
validateInlineScript(read(resolve(androidPwaDir, 'index.html')), 'Android embedded PWA');
for (const id of ['home','speak','words','progress','settings','messages','entry','send','mic','wordform','wordlist','llmurl','sburl','sync','autoSpeak','voiceChoice']) {
  assert.ok(html.includes('id="' + id + '"'), 'Required UI element: ' + id);
}
assert.equal(manifest.name, 'ENGLISH Ω — Emma English Coach');
assert.equal(manifest.display, 'standalone');
assert.ok(manifest.icons?.length, 'Install icons declared');
for (const icon of manifest.icons) {
  const local = resolve(docsDir, icon.src.replace(/^\.\//, ''));
  assert.ok(existsSync(local), 'Manifest icon exists: ' + icon.src);
}
assert.ok(sw.includes('install') && sw.includes('fetch'), 'Service worker install and fetch handlers exist');
console.log('ENGLISH Ω PWA and Android embedded-copy smoke tests passed.');
