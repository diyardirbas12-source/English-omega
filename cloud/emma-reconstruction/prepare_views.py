#!/usr/bin/env python3
"""Split Emma's four-view contact sheet and create provisional Pixal3D transforms.

No GPU is needed. The script preserves each panel's pixel resolution and does not
claim to calibrate the original photography. Camera poses are initial estimates.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path

from PIL import Image


def camera_to_world(azimuth_degrees: float, distance: float, target_z: float) -> list[list[float]]:
    """Blender/NeRF camera-to-world matrix for a Z-up scene.

    Canonical front is azimuth 0 at (0, -distance, target_z).
    Camera local -Z points at the target and local +Y is up.
    """
    a = math.radians(azimuth_degrees)
    px = math.sin(a) * distance
    py = -math.cos(a) * distance
    pz = target_z

    # Direction from camera to object origin.
    fx, fy, fz = -px, -py, target_z - pz
    fl = math.sqrt(fx * fx + fy * fy + fz * fz)
    fx, fy, fz = fx / fl, fy / fl, fz / fl

    # World up is +Z. right = forward x up.
    rx, ry, rz = fy, -fx, 0.0
    rl = math.sqrt(rx * rx + ry * ry + rz * rz)
    rx, ry, rz = rx / rl, ry / rl, rz / rl

    # Camera up = right x backward.
    bx, by, bz = -fx, -fy, -fz
    ux = ry * bz - rz * by
    uy = rz * bx - rx * bz
    uz = rx * by - ry * bx

    return [
        [rx, ux, bx, px],
        [ry, uy, by, py],
        [rz, uz, bz, pz],
        [0.0, 0.0, 0.0, 1.0],
    ]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True, type=Path, help="Four-panel image, ordered front / 3-4 / profile / rear")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--fov-degrees", type=float, default=35.0)
    parser.add_argument("--distance", type=float, default=2.5)
    parser.add_argument("--target-z", type=float, default=0.0)
    parser.add_argument("--three-quarter-azimuth", type=float, default=35.0)
    parser.add_argument("--profile-azimuth", type=float, default=90.0)
    args = parser.parse_args()

    if not (5.0 <= args.fov_degrees <= 120.0):
        raise SystemExit("FOV must be between 5 and 120 degrees.")
    if args.distance <= 0:
        raise SystemExit("Camera distance must be positive.")

    args.output.mkdir(parents=True, exist_ok=True)
    with Image.open(args.input) as source:
        image = source.convert("RGB")
        width, height = image.size
        if width < 4 or height < 4:
            raise SystemExit("Input image is too small.")
        # Equal four-column layout. Any remainder pixels are assigned to the final panel.
        bounds = [(round(i * width / 4), round((i + 1) * width / 4)) for i in range(4)]
        names = [
            "view00_azim000.png",
            "view01_azim035.png",
            "view02_azim090.png",
            "view03_azim180.png",
        ]
        for name, (left, right) in zip(names, bounds):
            if right <= left:
                raise SystemExit("Invalid panel bounds.")
            image.crop((left, 0, right, height)).save(args.output / name, optimize=True)

    azimuths = [0.0, args.three_quarter_azimuth, args.profile_azimuth, 180.0]
    frames = []
    for name, azimuth in zip(names, azimuths):
        frames.append({
            "file_path": name,
            "transform_matrix": camera_to_world(azimuth, args.distance, args.target_z),
            "camera_angle_x": math.radians(args.fov_degrees),
        })

    manifest = {
        "camera_angle_x": math.radians(args.fov_degrees),
        "mesh_scale": 1.0,
        "frames": frames,
        "notes": "Provisional camera poses inferred from panel order; calibrate azimuth, FOV, distance and target before final reconstruction.",
    }
    (args.output / "transforms.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"Prepared four {height}px-high views in {args.output}")
    print("Review the camera directions and profile side before running inference_mv.py.")


if __name__ == "__main__":
    main()
