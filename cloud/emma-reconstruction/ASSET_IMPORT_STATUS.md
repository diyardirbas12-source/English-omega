# Emma GLB asset import and runtime status

The selected Grab3D rigged GLB base has been downloaded by GitHub Actions and structurally checked as glTF 2.0. The file is 12,902,608 bytes and the import report records one mesh, one skin, 26 nodes, one material, three textures, and walk/run animation clips. The same GLB is present in the Android embedded PWA asset tree and the GitHub Pages PWA asset tree.

## Runtime integration added

- A local Three.js GLTFLoader is vendored in both PWA trees.
- The loader is included before `emma-3d.js` and cached by the service worker.
- `emma-3d.js` now loads `./emma-assets/emma-base-rigged.glb`, normalizes its height for the avatar viewport, and displays the GLB after successful load.
- The procedural avatar remains visible only as a fallback if the GLB loader or asset fails.
- If the imported GLB exposes compatible named facial morph targets, viseme groups are mapped to them. The presence and names of those morph targets are not yet confirmed.
- Runtime diagnostics expose model load status, morph-target count, and animation clip names.

## Not yet validated

- The Blender inspection workflow has been added, but its generated preview and detailed report have not yet been confirmed in the repository.
- The generic base has not been sculpted to match Emma's four-view reference. Its default hairstyle and clothing are not the approved Emma design.
- Facial shape keys, expressions, and actual GLB lip deformation are not yet confirmed.
- The Android WebView has not yet been tested with the loaded GLB on the target Infinix device.
- No successful Android CI build or on-device frame-rate/memory measurement is recorded here.

Next: verify Blender inspection output, inspect the face/hair/clothing and rig, then customize and export a reference-matched optimized GLB with tested facial shape keys before claiming final Emma completion.
