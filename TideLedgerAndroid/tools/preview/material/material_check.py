#!/usr/bin/env python3
"""Side-by-side render of the 0.22 and 0.23 world material shaders.

Uses the real world.vert/world.frag with actual PBR textures on a small test set
(concrete wall, wet asphalt floor, painted steel panel) so the wet reflections,
rain ripples, oil patches and rust runoff can be reviewed without a device.
This tool is not part of the APK.
"""
from pathlib import Path
from zipfile import ZipFile
import ctypes
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "post"))
import postcheck
from postcheck import Gl, compile_program

PROJECT = HERE.parents[2]                    # TideLedgerAndroid
ASSETS = PROJECT / "assets"
OUT = HERE / "out"
WIDTH, HEIGHT = 960, 540
OLD_SOURCE = Path("/sdcard/Download/DSH-Go/TideLedger-0.22.0-Source.zip")
OLD_MEMBER = "TideLedgerAndroid/assets/shaders/world.frag"


class Glx(Gl):
    def __init__(self):
        super().__init__()
        x = self.x
        from ctypes import c_int, c_uint, c_void_p
        self.gen_buffers = postcheck.bind(x, "glGenBuffers", None, c_int, ctypes.POINTER(c_uint))
        self.bind_buffer = postcheck.bind(x, "glBindBuffer", None, c_uint, c_uint)
        self.buffer_data = postcheck.bind(x, "glBufferData", None, c_uint, ctypes.c_ssize_t, c_void_p, c_uint)
        self.enable_attrib = postcheck.bind(x, "glEnableVertexAttribArray", None, c_uint)
        self.attrib_pointer = postcheck.bind(x, "glVertexAttribPointer", None, c_uint, c_int, c_uint, ctypes.c_ubyte, c_int, c_void_p)
        self.uniform_3f = postcheck.bind(x, "glUniform3f", None, c_int, ctypes.c_float, ctypes.c_float, ctypes.c_float)
        self.uniform_matrix = postcheck.bind(x, "glUniformMatrix4fv", None, c_int, c_int, ctypes.c_ubyte, c_void_p)
        self.generate_mipmap = postcheck.bind(x, "glGenerateMipmap", None, c_uint)
        self.clear_color_ = postcheck.bind(x, "glClearColor", None, ctypes.c_float, ctypes.c_float, ctypes.c_float, ctypes.c_float)
        self.get_error = postcheck.bind(x, "glGetError", ctypes.c_uint)

    def upload_png(self, path):
        image = Image.open(path).convert("RGBA")
        width, height = image.size
        data = np.ascontiguousarray(np.asarray(image, dtype=np.uint8))
        texture = ctypes.c_uint()
        self.gen_textures(1, ctypes.byref(texture))
        self.bind_texture(0x0DE1, texture.value)
        self.tex_image(0x0DE1, 0, 0x8058, width, height, 0, 0x1908, 0x1401,
                       data.ctypes.data_as(ctypes.c_void_p))
        self.tex_param(0x0DE1, 0x2801, 0x2703)
        self.tex_param(0x0DE1, 0x2800, 0x2601)
        self.tex_param(0x0DE1, 0x2802, 0x812F)
        self.tex_param(0x0DE1, 0x2803, 0x812F)
        self.generate_mipmap(0x0DE1)
        self.bind_texture(0x0DE1, 0)
        return texture.value

    def upload_rgba(self, width, height, pixels):
        texture = ctypes.c_uint()
        self.gen_textures(1, ctypes.byref(texture))
        self.bind_texture(0x0DE1, texture.value)
        self.tex_image(0x0DE1, 0, 0x8058, width, height, 0, 0x1908, 0x1401,
                       pixels.ctypes.data_as(ctypes.c_void_p))
        self.tex_param(0x0DE1, 0x2801, 0x2601)
        self.tex_param(0x0DE1, 0x2800, 0x2601)
        self.tex_param(0x0DE1, 0x2802, 0x812F)
        self.tex_param(0x0DE1, 0x2803, 0x812F)
        self.bind_texture(0x0DE1, 0)
        return texture.value


def look_at(eye, center, up=(0, 0, 1)):
    eye = np.asarray(eye, dtype=np.float64)
    center = np.asarray(center, dtype=np.float64)
    forward = center - eye
    forward /= np.linalg.norm(forward)
    right = np.cross(forward, np.asarray(up, dtype=np.float64))
    right /= np.linalg.norm(right)
    true_up = np.cross(right, forward)
    m = np.eye(4)
    m[0, :3] = right
    m[1, :3] = true_up
    m[2, :3] = -forward
    m[0, 3] = -right.dot(eye)
    m[1, 3] = -true_up.dot(eye)
    m[2, 3] = forward.dot(eye)
    return m


