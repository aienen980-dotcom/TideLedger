#!/usr/bin/env python3
"""Apply the 0.22.0 post pipeline to real V41 in-engine frames.

The source is the delivered V40/V41 comparison sheet (right column), which was
rendered by the same GLES world shaders on a host. Feeding those frames through
the new composite/final shaders gives a much more representative before/after
than the synthetic test scene. This is a grading preview, not a device capture.
"""
from pathlib import Path
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

import postcheck
from postcheck import Gl, compile_program, load

HERE = Path(__file__).resolve().parent
OUT = HERE / "out"
SHEET = Path("/root/workspace/TideLedger/TideLedger-0.20.5-V40-V41-Comparison.jpg")
ROWS = {
    "plant-yard": (812, 203, 1592, 623),
    "rail-street": (812, 689, 1592, 1109),
    "basin-pipe": (812, 1661, 1592, 2081),
    "basin-wall": (812, 2147, 1592, 2567),
}


def font(size):
    try:
        return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", size)
    except Exception:
        return None


def upload(glx, linear):
    height, width, _ = linear.shape
    texture = glx.texture(0x881A, 0x1908, 0x140B, width, height)      # RGBA16F
    glx.bind_texture(0x0DE1, texture)
    data = np.ascontiguousarray(linear, dtype=np.float16)
    glx.tex_image(0x0DE1, 0, 0x881A, width, height, 0, 0x1908, 0x140B,
                  data.ctypes.data_as(postcheck.c_void_p))
    glx.bind_texture(0x0DE1, 0)
    return texture


