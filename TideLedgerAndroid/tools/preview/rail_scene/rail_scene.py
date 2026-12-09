#!/usr/bin/env python3
"""Host renderer for the real rail-yard scene.

This is a visual verification tool, not part of the APK.  It consumes the
scene exported from the native Station (layout + terrain + dressing), the real
.mesh and PBR assets, and the real game shaders, then runs the same shadow,
sky, world, rain and post passes the Android renderer uses.  It is deliberately
faithful for static scenery; HUD, viewmodel, props driven by the snapshot and
AI are omitted.

Usage:
  python3 rail_scene.py --root <TideLedgerAndroid root> --scene <scene.bin> \
      --out <png> [--camera 0|1|2] [--storm .2] [--dark .05] [--time 12]
"""
from ctypes import (CDLL, POINTER, byref, c_char_p, c_float, c_int, c_uint,
                    c_ubyte, c_void_p, create_string_buffer)
from pathlib import Path
import argparse
import math
import os
import struct
import sys

import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "post"))
import postcheck
from postcheck import Gl, compile_program, bind

MATERIAL = ["Ground","Concrete","Teal","Oxide","Cargo","Hardware","Weapon","Fabric","Medical",
            "Stripe","Water","Signal","ColdSignal","YardMark","PumpMark","FreightMark","Silt",
            "Shale","SaltGrass","GuardTwill","SalvageCanvas","TreadSteel","Ballast","BayLabel",
            "FirCanopy","RailAsphalt","RailConcrete","RailSheet","RailVerge","RailBrick",
            "RailFloor","YardDrum","YardDolly","YardRack","YardBarrier","YardCrate","RailSign",
            "RailFoliage"]
MATERIAL_INDEX = {name: i for i, name in enumerate(MATERIAL)}
ASSET = ["Cube","Carbine","Bolt","Magazine","Optic","Suppressor","Grip","Sleeve","Medpack",
         "Muzzle","Operator","Helmet","Arm","Leg","Container","Crate","Duffel","Pump","Cabinet",
         "Skid","YardSign","PumpSign","FreightSign","RailYardDressing","ShaleOutcrop",
         "SaltGrass","Windbreak","StationGuardKit","WreckSalvagerKit","BayShutter","PipeSpool",
         "WorkLamp","BayBadge","SalvageHood","YardDrum","YardDolly","YardRack","YardBarrier",
         "YardCrate","RailSign","RailFence","RailFir","Tire"]
WORLD_UV = {0,1,2,3,5,9,17,21,22,25,26,27,28,29,30}
NEUTRAL = np.array([1.0, 1.0, 1.0], dtype=np.float32)

# Camera presets: (x, y, z, yaw, pitch).  The first is the game's own rail-map
# preview camera; the others were chosen to show the service street and the
# workshop portal from eye height.
CAMERAS = {
    0: (-77.0, -52.7, 1.73, 0.29, 0.018),
    1: (-64.6, -52.2, 1.70, 0.88, 0.012),
    2: (-30.0, -51.0, 1.68, 0.24, 0.008),
    3: (-76.0, -56.2, 1.72, 0.42, 0.010),
}


