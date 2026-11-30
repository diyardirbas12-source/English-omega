# Emma reconstruction status

- [x] Select an open-source multi-view reconstruction route (Pixal3D, MIT source code).
- [x] Document free-only GPU constraints and prohibit paid hardware.
- [x] Add a deterministic four-panel splitter and provisional camera manifest generator.
- [x] Add CPU-only unit tests and a GitHub Actions validation workflow.
- [ ] Run the splitter against the actual Emma reference image and inspect each crop.
- [ ] Calibrate the three-quarter/profile camera azimuths and camera framing.
- [ ] Run the upstream Pixal3D multi-view checkpoint on a free ZeroGPU allocation.
- [ ] Inspect and clean the generated GLB in Blender.
- [ ] Create body and facial rigs, then facial shape keys.
- [ ] Validate GLB skinning and morph targets in a glTF viewer.
- [ ] Integrate morph targets with the app's aligned phoneme timestamps.
- [ ] Perform audio/viseme synchronization tests on the target Android phone.

No GPU inference or GLB generation has been run by this preparation commit. The official hosted demo is available on ZeroGPU, but the current demo is not confirmed to expose Pixal3D's multi-view inference interface.
