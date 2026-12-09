#!/usr/bin/env python3
"""Bake the V41 world materials from Poly Haven photographs, or check the shipped tiles."""
import argparse
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image

from joined_assets import stitch

TEXTURES = Path(__file__).resolve().parents[1] / "assets/tex"
LUMINANCE = np.array((.2126, .7152, .0722), dtype=np.float32)


@dataclass(frozen=True)
class Scan:
    material: str
    source: str
    target: tuple
    contrast: float
    chroma: float
    relief: float
    metal: float = 0.0
    size: int = 512


SCANS = (
    Scan("Ground", "worn_asphalt", (93, 94, 90), 1.01, .23, .84),
    Scan("Concrete", "dirty_concrete", (139, 139, 131), .71, .32, .76, size=640),
    Scan("Teal", "rusty_metal_sheet", (89, 109, 101), .95, .49, .86, .44),
    Scan("Oxide", "rusty_painted_metal", (112, 71, 55), .91, .38, .83, .31),
    Scan("Hardware", "rusty_metal_sheet", (81, 85, 84), .93, .19, .74, .66),
    Scan("Silt", "gravel_road", (99, 96, 85), 1.13, .32, .91, size=640),
    Scan("Shale", "rock_face_04", (119, 111, 99), 1.18, .44, .86),
    Scan("TreadSteel", "metal_plate", (83, 88, 83), .92, .28, .80, .51),
    Scan("Ballast", "rocky_gravel", (126, 119, 108), 1.11, .56, .86),
)

# V40 surface normals are reimported from the photos with the same orientation.
RAIL_NORMALS = (
    ("RailAsphalt", "worn_asphalt", 768),
    ("RailConcrete", "concrete_wall_003", 768),
    ("RailSheet", "rusty_corrugated_iron", 640),
    ("RailVerge", "grass_path_3", 640),
    ("RailBrick", "factory_brick", 768),
    ("RailFloor", "damaged_concrete_floor", 768),
)


def read_layer(root, name, size):
    files = sorted(root.glob(f"{name}.*"))
    if not files:
        raise FileNotFoundError(f"{root}/{name}")
    with Image.open(files[0]) as image:
        return np.asarray(image.convert("RGB").resize((size, size), Image.Resampling.LANCZOS),
                          dtype=np.float32)


def save_layer(material, name, pixels):
    image = Image.fromarray(np.rint(np.clip(pixels, 0, 255)).astype(np.uint8))
    image.save(TEXTURES / f"{material}_{name}.png", optimize=True)


def normal_layer(root, size, strength):
    image = read_layer(root, "nor_gl", size) * (2 / 255) - 1
    # PNG row zero is uploaded as v=0. The source normals have +Y
    # pointing towards the top of the image, opposite to increasing rows.
    image[..., 0] *= strength
    image[..., 1] *= -strength
    image[..., 2] = np.clip(image[..., 2], .16, 1)
    image = stitch(image, margin=10)
    image /= np.linalg.norm(image, axis=-1, keepdims=True)
    return (image * .5 + .5) * 255


def bake(spec, root):
    rgb = read_layer(root, "Diffuse", spec.size)
    light = (rgb @ LUMINANCE)[..., None]
    base = np.array(spec.target) + (light - np.median(light)) * spec.contrast
    base = np.clip(base + (rgb - light) * spec.chroma, 15, 225)
    ao, rough, metal = read_layer(root, "arm", spec.size).transpose(2, 0, 1) / 255
    normal = normal_layer(root, spec.size, spec.relief)
    if spec.material == "Silt":
        # Embed the occasional sharp stone in the broad wheel-worn dirt scan.
        # The photo's own occlusion masks the gravel between exposed grains.
        gravel = root.parent / "rocky_gravel"
        stones = read_layer(gravel, "Diffuse", spec.size)
        stonesLight = (stones @ LUMINANCE)[..., None]
        gravelAO, gravelRough, _ = read_layer(gravel, "arm", spec.size).transpose(2, 0, 1) / 255
        grain = np.clip((gravelAO - .54) * 3.1, 0.0, .63)[..., None]
        base += (stonesLight - np.median(stonesLight)) * grain
        rough += (gravelRough - rough) * grain[..., 0]
        ao += (gravelAO - ao) * grain[..., 0] * .62
        normal += (normal_layer(gravel, spec.size, .76) - normal) * grain
        normal = stitch(normal * (2 / 255) - 1, margin=10)
        normal /= np.linalg.norm(normal, axis=-1, keepdims=True)
        normal = (normal * .5 + .5) * 255
    # Painted sheets are dielectric. Expose some metal only on scratched,
    # smoother parts of the photograph, keeping the oxide itself matte.
    sheen = np.clip((.92 - rough) * 2.0, 0.0, 1.0)
    metal = np.maximum(metal * .86, sheen * spec.metal) if spec.metal else np.zeros_like(ao)
    packed = np.stack((np.clip(rough, .39, .99), metal, np.clip(ao, .54, 1.0)), axis=-1)
    save_layer(spec.material, "Base", stitch(base, margin=10))
    save_layer(spec.material, "Packed", stitch(packed, margin=10) * 255)
    save_layer(spec.material, "Normal", normal)


def check():
    surfaces = [(spec.material, spec.size) for spec in SCANS]
    surfaces += [(material, size) for material, _, size in RAIL_NORMALS]
    for material, size in surfaces:
        for layer in ("Base", "Packed", "Normal"):
            with Image.open(TEXTURES / f"{material}_{layer}.png") as file:
                image = np.asarray(file)
            assert image.shape == (size, size, 3), (material, layer, image.shape)
            assert np.array_equal(image[0], image[-1]), (material, layer, "V repeat boundary")
            assert np.array_equal(image[:, 0], image[:, -1]), (material, layer, "U repeat boundary")
            if layer == "Normal":
                norm = np.linalg.norm(image.astype(np.float32) * (2 / 255) - 1, axis=-1)
                assert np.max(np.abs(norm - 1)) < .01, (material, "non-unit normals")
        print(f"PASS matched U/V edges, unit normals, PBR layers {material} {size}px")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--scans", type=Path, help="Folder holding the original V41 scan folders")
    parser.add_argument("--rail-scans", type=Path, help="Folder holding the original V40 rail scan folders")
    options = parser.parse_args()
    if options.scans:
        for spec in SCANS:
            source = options.scans / spec.source
            if not source.is_dir() and options.rail_scans:
                source = options.rail_scans / spec.source
            bake(spec, source)
    if options.rail_scans:
        for material, source, size in RAIL_NORMALS:
            save_layer(material, "Normal", normal_layer(options.rail_scans / source, size, 1.0))
    check()