class Glx(Gl):
    def __init__(self):
        super().__init__()
        self.gen_buffers = bind(self.x, "glGenBuffers", None, c_int, POINTER(c_uint))
        self.bind_buffer = bind(self.x, "glBindBuffer", None, c_uint, c_uint)
        self.buffer_data = bind(self.x, "glBufferData", None, c_uint, c_int, c_void_p, c_uint)
        self.enable_attrib = bind(self.x, "glEnableVertexAttribArray", None, c_uint)
        self.attrib_pointer = bind(self.x, "glVertexAttribPointer", None, c_uint, c_int, c_uint,
                                   c_ubyte, c_int, c_void_p)
        self.uniform_3f = bind(self.x, "glUniform3f", None, c_int, c_float, c_float, c_float)
        self.uniform_matrix = bind(self.x, "glUniformMatrix4fv", None, c_int, c_int, c_ubyte, c_void_p)
        self.generate_mipmap = bind(self.x, "glGenerateMipmap", None, c_uint)
        self.blend_func = bind(self.x, "glBlendFunc", None, c_uint, c_uint)
        self.depth_mask = bind(self.x, "glDepthMask", None, c_ubyte)
        self.draw_buffers = bind(self.x, "glDrawBuffers", None, c_int, POINTER(c_uint))
        self.delete_textures = bind(self.x, "glDeleteTextures", None, c_int, POINTER(c_uint))
        self.read_buffer = bind(self.x, "glReadBuffer", None, c_uint)

    def make_vbo(self, data):
        data = np.ascontiguousarray(data, dtype=np.float32)
        vbo = c_uint()
        self.gen_buffers(1, byref(vbo))
        self.bind_buffer(0x8892, vbo.value)
        self.buffer_data(0x8892, data.nbytes, data.ctypes.data_as(c_void_p), 0x88E4)
        self.bind_buffer(0x8892, 0)
        return vbo.value, data.size // 8

    def upload_image(self, image, wrap_repeat=True):
        image = image.convert("RGBA")
        w, h = image.size
        data = np.ascontiguousarray(np.asarray(image, dtype=np.uint8))
        tex = c_uint()
        self.gen_textures(1, byref(tex))
        self.bind_texture(0x0DE1, tex.value)
        self.tex_image(0x0DE1, 0, 0x8058, w, h, 0, 0x1908, 0x1401,
                       data.ctypes.data_as(c_void_p))
        self.tex_param(0x0DE1, 0x2801, 0x2703)
        self.tex_param(0x0DE1, 0x2800, 0x2601)
        wrap = 0x812F if not wrap_repeat else 0x2901
        self.tex_param(0x0DE1, 0x2802, wrap)
        self.tex_param(0x0DE1, 0x2803, wrap)
        self.generate_mipmap(0x0DE1)
        self.bind_texture(0x0DE1, 0)
        return tex.value

    def upload_solid(self, rgba=(255, 255, 255, 255), size=2):
        data = np.zeros((size, size, 4), dtype=np.uint8)
        data[:, :] = rgba
        tex = c_uint()
        self.gen_textures(1, byref(tex))
        self.bind_texture(0x0DE1, tex.value)
        self.tex_image(0x0DE1, 0, 0x8058, size, size, 0, 0x1908, 0x1401,
                       np.ascontiguousarray(data).ctypes.data_as(c_void_p))
        self.tex_param(0x0DE1, 0x2801, 0x2601)
        self.tex_param(0x0DE1, 0x2800, 0x2601)
        self.tex_param(0x0DE1, 0x2802, 0x812F)
        self.tex_param(0x0DE1, 0x2803, 0x812F)
        self.bind_texture(0x0DE1, 0)
        return tex.value

    def bind_tex(self, unit, texture):
        self.active_texture(0x84C0 + unit)
        self.bind_texture(0x0DE1, texture)

    def matrix(self, location, value):
        value = np.ascontiguousarray(value.T, dtype=np.float32)  # column-major
        self.uniform_matrix(location, 1, 0, value.ctypes.data_as(c_void_p))


def rotation_z(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]], dtype=np.float64)


def rotation_y(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]], dtype=np.float64)


def transform(pos, size, yaw, pitch):
    m = np.eye(4)
    m[:3, :3] = rotation_z(yaw) @ rotation_y(-pitch) @ np.diag(size)
    m[:3, 3] = pos
    normal = rotation_z(yaw) @ rotation_y(-pitch) @ np.diag([1 / s for s in size])
    return m, normal


