# Emma cloud reconstruction (free-only)

This folder prepares a reproducible multi-view Pixal3D input package for Emma. It does not rent compute, create an account, upload images, or trigger paid hardware.

## Free GPU route and limits

Use the official TencentARC Pixal3D Hugging Face Space first to validate the image-to-3D path: https://huggingface.co/spaces/TencentARC/Pixal3D

The Space currently reports that it runs on Hugging Face ZeroGPU. Free ZeroGPU accounts have a small daily quota (currently documented as 5 GPU minutes/day), queued shared hardware, and no dedicated persistent VM. The shared ZeroGPU hardware is RTX PRO 6000 Blackwell (48 GB for the large allocation / up to 96 GB for xlarge); it satisfies the requested >=24 GB VRAM threshold while available, but does not guarantee a continuous 24 GB+ machine or unlimited work. Do not add a payment method or enable paid hardware.

Important: the official hosted Space is a single-image demo. Pixal3D's upstream repository separately documents multi-view inference in `inference_mv.py`, with dedicated `*_mv` checkpoints and `transforms.json`. A custom multi-view ZeroGPU Space is a separate deployment task and must be tested for ZeroGPU compatibility; the upstream README warns that its H-series demo requirements may not match other GPU architectures.

## Current reference image

The supplied reference is a four-panel composite: front, three-quarter, profile and rear. `prepare_views.py` splits it into four original-resolution crops and writes a camera manifest. It deliberately does not resize, retouch, invent unseen anatomy, or claim the camera poses are calibrated.

**Important limitation:** this reference shows the head and upper torso only. It cannot provide reliable source geometry for Emma's legs, feet, or complete full-body proportions. A full-body model needs additional full-body front, side and rear reference images. With the current reference, target a high-quality head-and-upper-torso asset first.

## Prepare the multi-view input

On a Python environment with Pillow installed:

```bash
python prepare_views.py --input /path/to/emma-four-views.png --output ./prepared
```

The output contains:

- `view00_azim000.png` — front
- `view01_azim035.png` — three-quarter
- `view02_azim090.png` — profile
- `view03_azim180.png` — rear
- `transforms.json` — provisional Z-up camera-to-world matrices

The angles are initial estimates based on the panel order, not measured camera metadata. Inspect a preview and adjust `--profile-azimuth` / `--three-quarter-azimuth` if the profile or three-quarter side is reversed. Keep the front view first: Pixal3D expects it to be the canonical front view. The camera distance, target height and horizontal FOV are configurable.

## Model generation

The official multi-view command is:

```bash
python inference_mv.py --views_dir ./prepared --output ./emma_multiview.glb --low_vram --resolution 1024
```

This command is documented upstream. Multi-view inference requires the separate multi-view checkpoints and `pipeline_mv.json`; single-view weights are not a substitute. Start with low-VRAM/1024 on the shared free GPU. Increase resolution only if quota and hardware allow. Do not assume the entire generation will fit inside one 5-minute free ZeroGPU allocation.

## After GLB generation

A generated GLB is only the reconstruction stage; it is not automatically rigged or ready for lip sync.

1. Inspect front/profile/rear silhouette and texture seams in Blender.
2. Clean topology and separate hair, face, eyes, teeth, tongue and clothing where necessary.
3. Build body armature with Rigify.
4. Create facial shape keys / blendshapes for jaw, lips, blink and expression controls.
5. Export GLB and validate morph targets and skinning in a glTF viewer.
6. Connect phoneme intervals from the app's Sherpa-ONNX ForcedAligner to the face morph targets.
7. Test audio and mouth motion on the actual Android device.

Pixal3D is MIT-licensed. Blender is GPL; Rigify is distributed with Blender. Model checkpoints and third-party dependencies must be checked against their own model cards and NOTICE files before redistribution. This pipeline does not claim that every dependency or model weight shares the Pixal3D MIT license.

## Free-only safety rules

- No paid GPU, credits, subscription, card entry, or automatic upgrade.
- Use only the official ZeroGPU free quota or another explicitly free grant.
- Stop if the provider asks to switch to paid hardware.
- Store source photos and generated GLB in a private location; do not commit personal reference photos or large model weights to this repository.
- GitHub Actions runners are CPU-only for this pipeline; they validate scripts but do not perform 3D inference.

## Upstream references

- Pixal3D source and multi-view instructions: https://github.com/TencentARC/Pixal3D
- Official model card: https://huggingface.co/TencentARC/Pixal3D
- Official hosted demo: https://huggingface.co/spaces/TencentARC/Pixal3D
- Hugging Face ZeroGPU limits and hardware: https://huggingface.co/docs/hub/spaces-zerogpu
