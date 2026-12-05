# Emma reference reconstruction specification

Status: reference received; production reconstruction and device validation are not yet complete.

## Reference observations

The supplied 1536 x 864 reference is a four-view portrait sheet: frontal, three-quarter, profile, and rear. It shows the same adult female character in all four views.

- Face: softly oval facial silhouette, gently tapered jaw and chin, balanced cheek volume, straight-to-soft nose bridge, medium-full natural lips, softly defined eyebrows.
- Eyes: light blue/green irises, almond-shaped eyes, dark upper lash line, natural eyelid folds.
- Hair: long, voluminous, wavy chestnut/dark brown hair; center-to-slightly-offset part; loose waves framing both cheeks; substantial rear hair volume reaching below the shoulder blades.
- Skin: light warm-neutral complexion with natural, non-plastic shading.
- Clothing visible in the reference: plain fitted black short-sleeve top with a modest rounded neckline.
- Reference limitations: only head, neck, shoulders, upper torso, and hair are visible. Lower body, full-body proportions, shoes, and back clothing construction are not specified and must not be presented as reference-derived.

### Exact source-sheet panel geometry

The supplied source is 1536 x 864 px and its four panels are not equal-width. Use these left-inclusive/right-exclusive x ranges:
- Front: 0–408 (408 x 864 px)
- Three-quarter: 408–802 (394 x 864 px)
- Profile: 802–1174 (372 x 864 px)
- Rear: 1174–1536 (362 x 864 px)

Prepare the views with:
`python prepare_views.py --input emma-four-views.png --output ./prepared --panel-boundaries 408,802,1174`

Do not use equal-quarter splitting for this reference. The panel edges are measured from the supplied composite; the camera azimuths and FOV remain provisional and still require calibration.

### Hair and face reconstruction notes

- Hairline/part: natural center-to-slightly-offset part; no slicked-back crest, bun, ponytail, or raised rear knot.
- Crown: soft rounded volume with visible root direction radiating from the part; avoid a hard cap or helmet silhouette.
- Front framing: loose layered waves sweep beside the temples and cheeks without crossing or covering the eyes, nose, or mouth.
- Sides: broad, overlapping chestnut waves with alternating darker lowlights and restrained warm-brown highlights; avoid thin uniform rods or repeated identical tubes.
- Length: long waves continue over the shoulders and down the upper back; the rear view has a continuous, dense silhouette with irregular tapered ends.
- Face: soft oval outline, gently narrowed lower third, rounded chin, moderate cheek fullness, straight/slightly soft nasal bridge, natural medium-full lips, softly arched brows, almond eyes with blue-green irises.
- Surface quality: retain natural skin roughness and subtle color variation; avoid over-smoothed plastic skin, blown-out highlights, or sharp seams around facial features.

## Required mesh and rig deliverables

Create a custom head/neck mesh and hair mesh from the four views; do not relabel the generic Grab3D face as Emma. Keep the existing generic GLB as a fallback asset until the custom asset passes inspection.

The exported GLB must contain actual morph targets (glTF morph targets / Blender Shape Keys), not only JavaScript transforms. Required semantic controls:

- Jaw: `jawOpen`, `jawForward`, `jawLeft`, `jawRight`
- Lips: `mouthClose`, `mouthFunnel`, `mouthPucker`, `mouthSmileLeft`, `mouthSmileRight`, `mouthFrownLeft`, `mouthFrownRight`, `mouthStretchLeft`, `mouthStretchRight`, `upperLipRaise`, `lowerLipDepress`, `lipPress`
- Visemes: `viseme_sil`, `viseme_PP`, `viseme_FF`, `viseme_TH`, `viseme_DD`, `viseme_kk`, `viseme_CH`, `viseme_SS`, `viseme_nn`, `viseme_RR`, `viseme_aa`, `viseme_E`, `viseme_I`, `viseme_O`, `viseme_U`
- Eyes and brows: `eyeBlinkLeft`, `eyeBlinkRight`, `eyeSquintLeft`, `eyeSquintRight`, `eyeWideLeft`, `eyeWideRight`, `browInnerUp`, `browOuterUpLeft`, `browOuterUpRight`, `browDownLeft`, `browDownRight`

