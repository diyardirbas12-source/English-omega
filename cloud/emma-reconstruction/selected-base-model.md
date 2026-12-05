# Selected Emma base model

## Approved source

- Asset: Grab3D — Woman Base Mesh
- Product page: https://grab3d.com/models/characters/woman-base-character/
- Direct GLB download: https://grab3d.com/dl/woman-base-character/woman-base-character.glb
- License: CC0 1.0, as stated on the product page
- Selected variant: Rigged GLB (12 MB) for walk/run; full-detail static GLB is listed as 13 MB with 4K PBR textures.
- Source dimensions: 1.68 m height.
- Source geometry: 305,702 triangles for full-detail tier; lightweight tier 152,851 triangles.
- Rigged version is listed separately and includes walk/run animation.

## Integration decision

Use this model as a **temporary full-body base** for Emma, not as the final identity-matched character. Its neutral base appearance, tied-back hair, sports top and shorts are not the approved Emma design. Before shipping:

1. Download the rigged GLB and retain the source license/manifest alongside it.
2. Inspect the actual GLB in Blender and a glTF viewer; confirm skeleton, skin weights, materials, texture dimensions, animation clips and scale.
3. Create Emma's intended hairstyle, face, clothing and proportions in Blender; do not claim likeness to the reference until visually compared.
4. Add facial morph targets (jaw, lips, blink and expressions) and validate them in the Android/WebView renderer.
5. Optimize a mobile build (mesh LOD/decimation, texture compression and draw-call reduction) and test on a physical Android device.
6. Only then replace the procedural placeholder in the app.

## Important implementation status

This file records the selected source and integration requirements. It does **not** mean the GLB binary has been downloaded, committed, imported, rigged for facial animation, or integrated into the running app. The GitHub text-file connector cannot commit binary GLB payloads; a separate binary asset transfer/build step is required. No paid service is needed or authorized.