def cube_vertices():
    faces = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]
    tris = [0, 1, 2, 0, 2, 3]
    out = []
    for face in faces:
        for k in tris:
            u = 1.0 if k in (1, 2) else 0.0
            v = 1.0 if k >= 2 else 0.0
            a, b = u - .5, v - .5
            x = face[0] * .5 if face[0] else a
            y = face[1] * .5 if face[1] else (a if face[0] else b)
            z = face[2] * .5 if face[2] else b
            out += [x, y, z, face[0], face[1], face[2], u, v]
    return np.asarray(out, dtype=np.float32)


def read_mesh(path):
    data = path.read_bytes()
    count = struct.unpack_from("<i", data, 0)[0]
    offset = 4
    groups = []
    for _ in range(count):
        material, verts = struct.unpack_from("<ii", data, offset)
        offset += 8
        floats = np.frombuffer(data, dtype=np.float32, count=verts * 8, offset=offset).copy()
        offset += verts * 8 * 4
        groups.append((material, floats.reshape(-1, 8)))
    return groups


def read_scene(path):
    data = path.read_bytes()
    offset = 0
    magic, = struct.unpack_from("<I", data, offset); offset += 4
    if magic != 0x544C5253:
        raise RuntimeError("bad scene magic")
    map_id, = struct.unpack_from("<i", data, offset); offset += 4
    shapes_count, = struct.unpack_from("<i", data, offset); offset += 4
    shapes = []
    for _ in range(shapes_count):
        vals = struct.unpack_from("<10f", data, offset); offset += 40
        shapes.append(vals)
    terrain_count, = struct.unpack_from("<i", data, offset); offset += 4
    terrain = np.frombuffer(data, dtype=np.float32, count=terrain_count, offset=offset).copy(); offset += terrain_count * 4
    batches_count, = struct.unpack_from("<i", data, offset); offset += 4
    batches = []
    for _ in range(batches_count):
        material, count = struct.unpack_from("<ii", data, offset); offset += 8
        vals = np.frombuffer(data, dtype=np.float32, count=count, offset=offset).copy(); offset += count * 4
        batches.append((material, vals.reshape(-1, 8)))
    return map_id, shapes, terrain.reshape(-1, 8), batches


def bake(root, map_id, shapes, terrain, batches):
    cube_path = root / "assets/meshes/Cube.mesh"
    models = [read_mesh(cube_path) if cube_path.exists() else [(5, cube_vertices().reshape(-1, 8))]]
    for name in ASSET[1:]:
        models.append(read_mesh(root / "assets" / "meshes" / f"{name}.mesh"))
    buckets = {i: [] for i in range(len(MATERIAL))}
    buckets[16].append(terrain)
    for shape in shapes:
        x, y, z, sx, sy, sz, yaw, pitch, material, mesh = shape
        material = int(material)
        mesh = int(mesh)
        m, normal = transform((x, y, z), (sx, sy, sz), yaw, pitch)
        model = models[mesh]
        for gi, (source_material, verts) in enumerate(model):
            use_material = material if gi == 0 else source_material
            p = verts[:, :3].astype(np.float64)
            n = verts[:, 3:6].astype(np.float64)
            shaped = (m[:3, :3] @ p.T).T + m[:3, 3]
            normals = (normal @ n.T).T
            normals /= np.maximum(np.linalg.norm(normals, axis=1, keepdims=True), 1e-9)
            out = np.empty((len(verts), 8), dtype=np.float32)
            out[:, :3] = shaped
            out[:, 3:6] = normals
            out[:, 6:] = verts[:, 6:]
            buckets[use_material].append(out)
    for material, verts in batches:
        buckets[material].append(verts)
    if map_id == 1:
        for material, verts in models[23]:
            keep = np.maximum(verts[:, 0], np.maximum(verts[8::3, 0] if False else verts[:, 0], verts[:, 0])) < 87
            # Java filters whole triangles by the x of all three vertices.
            tri = verts.reshape(-1, 3, 8)
            mask = np.max(tri[:, :, 0], axis=1) < 87
            if mask.any():
                buckets[material].append(tri[mask].reshape(-1, 8))
    result = {}
    for material, arrays in buckets.items():
        if arrays:
            result[material] = np.concatenate(arrays, axis=0)
    return result


