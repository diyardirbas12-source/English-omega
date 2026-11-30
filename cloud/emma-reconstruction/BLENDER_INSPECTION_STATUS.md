# Blender GLB inspection

The CI job preserves generated inspection reports and four-view renders even when production acceptance fails. A failed acceptance gate is an intentional quality block, not permission to publish the candidate.

Current source limitation: the Grab3D base has one skinned mesh, one material, and all 163,993 vertices assigned to skeleton groups. The legacy hair cannot be safely isolated by deleting disconnected or unweighted islands. The pipeline therefore records zero legacy-hair vertices removed and refuses production promotion until a validated segmentation or replacement head asset is available.

Separate facial feature meshes are prototype geometry only. No watertight skin integration, calibrated reference comparison, or on-device visual approval is implied.