def grade(glx, programs, linear, preset_after=True):
    from postcheck import c_float, c_void_p
    height, width, _ = linear.shape
    bright, blur, composite, final_pass = programs
    half_w, half_h = max(1, width // 2), max(1, height // 2)
    scene = upload(glx, linear)
    black = glx.texture(0x8058, 0x1908, 0x1401, 1, 1)
    bloom_a = glx.texture(0x8058, 0x1908, 0x1401, half_w, half_h)
    bloom_b = glx.texture(0x8058, 0x1908, 0x1401, half_w, half_h)
    bloom_a_fbo = glx.framebuffer(bloom_a)
    bloom_b_fbo = glx.framebuffer(bloom_b)
    ldr = glx.texture(0x8058, 0x1908, 0x1401, width, height)
    ldr_fbo = glx.framebuffer(ldr)
    final = glx.texture(0x8058, 0x1908, 0x1401, width, height)
    final_fbo = glx.framebuffer(final)
    glx.disable(0x0B71)
    glx.disable(0x0BE2)

    if preset_after:
        glx.bind_framebuffer(0x8D40, bloom_a_fbo)
        glx.viewport(0, 0, half_w, half_h)
        glx.use_program(bright)
        glx.bind(bright, 0, scene, "uScene")
        glx.uniform_2f(glx.uniform(bright, "uTexel"), 1.0 / width, 1.0 / height)
        glx.uniform_1f(glx.uniform(bright, "uThreshold"), 0.72)
        glx.uniform_1f(glx.uniform(bright, "uKnee"), 0.35)
        glx.draw()
        glx.bind_framebuffer(0x8D40, bloom_b_fbo)
        glx.use_program(blur)
        glx.bind(blur, 0, bloom_a, "uSource")
        glx.uniform_2f(glx.uniform(blur, "uDirection"), 1.0 / half_w, 0.0)
        glx.draw()
        glx.bind_framebuffer(0x8D40, bloom_a_fbo)
        glx.bind(blur, 0, bloom_b, "uSource")
        glx.uniform_2f(glx.uniform(blur, "uDirection"), 0.0, 1.0 / half_h)
        glx.draw()

    glx.bind_framebuffer(0x8D40, ldr_fbo)
    glx.viewport(0, 0, width, height)
    glx.use_program(composite)
    glx.bind(composite, 0, scene, "uScene")
    glx.bind(composite, 1, bloom_a if preset_after else black, "uBloom")
    glx.bind(composite, 2, black, "uDepth")
    glx.uniform_2f(glx.uniform(composite, "uTexel"), 1.0 / width, 1.0 / height)
    glx.uniform_2f(glx.uniform(composite, "uSunScreen"), -1.0, -1.0)
    glx.uniform_1f(glx.uniform(composite, "uBloomStrength"), 0.85 if preset_after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uVignette"), 0.24 if preset_after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uGrain"), 0.012 if preset_after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uTime"), 3.0)
    glx.uniform_1f(glx.uniform(composite, "uAO"), 0.0)
    glx.uniform_1f(glx.uniform(composite, "uGodRay"), 0.0)
    glx.uniform_1f(glx.uniform(composite, "uSat"), 0.80 if preset_after else 1.0)
    glx.uniform_1f(glx.uniform(composite, "uContrast"), 1.16 if preset_after else 1.0)
    glx.uniform_1f(glx.uniform(composite, "uCool"), 0.62 if preset_after else 0.0)
    glx.uniform_1f(glx.uniform(composite, "uLevel"), 0.86 if preset_after else 1.0)
    glx.draw()

    glx.bind_framebuffer(0x8D40, final_fbo)
    glx.use_program(final_pass)
    glx.bind(final_pass, 0, ldr, "uLdr")
    glx.uniform_2f(glx.uniform(final_pass, "uTexel"), 1.0 / width, 1.0 / height)
    glx.uniform_1f(glx.uniform(final_pass, "uSharpen"), 0.18 if preset_after else 0.0)
    glx.uniform_1f(glx.uniform(final_pass, "uChroma"), 0.0018 if preset_after else 0.0)
    glx.draw()
    glx.finish()
    return glx.read_rgb(final_fbo, width, height)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    if not SHEET.is_file():
        print("missing V40/V41 comparison sheet", SHEET, file=sys.stderr)
        return 2
    glx = Gl()
    print("GLES", glx.get_string(0x1F02).decode())
    vertex = load("post.vert")
    bright = compile_program(vertex, load("bright.frag"), "bright")
    blur = compile_program(vertex, load("blur.frag"), "blur")
    composite = compile_program(vertex, load("composite.frag"), "composite")
    final_pass = compile_program(vertex, load("final.frag"), "final")
    programs = (bright, blur, composite, final_pass)

    sheet = Image.open(SHEET).convert("RGB")
    report = []
    for name, box in ROWS.items():
        original = sheet.crop(box)
        width, height = original.size
        rgb = np.asarray(original, dtype=np.float32) / 255.0
        linear = np.empty((height, width, 4), dtype=np.float32)
        linear[:, :, :3] = np.power(rgb, 2.2)
        linear[:, :, 3] = 1.0
        linear = np.flipud(linear).copy()   # GL textures start from the bottom row
        # 0.22 print level is applied in the composite shader (uLevel).
        graded = grade(glx, programs, linear)
        graded_image = Image.frombytes("RGBA", (width, height), graded).convert("RGB")
        panel = Image.new("RGB", (width * 2 + 24, height + 58), (8, 13, 17))
        panel.paste(original, (8, 46))
        panel.paste(graded_image, (width + 16, 46))
        draw = ImageDraw.Draw(panel)
        draw.text((10, 12), "V41 in-engine render  ·  BEFORE", fill=(150, 168, 168), font=font(20))
        draw.text((width + 18, 12), "0.22 look  ·  AFTER (grade preview)", fill=(120, 212, 190), font=font(20))
        path = OUT / f"frame-{name}-compare.png"
        panel.save(path)
        before = original.convert("RGB")
        report.append(f"{name}: {path.name}")
        print("PASS", path)

    (OUT / "frame-grade.txt").write_text("\n".join(report) + "\n", encoding="utf-8")
    print("images in", OUT)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