def look_at(eye, center, up=(0, 0, 1)):
    eye = np.asarray(eye, dtype=np.float64)
    center = np.asarray(center, dtype=np.float64)
    forward = center - eye
    forward /= np.linalg.norm(forward)
    right = np.cross(forward, np.asarray(up, dtype=np.float64))
    right /= np.linalg.norm(right)
    true_up = np.cross(right, forward)
    m = np.eye(4)
    m[0, :3], m[1, :3], m[2, :3] = right, true_up, -forward
    m[0, 3], m[1, 3], m[2, 3] = -right.dot(eye), -true_up.dot(eye), forward.dot(eye)
    return m


def perspective(fovy, aspect, near, far):
    f = 1.0 / math.tan(math.radians(fovy) * .5)
    m = np.zeros((4, 4))
    m[0, 0] = f / aspect
    m[1, 1] = f
    m[2, 2] = (far + near) / (near - far)
    m[2, 3] = 2 * far * near / (near - far)
    m[3, 2] = -1
    return m


def ortho(left, right, bottom, top, near, far):
    m = np.eye(4)
    m[0, 0] = 2 / (right - left)
    m[1, 1] = 2 / (top - bottom)
    m[2, 2] = -2 / (far - near)
    m[0, 3] = -(right + left) / (right - left)
    m[1, 3] = -(top + bottom) / (top - bottom)
    m[2, 3] = -(far + near) / (far - near)
    return m


