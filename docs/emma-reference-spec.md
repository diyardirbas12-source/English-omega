# Emma visual reference and 3D acceptance criteria

## Approved visual reference

The approved reference supplied in the project conversation is a four-view character sheet (front, three-quarter, profile, rear), 1536 × 864 pixels. It is the visual authority for Emma's appearance. Do not substitute a generic face or reinterpret the design without approval.

## Observable design anchors

- Face: softly oval, gently tapered lower face, rounded chin, balanced cheek volume.
- Eyes: blue-green irises, almond-shaped eyes, dark upper lash line.
- Brows: medium-dark brown, softly arched.
- Nose: straight, narrow bridge, softly rounded tip.
- Mouth: medium-width pink lips with a natural cupid's bow.
- Hair: long, dense, chestnut-brown, loose waves, near-centre part; hair volume and silhouette must remain consistent in front, profile and rear views.
- Clothing: fitted black short-sleeve crew/scoop-neck top.
- Rear silhouette: long wavy hair covers most of the upper back; do not omit rear hair volume.

## Required model deliverable

The procedural Three.js head is only a temporary runtime fallback. The production deliverable must be a real, rigged, textured 3D character asset (GLB/glTF) with:
- matching head and facial proportions, skin, eyes, brows, nose, lips and ears;
- separate scalp/hair mesh with groomed strands or convincing layered hair geometry;
- torso and fitted black top;
- a deformable facial rig with jaw and eye controls plus named viseme blendshapes;
- head/neck and upper-body skeleton suitable for conversational idle, listening and speaking motion;
- PBR materials and optimized textures suitable for Android WebGL.

## Acceptance checks

1. Compare front, three-quarter, profile and rear renders against the corresponding reference panels at the same camera framing.
2. Check silhouette and landmark alignment (eye line, nose tip, mouth line, chin, hairline, crown and shoulder line).
3. Confirm no face-plane/portrait-card is used as a substitute for facial geometry.
4. Confirm mouth visemes deform the actual lips/jaw and are driven by audio-aligned phoneme timestamps.
5. Check the GLB loads in Android WebView and desktop PWA, and survives resize, background/foreground and WebGL context restoration.
6. Record measured APK/asset sizes and test frame rate and memory on the target Android device.

## Current implementation status

- The repository contains a generic rigged GLB base, and the PWA/Android runtime now loads it through a locally vendored Three.js GLTFLoader. The procedural avatar is retained only as a load-failure fallback. The imported base is not a photorealistic scan or a reference-matched Emma model.
- The runtime attempts to map `rest`, `neutral`, `open`, `wide`, `round`, `closed` and `teeth` visemes to matching named GLB morph targets when present. The generic base's facial morph targets have not yet been verified; if none exist, the imported model will not have actual lip deformation. The procedural fallback still has approximate mouth geometry. The Android aligner supplies phone intervals only when its model installs and alignment succeeds; device timing is not yet verified.
- Android Kokoro now attempts local English MFA forced alignment on the generated waveform and transcript, and schedules phone intervals against the playback clock. Grapheme timing remains a fallback if alignment cannot be installed or computed; physical-device timing accuracy is not yet verified.
- The reference sheet is documented here but has not been used to sculpt or texture the generic GLB. The imported GLB exists and is wired into the runtime, but it does not yet satisfy the reference-matching acceptance checks. Do not claim that the final Emma character has been delivered.
