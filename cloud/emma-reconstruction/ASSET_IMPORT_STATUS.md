# Emma GLB asset import and runtime status

The selected Grab3D rigged GLB base has been downloaded by GitHub Actions and structurally checked as glTF 2.0. The file is 12,902,608 bytes and the import report records one mesh, one skin, 26 nodes, one material, three textures, and walk/run animation clips. The same GLB is present in the Android embedded PWA asset tree and the GitHub Pages PWA asset tree.

## Runtime integration added

- A local Three.js GLTFLoader is vendored in both PWA trees.
- The loader is included before `emma-3d.js` and cached by the service worker.
- `emma-3d.js` now loads `./emma-assets/emma-base-rigged.glb`, normalizes its height for the avatar viewport, and displays the GLB after successful load.
- The procedural avatar remains visible only as a fallback if the GLB loader or asset fails.
- If the imported GLB exposes compatible named facial morph targets, viseme groups are mapped to them. The presence and names of those morph targets are not yet confirmed.
- Runtime diagnostics expose model load status, morph-target count, and animation clip names.

## Confirmed Blender inspection

- Blender 5.0.1 successfully imported the GLB and generated four neutral-rest body views (`front`, `rear`, `left`, `right`) plus four head-focused views (`head-front`, `head-rear`, `head-left`, `head-right`) under `docs/emma-assets/`, alongside `docs/emma-assets/emma-blender-inspection.json`.
- The head-focused previews use the actual `Head` vertex group for framing; they are not generated from the missing Emma reference image.
- The report confirms a main mesh with 163,993 vertices and 300,000 polygons, one 24-bone armature, and `walk`/`run` actions.
- The report confirms **zero shape keys** on both mesh objects. Therefore this GLB cannot currently produce real facial blendshape lip-sync or expression changes.
- A second unweighted mesh named `Icosphere` (42 vertices, 80 polygons) is present and requires visual/structural inspection before deciding whether to remove it.
- Visual inspection confirms a tied-back bun hairstyle, athletic top and shorts, and a generic neutral face. The generic base has not been sculpted to match Emma's four-view reference; its hairstyle and clothing are not the approved Emma design.
- Facial shape keys are confirmed absent; facial expressions and actual GLB lip deformation are not implemented in the imported asset.
- The PWA smoke test passed on commit `dc20900f`; this verifies static/runtime wiring assertions only, not a live browser or Android WebView rendering session.
- The Android WebView has not yet been tested with the loaded GLB on the target Infinix device.
- A successful Android CI build and on-device frame-rate/memory measurement are still pending.

Next: inspect the rendered preview and four-view silhouette; identify and remove or retain the unweighted auxiliary mesh; optimize the 300k-polygon base for Android; author and validate facial controls; then customize and export a reference-matched GLB. The current report and preview are technical evidence only, not a finished Emma character.