Use neutral/rest positions as the basis. Ensure morph targets preserve lip contact, eyelid closure, and cheek silhouette; avoid eyeball/eyelid intersections. Hair must be a separate optimized mesh with appropriate scalp coverage and weighted motion bones.

## Runtime acceptance tests

1. GLB structural inspection: non-zero facial morph target count; expected names present; finite vertex deltas; no NaN/Inf; valid skin weights; no unweighted unintended geometry.
2. Render inspection: frontal, three-quarter, profile, and rear renders against the supplied reference. Compare silhouette, hairline, parting, wave volume, jaw/chin, nose projection, and eye spacing. A single attractive front render is insufficient.
3. Android WebView: verify GLB load, morph target updates, frame time, memory, and graceful fallback on the target ARM64 device.
4. Lip-sync: record audio playback-head timestamps and the exact morph-weight updates. Report median, p95, and maximum absolute timing error, missed intervals, and alignment fallback rate across at least 20 utterances. Do not label grapheme timing as phoneme alignment.
5. Audio alignment: use the exact generated Kokoro waveform and transcript; validate returned phone intervals are monotonic, in-range, and mapped to supported visemes. Calibrate for AudioTrack output latency on-device before reporting accuracy.

## Model packaging policy

Keep the Android application package separate from large model weights. Publish versioned, independently downloadable model bundles with HTTPS, pinned SHA-256, size checks, free-space checks, safe extraction, atomic installation, and explicit model/license metadata. Do not silently substitute model quantizations. The chosen GGUF must be compatible with the app's llama.cpp build and the target device RAM; the Whisper model must be selected by measured RAM/latency/accuracy trade-off. Never claim that a model is bundled unless the APK inspection proves it.

## Completion gates

- No claim of Emma likeness before four-view visual review.
- No claim of facial Shape Keys until the exported GLB morph target list is inspected.
- No claim of lip-sync accuracy until on-device timing measurements are attached.
- No claim of model inclusion until APK contents and model hashes are verified.

## Reference confirmation — 2026-12-04

The user re-supplied the four-view 1536 x 864 reference sheet. It confirms the existing manually measured panel boundaries (408, 802, 1174 px) and the existing frontal, three-quarter, profile, and rear landmark guide in `emma-reference-landmarks.json`. Treat this exact sheet as the authoritative visual target for the next candidate review. The visual review must compare all four views; the manually estimated landmarks are guidance, not ground-truth measurements. Preserve the reference's long, loose, chestnut S-wave hair with no bun or ponytail, blue-green eyes, softly oval face, and black short-sleeve top. Do not approve the candidate solely because geometry generation or GLB round-trip checks pass.

## Mandatory hair and rig rejection gates — 2026-12-05

A collection of separate tapered strands is not accepted as a finished hairstyle. The production candidate must include a continuous scalp-fitted hair mantle that covers the crown and posterior scalp, then transitions into long loose chestnut S-waves. The bun/ponytail silhouette in the base model must not remain visible from any of the four review views.

The Blender report must include all of the following before a candidate can proceed:
- `glb_roundtrip_validation.hair_mantle_created == true`
- At least 1,000 scalp-surface fit samples, a finite measured minimum clearance, and at least one recorded fit correction.
- `hair_rig_attachment_validation.passed == true`, with at least one weighted hair mesh surviving GLB re-import and animation validation.
- Four-view render review of front, three-quarter, profile, and rear; no detached straight strands, floating geometry, bun, or ponytail.
- Facial morphs must pass animated head-rig attachment validation, not only shape-key export checks.

Missing report fields are failures, not implicit passes. A technically valid GLB without the complete loose hairstyle and animated rig attachment remains a rejected production candidate.