def perspective(fovy_deg, aspect, near, far):
    f = 1.0 / np.tan(np.radians(fovy_deg) * 0.5)
    m = np.zeros((4, 4))
    m[0, 0] = f / aspect
    m[1, 1] = f
    m[2, 2] = (far + near) / (near - far)
    m[2, 3] = (2 * far * near) / (near - far)
    m[3, 2] = -1.0
    return m


def world_matrix(x, y, z):
    m = np.eye(4)
    m[:3, 3] = (x, y, z)
    return m


def quad(vertices, normal):
    """Two triangles; each vertex is (x,y,z, nx,ny,nz, u,v)."""
    return vertices


def build_scene():
    nx, ny, nz = 0.0, -1.0, 0.0       # wall faces the camera (-y)
    floor_n = (0.0, 0.0, 1.0)
    data = []

    def add_tri(a, b, c, n):
        for p in (a, b, c):
            data.extend([p[0], p[1], p[2], n[0], n[1], n[2], p[0] * .3, p[1] * .3])

    # Floor (in front of the camera only, so no triangle crosses the near plane)
    p = [(-13, -3, 0), (13, -3, 0), (13, 11, 0), (-13, 11, 0)]
    add_tri(p[0], p[1], p[2], floor_n)
    add_tri(p[0], p[2], p[3], floor_n)
    floor_count = len(data) // 8

    # Concrete wall (faces -y)
    p = [(-13, 8, 0), (13, 8, 0), (13, 8, 6), (-13, 8, 6)]
    add_tri(p[0], p[1], p[2], (0, -1, 0))
    add_tri(p[0], p[2], p[3], (0, -1, 0))
    wall_count = len(data) // 8 - floor_count

    # Painted steel panel slightly in front of the wall (rust streaks)
    p = [(-8, 7.96, .2), (2, 7.96, .2), (2, 7.96, 4.6), (-8, 7.96, 4.6)]
    add_tri(p[0], p[1], p[2], (0, -1, 0))
    add_tri(p[0], p[2], p[3], (0, -1, 0))
    metal_count = len(data) // 8 - floor_count - wall_count
    return np.asarray(data, dtype=np.float32), [floor_count, wall_count, metal_count]


def upload_geometry(glx, vertices):
    stride = 8 * 4
    vbo = ctypes.c_uint()
    glx.gen_buffers(1, ctypes.byref(vbo))
    glx.bind_buffer(0x8892, vbo.value)
    glx.buffer_data(0x8892, vertices.nbytes, vertices.ctypes.data_as(ctypes.c_void_p), 0x88E4)
    for slot, size, offset in ((0, 3, 0), (1, 3, 12), (2, 2, 24)):
        glx.enable_attrib(slot)
        glx.attrib_pointer(slot, size, 0x1406, 0, stride, ctypes.c_void_p(offset))
    return vbo.value


