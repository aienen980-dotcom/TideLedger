"""Prepare mobile PBR maps from Poly Haven CC0 scans and paint original yard signs."""

from pathlib import Path
import random

import numpy as np
from PIL import Image, ImageDraw, ImageFont

PROJECT = Path(__file__).resolve().parents[1]
SCANS = PROJECT.parent / "imported-textures"
OUT = PROJECT / "assets" / "tex"


def load(name, layer, size):
    path = SCANS / f"{name}_{layer}.jpg"
    with Image.open(path) as image:
        return np.asarray(image.convert("RGB").resize((size, size), Image.Resampling.LANCZOS), np.float32) / 255


def save(name, layer, colors):
    image = Image.fromarray(np.rint(np.clip(colors, 0, 1) * 255).astype(np.uint8))
    store(image, OUT / f"{name}_{layer}.png")


def store(image, path):
    pending = path.with_suffix(".png.tmp")
    image.save(pending, format="PNG", optimize=True)
    pending.replace(path)


def packed(name, size):
    arm = load(name, "arm", size)
    return arm[..., [1, 2, 0]]


def normal(name, size):
    value = load(name, "normal", size) * 2 - 1
    value /= np.maximum(np.linalg.norm(value, axis=2, keepdims=True), .01)
    return value * .5 + .5


def use_scans():
    for target, src, size, color in [
        ("Ground", "worn_asphalt", 768, (.81, .88, .96)),
        ("Concrete", "concrete", 768, (.90, .95, .96)),
        ("Oxide", "rusty_painted_metal", 576, (.99, .90, .83)),
    ]:
        base = load(src, "diff", size) * color
        data = packed(src, size)
        if target == "Ground":
            data[..., 0] = np.clip(data[..., 0] * .82, .26, .80)
        save(target, "Base", base)
        save(target, "Packed", data)
        save(target, "Normal", normal(src, size))

    # Keep patches of reddish corrosion on both paint schemes.
    size = 576
    source = load("rusty_painted_metal", "diff", size)
    lum = np.sum(source * (.24, .62, .14), axis=2)
    oxide = np.clip((source[..., 0] - source[..., 2] - .115) * 2.1, .06, .67)
    paint = (lum * .86 + .11)[..., None] * np.array([.55, .85, .86])
    green = paint * (1 - oxide[..., None]) + source * oxide[..., None]
    save("Teal", "Base", green)
    save("Teal", "Packed", packed("rusty_painted_metal", size))
    save("Teal", "Normal", normal("rusty_painted_metal", size))

    # Blend weathering into machine hardware at a finer scale than corrugated panels.
    w = 512
    zinc = load("rusty_painted_metal", "diff", w)
    strength = np.sum(zinc * (.27, .62, .11), axis=2)
    with Image.open(PROJECT.parent / "TideLedger/RawAssets/Textures/Hardware_Base.png") as current:
        base = np.asarray(current.convert("RGB").resize((w,w)), np.float32) / 255
    save("Hardware", "Base", base * .61 + (strength[..., None] * .58 + .096) * (.26, .29, .31))
    maps = packed("rusty_painted_metal", w)
    maps[...,1] = np.maximum(.54,maps[...,1]*.60)
    maps[...,0] = np.clip(maps[...,0]*.67,.28,.73)
    save("Hardware", "Packed", maps)


def signs():
    f = "/usr/share/fonts/truetype/open-sans/OpenSans-Bold.ttf"
    serif = "/usr/share/fonts/truetype/liberation/LiberationMono-Bold.ttf"
    for index, (name, heading, second) in enumerate([
        ("YardMark", "TIDE STATION", "02    /    LOADING YARD"),
        ("PumpMark", "PUMP HALL", "02    /    MAINTENANCE"),
        ("FreightMark", "FREIGHT", "03    /    AUTHORIZED ACCESS"),
    ]):
        rng = random.Random(index+1938)
        image = Image.new("RGB",(768,248),"#26363a")
        draw = ImageDraw.Draw(image)
        for i in range(580):
            x,y=rng.randrange(768),rng.randrange(248)
            shade=rng.randrange(28,59)
            draw.line((x,y,min(767,x+rng.randrange(1,14)),y),fill=(shade,shade+7,shade+8))
        draw.rectangle((13,13,754,234),outline="#768989",width=3)
        draw.rectangle((13,13,26,234),fill="#c78a4f")
        draw.text((55,47),heading,font=ImageFont.truetype(f,77),fill="#dae2d8",anchor="lt")
        draw.text((58,158),second,font=ImageFont.truetype(serif,32),fill="#a7cfbf",anchor="lt")
        for x in (40,731):
            for y in (35,211):
                draw.ellipse((x-5,y-5,x+5,y+5),fill="#6a7774",outline="#111e24")
        store(image, OUT / f"{name}_Base.png")
        store(Image.new("RGB",(16,16),(166,31,232)), OUT / f"{name}_Packed.png")
        store(Image.new("RGB",(16,16),(128,128,255)), OUT / f"{name}_Normal.png")


if __name__ == "__main__":
    use_scans()
    signs()
