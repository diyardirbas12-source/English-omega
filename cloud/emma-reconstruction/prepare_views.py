#!/usr/bin/env python3
"""Split Emma's four-view contact sheet and create provisional Pixal3D transforms.

Supports unequal panel widths through explicit x-boundaries. No GPU is needed.
Camera poses remain provisional and must be calibrated before reconstruction.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path

from PIL import Image


def camera_to_world(azimuth_degrees: float, distance: float, target_z: float) -> list[list[float]]:
    """Blender/NeRF camera-to-world matrix for a Z-up scene."""
    a = math.radians(azimuth_degrees)
    px = math.sin(a) * distance
    py = -math.cos(a) * distance
    pz = target_z
    fx, fy, fz = -px, -py, target_z - pz
    fl = math.sqrt(fx * fx + fy * fy + fz * fz)
    fx, fy, fz = fx / fl, fy / fl, fz / fl
    rx, ry, rz = fy, -fx, 0.0
    rl = math.sqrt(rx * rx + ry * ry + rz * rz)
    rx, ry, rz = rx / rl, ry / rl, rz / rl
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


def panel_bounds(width: int, boundaries: list[int] | None) -> list[tuple[int, int]]:
    """Return four left-inclusive/right-exclusive panels."""
    if boundaries is None:
        edges = [round(i * width / 4) for i in range(5)]
    else:
        if len(boundaries) != 3:
            raise ValueError("Exactly three x-boundaries are required for four panels.")
        edges = [0, *boundaries, width]
    if edges[0] != 0 or edges[-1] != width:
        raise ValueError("Panel boundaries must start at 0 and end at image width.")
    if any(not isinstance(x, int) for x in edges):
        raise ValueError("Panel boundaries must be integer pixel coordinates.")
    if any(b <= a for a, b in zip(edges, edges[1:])):
        raise ValueError("Panel boundaries must be strictly increasing and inside the image.")
    return list(zip(edges[:-1], edges[1:]))


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True, type=Path, help="Four-panel image, ordered front / 3-4 / profile / rear")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--fov-degrees", type=float, default=35.0)
    parser.add_argument("--distance", type=float, default=2.5)
    parser.add_argument("--target-z", type=float, default=0.0)
    parser.add_argument("--three-quarter-azimuth", type=float, default=35.0)
    parser.add_argument("--profile-azimuth", type=float, default=90.0)
    parser.add_argument("--panel-boundaries", help="Three comma-separated x coordinates separating unequal panels")
    args = parser.parse_args()

    if not (5.0 <= args.fov_degrees <= 120.0):
        raise SystemExit("FOV must be between 5 and 120 degrees.")
    if args.distance <= 0:
        raise SystemExit("Distance must be positive.")
    try:
        custom_boundaries = [int(x.strip()) for x in args.panel_boundaries.split(",")] if args.panel_boundaries else None
    except ValueError as exc:
        raise SystemExit("--panel-boundaries must contain integer pixel coordinates.") from exc

    args.output.mkdir(parents=True, exist_ok=True)
    names = [
        "view00_azim000.png",
        "view01_azim035.png",
        "view02_azim090.png",
        "view03_azim180.png",
    ]
    with Image.open(args.input) as source:
        image = source.convert("RGB")
        width, height = image.size
        if width < 4 or height < 4:
            raise SystemExit("Input image is too small.")
        try:
            bounds = panel_bounds(width, custom_boundaries)
        except ValueError as exc:
            raise SystemExit(str(exc)) from exc
        for name, (left, right) in zip(names, bounds):
            image.crop((left, 0, right, height)).save(args.output / name, optimize=True)

    azimuths = [0.0, args.three_quarter_azimuth, args.profile_azimuth, 180.0]
    frames = [{
        "file_path": name,
        "transform_matrix": camera_to_world(azimuth, args.distance, args.target_z),
        "camera_angle_x": math.radians(args.fov_degrees),
    } for name, azimuth in zip(names, azimuths)]
    manifest = {
        "camera_angle_x": math.radians(args.fov_degrees),
        "mesh_scale": 1.0,
        "panel_bounds_px": [[left, right] for left, right in bounds],
        "frames": frames,
        "notes": "Panel boundaries preserve the source sheet layout. Camera poses are provisional estimates, not calibrated photography metadata.",
    }
    (args.output / "transforms.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    print(f"Prepared four {height}px-high views in {args.output}")
    print(f"Panel bounds: {bounds}")
    print("Review camera direction and framing before multi-view inference.")


if __name__ == "__main__":
    main()