def render(glx, program, uniforms, vbo, ranges, textures, fbo):
    glx.bind_framebuffer(0x8D40, fbo)
    glx.viewport(0, 0, WIDTH, HEIGHT)
    glx.enable(0x0B71)
    glx.clear_color(0.035, 0.048, 0.056, 1.0)
    glx.clear(0x100 | 0x4000)
    glx.use_program(program)
    vp = np.ascontiguousarray(uniforms["vp"].T, dtype=np.float32)
    glx.uniform_matrix(glx.uniform(program, "uViewProjection"), 1, 0,
                       vp.ctypes.data_as(ctypes.c_void_p))
    identity = np.eye(4, dtype=np.float32).T
    glx.uniform_matrix(glx.uniform(program, "uSunMatrix"), 1, 0,
                       identity.ctypes.data_as(ctypes.c_void_p))
    glx.uniform_matrix(glx.uniform(program, "uModel"), 1, 0,
                       identity.ctypes.data_as(ctypes.c_void_p))
    glx.uniform_3f(glx.uniform(program, "uEye"), *uniforms["eye"])
    for name, value in (("uStorm", .9), ("uDark", .2), ("uViewModel", 0.0),
                        ("uTime", 12.0), ("uShadows", 0.0), ("uShadowTexel", 0.0),
                        ("uDetail", 1.0), ("uExposure", 1.0), ("uActor", 0.0),
                        ("uFacilityOn", 0.0), ("uSoftShadow", 1.0), ("uFlashGain", 0.0),
                        ("uTexture", 1.0), ("uEmission", 0.0), ("uRough", .51),
                        ("uMetal", .06), ("uHdr", 0.0)):
        glx.uniform_1f(glx.uniform(program, name), float(value))
    glx.uniform_1i(glx.uniform(program, "uMap"), 1)
    glx.uniform_3f(glx.uniform(program, "uTint"), 1.0, 1.0, 1.0)
    for name, point in (("uFacility", (-64, -39, 0)), ("uRelay", (-40, -30, 0)),
                        ("uSurvey", (-30, 20, 0))):
        glx.uniform_3f(glx.uniform(program, name), *point)
    # sampler units
    for name, unit in (("uColor", 0), ("uMask", 1), ("uBump", 2), ("uDepth", 3),
                       ("uAsphalt", 4), ("uAsphaltMask", 5), ("uAsphaltBump", 6),
                       ("uSoil", 7), ("uSoilMask", 8), ("uSoilBump", 9)):
        glx.uniform_1i(glx.uniform(program, name), unit)

    # depth dummy
    glx.active_texture(0x84C0 + 3)
    glx.bind_texture(0x0DE1, textures["depth"])
    for unit in range(0, 10):
        if unit == 3:
            continue
        glx.active_texture(0x84C0 + unit)
        glx.bind_texture(0x0DE1, textures["dummy"])

    glx.bind_buffer(0x8892, vbo)
    for start, count, material, world_uv in ranges:
        texture = textures[material]
        for unit in range(3):
            glx.active_texture(0x84C0 + unit)
            glx.bind_texture(0x0DE1, texture[unit])
        glx.uniform_1i(glx.uniform(program, "uMaterial"), material)
        glx.uniform_1f(glx.uniform(program, "uWorldUV"), world_uv)
        glx.uniform_1f(glx.uniform(program, "uRough"), .25 if material == 10 else .51)
        glx.uniform_1f(glx.uniform(program, "uMetal"), .23 if material == 10 else .06)
        glx.draw_arrays(0x0004, start, count)
    glx.finish()
    error = glx.get_error()
    if error:
        print("GL error", error)
    return glx.read_rgb(fbo, WIDTH, HEIGHT)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    if not OLD_SOURCE.is_file():
        print("missing 0.22 source zip for the before shader", file=sys.stderr)
        return 2
    with ZipFile(OLD_SOURCE) as z:
        old_fragment = z.read(OLD_MEMBER).decode()
    new_fragment = (ASSETS / "shaders/world.frag").read_text()
    vertex = (ASSETS / "shaders/world.vert").read_text()

    glx = Glx()
    print("GLES", glx.get_string(0x1F02).decode())
    old_program = compile_program(vertex, old_fragment, "world-0.22")
    new_program = compile_program(vertex, new_fragment, "world-0.23")
    vertices, marks = build_scene()
    vbo = upload_geometry(glx, vertices)
    floor_count, wall_count, metal_count = marks
    ranges = [(0, floor_count, 25, 1.0),
              (floor_count, wall_count, 1, 1.0),
              (floor_count + wall_count, metal_count, 2, 1.0)]
    textures = {
        25: [glx.upload_png(ASSETS / f"tex/RailAsphalt_{layer}.png") for layer in ("Base", "Packed", "Normal")],
        1: [glx.upload_png(ASSETS / f"tex/Concrete_{layer}.png") for layer in ("Base", "Packed", "Normal")],
        2: [glx.upload_png(ASSETS / f"tex/Teal_{layer}.png") for layer in ("Base", "Packed", "Normal")],
    }
    dummy_px = np.zeros((2, 2, 4), dtype=np.uint8)
    dummy_px[:, :, 0] = 120
    dummy_px[:, :, 3] = 255
    textures["dummy"] = glx.upload_rgba(2, 2, dummy_px)
    depth_px = np.zeros((2, 2, 4), dtype=np.uint8)
    depth_px[:, :, 0] = 255
    textures["depth"] = glx.upload_rgba(2, 2, depth_px)

    eye = (2.6, -9.5, 2.2)
    vp = perspective(58, WIDTH / HEIGHT, .06, 120) @ look_at(eye, (0, 3.0, 1.7))
    uniforms = {"vp": vp, "eye": eye}
    color = glx.texture(0x8058, 0x1908, 0x1401, WIDTH, HEIGHT)
    depth = glx.depth_texture(WIDTH, HEIGHT)
    fbo = glx.framebuffer(color, depth)
    if fbo == 0:
        raise RuntimeError("material preview framebuffer incomplete")
    before = render(glx, old_program, uniforms, vbo, ranges, textures, fbo)
    after = render(glx, new_program, uniforms, vbo, ranges, textures, fbo)
    before_image = Image.frombytes("RGBA", (WIDTH, HEIGHT), before).convert("RGB")
    after_image = Image.frombytes("RGBA", (WIDTH, HEIGHT), after).convert("RGB")
    before_image.save(OUT / "materials-before.png")
    after_image.save(OUT / "materials-after.png")
    sheet = Image.new("RGB", (WIDTH * 2 + 24, HEIGHT + 58), (8, 13, 17))
    sheet.paste(before_image, (8, 46))
    sheet.paste(after_image, (WIDTH + 16, 46))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 20)
    except Exception:
        font = None
    draw.text((10, 12), "0.22 world.frag  ·  BEFORE", fill=(150, 168, 168), font=font)
    draw.text((WIDTH + 18, 12), "0.23 world.frag  ·  wet ripples / reflections / oil / rust",
              fill=(120, 212, 190), font=font)
    sheet.save(OUT / "materials-compare.png")
    print("PASS material preview", OUT / "materials-compare.png")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