class SceneView:
    def __init__(self, glx, root, baked, width, height):
        self.glx = glx
        self.width, self.height = width, height
        self.shaders = {name: (root / "assets/shaders" / name).read_text() for name in
                        ["world.vert","world.frag","sky.vert","sky.frag","shadow.vert","shadow.frag",
                         "rain.vert","rain.frag","post.vert","bright.frag","blur.frag","composite.frag",
                         "final.frag"]}
        self.world = compile_program(self.shaders["world.vert"], self.shaders["world.frag"], "world")
        self.sky = compile_program(self.shaders["sky.vert"], self.shaders["sky.frag"], "sky")
        self.depth = compile_program(self.shaders["shadow.vert"], self.shaders["shadow.frag"], "shadow")
        self.rain = compile_program(self.shaders["rain.vert"], self.shaders["rain.frag"], "rain")
        self.bright = compile_program(self.shaders["post.vert"], self.shaders["bright.frag"], "bright")
        self.blur = compile_program(self.shaders["post.vert"], self.shaders["blur.frag"], "blur")
        self.composite = compile_program(self.shaders["post.vert"], self.shaders["composite.frag"], "composite")
        self.final = compile_program(self.shaders["post.vert"], self.shaders["final.frag"], "final")

        self.textures = {}
        for i, name in enumerate(MATERIAL):
            if 10 <= i <= 12:
                continue
            layers = []
            for layer in ("Base", "Packed", "Normal"):
                path = root / "assets/tex" / f"{name}_{layer}.png"
                layers.append(glx.upload_image(Image.open(path), wrap_repeat=not ((13 <= i <= 15) or i == 23 or i >= 31)))
            self.textures[i] = layers
        self.dummy = glx.upload_solid()
        self.depth_tex = glx.upload_solid((255, 255, 255, 255), 1)
        self.photo_sky = glx.upload_image(Image.open(root / "assets/tex/RailSky.png"), wrap_repeat=True)
        self.detail_tex = glx.upload_image(Image.open(root / "assets/tex/Detail_Normal.png"), wrap_repeat=True)
        self.vbos = {}
        for material, verts in baked.items():
            self.vbos[material] = glx.make_vbo(verts)

        self.scene_color = glx.texture(0x881A, 0x1908, 0x140B, width, height)
        self.scene_depth = glx.depth_texture(width, height)
        self.scene_fbo = glx.framebuffer(self.scene_color, self.scene_depth)
        if not self.scene_fbo:
            self.scene_color = glx.texture(0x8058, 0x1908, 0x1401, width, height)
            self.scene_fbo = glx.framebuffer(self.scene_color, self.scene_depth)
            self.hdr = False
        else:
            self.hdr = True
        self.ldr_tex = glx.texture(0x8058, 0x1908, 0x1401, width, height)
        self.ldr_fbo = glx.framebuffer(self.ldr_tex, None)
        self.bloom_w, self.bloom_h = max(1, width // 2), max(1, height // 2)
        self.bloom_a = glx.texture(0x8058, 0x1908, 0x1401, self.bloom_w, self.bloom_h)
        self.bloom_fbo_a = glx.framebuffer(self.bloom_a, None)
        self.bloom_b = glx.texture(0x8058, 0x1908, 0x1401, self.bloom_w, self.bloom_h)
        self.bloom_fbo_b = glx.framebuffer(self.bloom_b, None)
        self.final_tex = glx.texture(0x8058, 0x1908, 0x1401, width, height)
        self.final_fbo = glx.framebuffer(self.final_tex, None)
        if not all([self.scene_fbo, self.ldr_fbo, self.bloom_fbo_a, self.bloom_fbo_b, self.final_fbo]):
            raise RuntimeError("incomplete scene framebuffer")
        self.shadow_size = 1536
        self.shadow_tex = glx.depth_texture(self.shadow_size, self.shadow_size)
        self.shadow_fbo = glx.framebuffer(0, self.shadow_tex)
        if not self.shadow_fbo:
            raise RuntimeError("incomplete shadow framebuffer")
        glx.bind_framebuffer(0x8D40, self.shadow_fbo)
        none = (c_uint * 1)(0)
        glx.draw_buffers(1, none)
        glx.read_buffer(0)
        glx.bind_framebuffer(0x8D40, 0)
        self.last_material = -1
        self.sun = np.array([-.39, -.46, .795], dtype=np.float64)

    def bind_material(self, material):
        glx = self.glx
        for slot in range(3):
            glx.bind_tex(slot, self.textures.get(material, [self.dummy] * 3)[slot] if material in self.textures else self.dummy)
        if material in (11, 12):
            glx.bind_tex(0, self.dummy)
        loc = lambda name: glx.uniform(self.world, name)
        glx.uniform_1i(loc("uMaterial"), material)
        glx.uniform_3f(loc("uTint"), *NEUTRAL)
        glx.uniform_1f(loc("uTexture"), 0 if material in (10, 11, 12) else 1)
        glx.uniform_1f(loc("uEmission"), 1.85 if material in (11, 12) else 0)
        glx.uniform_1f(loc("uRough"), .25 if material == 10 else .51)
        glx.uniform_1f(loc("uMetal"), .23 if material == 10 else .06)
        glx.uniform_1f(loc("uWorldUV"), 1 if material in WORLD_UV else 0)
        glx.uniform_1f(loc("uVegetation"), 1 if material in (18, 24, 37) else 0)

    def render(self, camera, storm, dark, time, rain, shadows=True):
        glx = self.glx
        x, y, z, yaw, pitch = camera
        cy, sy = math.cos(yaw), math.sin(yaw)
        cp, sp = math.cos(pitch), math.sin(pitch)
        forward = np.array([cy * cp, sy * cp, sp])
        eye = np.array([x, y, z])
        view = look_at(eye, eye + forward)
        projection = perspective(63, self.width / self.height, .045, 360)
        vp = projection @ view
        inverse = np.linalg.inv(vp)

        # Shadow camera: follow the same local sun volume as the game.
        focus = eye + forward * 8
        span = 34
        texel = 2 * span / self.shadow_size
        fx = round(focus[0] / texel) * texel
        fy = round(focus[1] / texel) * texel
        fz = focus[2]
        light_view = look_at((fx - 42.9, fy - 50.6, fz + 87.45), (fx, fy, fz))
        light = ortho(-span, span, -span, span, 1, 231) @ light_view

        # Shadow pass
        if shadows:
            glx.bind_framebuffer(0x8D40, self.shadow_fbo)
            glx.viewport(0, 0, self.shadow_size, self.shadow_size)
            glx.enable(0x0B71)
            glx.clear(0x100)
            glx.use_program(self.depth)
            glx.matrix(glx.uniform(self.depth, "uSun"), light)
            glx.matrix(glx.uniform(self.depth, "uModel"), np.eye(4))
            for material, (vbo, count) in self.vbos.items():
                if not ((material < 10 or material >= 16) and material != 18 and material != 23 and material != 37):
                    continue
                if material == 24:
                    continue
                glx.bind_buffer(0x8892, vbo)
                glx.enable_attrib(0)
                glx.attrib_pointer(0, 3, 0x1406, 0, 32, c_void_p(0))
                glx.draw_arrays(0x0004, 0, count)
        glx.bind_framebuffer(0x8D40, self.scene_fbo)
        glx.viewport(0, 0, self.width, self.height)
        glx.clear(0x4000 | 0x100)

        # Sky
        glx.disable(0x0B71)
        glx.use_program(self.sky)
        glx.bind_tex(0, self.photo_sky)
        glx.uniform_1i(glx.uniform(self.sky, "uPhotoSky"), 0)
        glx.matrix(glx.uniform(self.sky, "uInverse"), inverse)
        glx.uniform_3f(glx.uniform(self.sky, "uEye"), *eye)
        for name, value in (("uStorm", storm), ("uDark", dark), ("uTime", time), ("uExposure", 1.0),
                            ("uHdr", 1.0)):
            glx.uniform_1f(glx.uniform(self.sky, name), float(value))
        glx.uniform_1i(glx.uniform(self.sky, "uMap"), 1)
        glx.draw_arrays(0x0004, 0, 3)
        glx.enable(0x0B71)

        # World
        glx.use_program(self.world)
        glx.matrix(glx.uniform(self.world, "uViewProjection"), vp)
        glx.matrix(glx.uniform(self.world, "uSunMatrix"), light)
        glx.matrix(glx.uniform(self.world, "uModel"), np.eye(4))
        glx.uniform_3f(glx.uniform(self.world, "uEye"), *eye)
        for name, value in (("uStorm", storm), ("uDark", dark), ("uViewModel", 0), ("uTime", time),
                            ("uShadows", 1 if shadows else 0), ("uShadowTexel", 1 / self.shadow_size), ("uDetail", 1.0), ("uDetailLayer", 1.0),
                            ("uExposure", 1.0), ("uHdr", 1.0), ("uSoftShadow", 1.0), ("uFlashGain", 0.0),
                            ("uActor", 0.0), ("uFacilityOn", 0.0), ("uWind", .55 + storm * 1.15)):
            glx.uniform_1f(glx.uniform(self.world, name), float(value))
        glx.uniform_3f(glx.uniform(self.world, "uTint"), 1.0, 1.0, 1.0)
        glx.uniform_3f(glx.uniform(self.world, "uFlashPos"), 0, 0, 0)
        glx.uniform_3f(glx.uniform(self.world, "uFlashColor"), 0, 0, 0)
        glx.uniform_3f(glx.uniform(self.world, "uFacility"), -64, -39, 0)
        glx.uniform_3f(glx.uniform(self.world, "uRelay"), -40, -30, 0)
        glx.uniform_3f(glx.uniform(self.world, "uSurvey"), -30, 20, 0)
        glx.uniform_1i(glx.uniform(self.world, "uMap"), 1)
        glx.bind_tex(3, self.shadow_tex)
        glx.uniform_1i(glx.uniform(self.world, "uDepth"), 3)
        glx.bind_tex(10, self.photo_sky)
        glx.uniform_1i(glx.uniform(self.world, "uPhotoSky"), 10)
        glx.bind_tex(12, self.detail_tex)
        glx.uniform_1i(glx.uniform(self.world, "uDetailTex"), 12)
        glx.uniform_1i(glx.uniform(self.world, "uColor"), 0)
        glx.uniform_1i(glx.uniform(self.world, "uMask"), 1)
        glx.uniform_1i(glx.uniform(self.world, "uBump"), 2)
        glx.uniform_1i(glx.uniform(self.world, "uAsphalt"), 4)
        glx.uniform_1i(glx.uniform(self.world, "uAsphaltMask"), 5)
        glx.uniform_1i(glx.uniform(self.world, "uAsphaltBump"), 6)
        glx.uniform_1i(glx.uniform(self.world, "uSoil"), 7)
        glx.uniform_1i(glx.uniform(self.world, "uSoilMask"), 8)
        glx.uniform_1i(glx.uniform(self.world, "uSoilBump"), 9)
        # Terrain layers: pavement material 25 on the rail map, soil 16.
        for slot in range(3):
            glx.bind_tex(4 + slot, self.textures[25][slot])
            glx.bind_tex(7 + slot, self.textures[16][slot])
        for material in sorted(self.vbos):
            vbo, count = self.vbos[material]
            self.bind_material(material)
            glx.bind_buffer(0x8892, vbo)
            glx.enable_attrib(0)
            glx.attrib_pointer(0, 3, 0x1406, 0, 32, c_void_p(0))
            glx.enable_attrib(1)
            glx.attrib_pointer(1, 3, 0x1406, 0, 32, c_void_p(12))
            glx.enable_attrib(2)
            glx.attrib_pointer(2, 2, 0x1406, 0, 32, c_void_p(24))
            glx.draw_arrays(0x0004, 0, count)

        if rain:
            glx.disable(0x0B71)
            glx.enable(0x0BE2)
            glx.blend_func(0x0302, 0x0303)
            glx.use_program(self.rain)
            glx.uniform_1f(glx.uniform(self.rain, "uStorm"), storm)
            glx.uniform_1f(glx.uniform(self.rain, "uTime"), time)
            glx.uniform_1f(glx.uniform(self.rain, "uAspect"), self.width / self.height)
            glx.draw_arrays(0x0004, 0, 3)
            glx.disable(0x0BE2)
            glx.enable(0x0B71)

        # Post chain
        glx.disable(0x0B71)
        glx.disable(0x0BE2)
        threshold = .84
        glx.bind_framebuffer(0x8D40, self.bloom_fbo_a)
        glx.viewport(0, 0, self.bloom_w, self.bloom_h)
        glx.use_program(self.bright)
        glx.bind_tex(0, self.scene_color)
        glx.uniform_1i(glx.uniform(self.bright, "uScene"), 0)
        glx.uniform_2f(glx.uniform(self.bright, "uTexel"), 1 / self.width, 1 / self.height)
        glx.uniform_1f(glx.uniform(self.bright, "uThreshold"), threshold)
        glx.uniform_1f(glx.uniform(self.bright, "uKnee"), threshold * .5 + .10)
        glx.draw_arrays(0x0004, 0, 3)
        glx.use_program(self.blur)
        glx.uniform_1i(glx.uniform(self.blur, "uSource"), 0)
        glx.bind_framebuffer(0x8D40, self.bloom_fbo_b)
        glx.bind_tex(0, self.bloom_a)
        glx.uniform_2f(glx.uniform(self.blur, "uDirection"), 1 / self.bloom_w, 0)
        glx.draw_arrays(0x0004, 0, 3)
        glx.bind_framebuffer(0x8D40, self.bloom_fbo_a)
        glx.bind_tex(0, self.bloom_b)
        glx.uniform_2f(glx.uniform(self.blur, "uDirection"), 0, 1 / self.bloom_h)
        glx.draw_arrays(0x0004, 0, 3)

        glx.bind_framebuffer(0x8D40, self.ldr_fbo)
        glx.viewport(0, 0, self.width, self.height)
        glx.use_program(self.composite)
        glx.bind_tex(0, self.scene_color); glx.uniform_1i(glx.uniform(self.composite, "uScene"), 0)
        glx.bind_tex(1, self.bloom_a); glx.uniform_1i(glx.uniform(self.composite, "uBloom"), 1)
        glx.bind_tex(2, self.scene_depth); glx.uniform_1i(glx.uniform(self.composite, "uDepth"), 2)
        glx.uniform_2f(glx.uniform(self.composite, "uTexel"), 1 / self.width, 1 / self.height)
        sun_ndc = vp @ np.array([*(eye + self.sun * 900), 1.0])
        if sun_ndc[3] > .001:
            sx, sy = sun_ndc[0] / sun_ndc[3] * .5 + .5, sun_ndc[1] / sun_ndc[3] * .5 + .5
        else:
            sx = sy = -1
        glx.uniform_2f(glx.uniform(self.composite, "uSunScreen"), sx, sy)
        for name, value in (("uBloomStrength", 1.05), ("uVignette", .28), ("uGrain", .016),
                            ("uTime", time), ("uAO", .8), ("uGodRay", .8), ("uSat", .76),
                            ("uContrast", 1.20), ("uCool", .72), ("uLevel", .82)):
            glx.uniform_1f(glx.uniform(self.composite, name), float(value))
        glx.draw_arrays(0x0004, 0, 3)

        glx.bind_framebuffer(0x8D40, self.final_fbo)
        glx.use_program(self.final)
        glx.bind_tex(0, self.ldr_tex); glx.uniform_1i(glx.uniform(self.final, "uLdr"), 0)
        glx.uniform_2f(glx.uniform(self.final, "uTexel"), 1 / self.width, 1 / self.height)
        glx.uniform_1f(glx.uniform(self.final, "uSharpen"), .28)
        glx.uniform_1f(glx.uniform(self.final, "uChroma"), .0026)
        glx.draw_arrays(0x0004, 0, 3)
        glx.finish()
        pixels = glx.read_rgb(self.final_fbo, self.width, self.height)
        return Image.frombytes("RGBA", (self.width, self.height), pixels).convert("RGB")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", required=True, help="TideLedgerAndroid directory")
    parser.add_argument("--scene", required=True, help="scene.bin from rail_export")
    parser.add_argument("--out", required=True)
    parser.add_argument("--camera", type=int, default=0)
    parser.add_argument("--storm", type=float, default=.18)
    parser.add_argument("--dark", type=float, default=.05)
    parser.add_argument("--time", type=float, default=12.0)
    parser.add_argument("--width", type=int, default=1280)
    parser.add_argument("--height", type=int, default=720)
    parser.add_argument("--rain", action="store_true")
    parser.add_argument("--no-shadow", action="store_true")
    args = parser.parse_args()
    root = Path(args.root).resolve()
    map_id, shapes, terrain, batches = read_scene(Path(args.scene))
    baked = bake(root, map_id, shapes, terrain, batches)
    print("scene", map_id, "materials", len(baked), "vertices", sum(len(v) for v in baked.values()))
    glx = Glx()
    print("GLES", glx.get_string(0x1F02).decode())
    scene = SceneView(glx, root, baked, args.width, args.height)
    image = scene.render(CAMERAS[args.camera], args.storm, args.dark, args.time, args.rain, not args.no_shadow)
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    image.save(out)
    # Reject an empty render early: the sky alone still gives a gradient, but a
    # nearly black frame means the FBO/geometry path broke.
    arr = np.asarray(image, dtype=np.float32)
    print("mean", arr.mean(), "max", arr.max(), "out", out)
    if arr.mean() < 2.0:
        raise SystemExit("near-black render")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
