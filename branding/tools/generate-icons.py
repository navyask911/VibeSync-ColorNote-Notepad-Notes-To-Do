#!/usr/bin/env python3
"""Generate Android launcher PNG derivatives from the canonical VibeSync icon master.

Requires Pillow:
    python3 -m pip install Pillow

Run from the repository root:
    python3 branding/tools/generate-icons.py

The script never creates a master/placeholder asset. It refuses to run until
the approved 1024x1024 master exists at the requested input path.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from PIL import Image


DEFAULT_MASTER = Path("branding/icon-master/vibesync-icon-master-1024.png")
DEFAULT_BRANDING_ROOT = Path("branding")
MIPMAP_SIZES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Generate Android icon density PNGs and adaptive foreground from the canonical 1024px master."
    )
    parser.add_argument(
        "--master",
        type=Path,
        default=DEFAULT_MASTER,
        help=f"Canonical square 1024x1024 PNG (default: {DEFAULT_MASTER})",
    )
    parser.add_argument(
        "--branding-root",
        type=Path,
        default=DEFAULT_BRANDING_ROOT,
        help=f"Branding output root (default: {DEFAULT_BRANDING_ROOT})",
    )
    parser.add_argument(
        "--adaptive-scale",
        type=float,
        default=0.66,
        help="Fraction of the 1024px adaptive foreground canvas occupied by the centered master (default: 0.66).",
    )
    return parser.parse_args()


def load_master(path: Path) -> Image.Image:
    if not path.is_file():
        raise FileNotFoundError(
            f"Canonical master not found: {path}. Upload the approved master; no placeholder will be generated."
        )

    with Image.open(path) as source:
        if source.format != "PNG":
            raise ValueError(f"Master must be PNG: {path}")
        if source.size != (1024, 1024):
            raise ValueError(f"Master must be exactly 1024x1024; got {source.width}x{source.height}")
        return source.convert("RGBA")


def save_android_derivatives(master: Image.Image, branding_root: Path, adaptive_scale: float) -> list[Path]:
    outputs: list[Path] = []
    resampling = Image.Resampling.LANCZOS

    for density, pixels in MIPMAP_SIZES.items():
        destination = branding_root / "android" / density / "ic_launcher.png"
        destination.parent.mkdir(parents=True, exist_ok=True)
        resized = master.resize((pixels, pixels), resampling)
        resized.save(destination, format="PNG", optimize=True)
        outputs.append(destination)

    canvas_size = 1024
    foreground_pixels = round(canvas_size * adaptive_scale)
    foreground = master.resize((foreground_pixels, foreground_pixels), resampling)
    adaptive_canvas = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    offset = ((canvas_size - foreground_pixels) // 2, (canvas_size - foreground_pixels) // 2)
    adaptive_canvas.alpha_composite(foreground, dest=offset)

    adaptive_destination = branding_root / "android" / "adaptive-foreground.png"
    adaptive_destination.parent.mkdir(parents=True, exist_ok=True)
    adaptive_canvas.save(adaptive_destination, format="PNG", optimize=True)
    outputs.append(adaptive_destination)
    return outputs


def main() -> int:
    args = parse_args()
    if not 0.5 <= args.adaptive_scale <= 1.0:
        print("--adaptive-scale must be between 0.5 and 1.0", file=sys.stderr)
        return 2

    try:
        master = load_master(args.master)
        outputs = save_android_derivatives(master, args.branding_root, args.adaptive_scale)
    except (OSError, ValueError) as error:
        print(f"Icon generation failed: {error}", file=sys.stderr)
        return 1

    for path in outputs:
        print(path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
