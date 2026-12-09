"""Offline preview of an engine .mesh using the real material textures.

Usage:
  blender -b -P tools/preview_mesh.py -- --mesh assets/meshes/ScotsPineA.mesh \
      --out /tmp/tree_preview --views 4

Renders EEVEE stills so mesh + material mapping can be checked before
installing an APK. Material index -> texture name follows the game's
TideRenderer.MATERIAL table.
"""
import bpy
import os
import struct
import sys
import math

MATERIAL = ["Ground", "Concrete", "Teal", "Oxide", "Cargo", "Hardware", "Weapon",
            "Fabric", "Medical", "Stripe", "Water", "Signal", "ColdSignal", "YardMark",
            "PumpMark", "FreightMark", "Silt", "Shale", "SaltGrass", "GuardTwill",
            "SalvageCanvas", "TreadSteel", "Ballast", "BayLabel", "FirCanopy",
            "RailAsphalt", "RailConcrete", "RailSheet", "RailVerge", "RailBrick",
            "RailFloor", "YardDrum", "YardDolly", "YardRack", "YardBarrier",
            "YardCrate", "RailSign", "RailFoliage"]

ASSETS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "assets")


def parse_args():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    opts = {"mesh": None, "out": "/tmp/preview", "views": "4", "radius": "0"}
    i = 0
    while i < len(argv):
        key = argv[i].lstrip("-")
        if key in opts and i + 1 < len(argv):
            opts[key] = argv[i + 1]
            i += 2
        else:
            i += 1
    if not opts["mesh"]:
        print("ERR need --mesh")
        sys.exit(1)
    return opts


def read_mesh(path):
    data = open(path, "rb").read()
    off = 0
    n = struct.unpack_from("<I", data, off)[0]
    off += 4
    groups = []
    for _ in range(n):
        mat, verts = struct.unpack_from("<II", data, off)
        off += 8
        floats = struct.unpack_from("<%df" % (verts * 8), data, off)
        off += verts * 32
        groups.append((mat, floats))
    return groups


def build_mesh(groups, radius_scale):
    verts = []
    faces = []
    mat_verts = []
    for mat, floats in groups:
        base = len(verts)
        count = len(floats) // 8
        for i in range(count):
            x, y, z, nx, ny, nz, u, v = floats[i * 8:(i + 1) * 8]
            verts.append((x * radius_scale, y * radius_scale, z * radius_scale))
        for i in range(0, count, 3):
            faces.append((base + i, base + i + 1, base + i + 2, mat))
    return verts, faces


def make_material(idx, cache):
    name = MATERIAL[idx]
    if name in cache:
        return cache[name]
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    bsdf = nt.nodes.new("ShaderNodeBsdfPrincipled")
    nt.links.new(bsdf.outputs[0], out.inputs[0])
    base = os.path.join(ASSETS, "tex", name + "_Base.png")
    if os.path.exists(base):
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(base)
        nt.links.new(tex.outputs[0], bsdf.inputs["Base Color"])
    packed = os.path.join(ASSETS, "tex", name + "_Packed.png")
    if os.path.exists(packed):
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(packed)
        sep = nt.nodes.new("ShaderNodeSeparateRGB")
        nt.links.new(tex.outputs[0], sep.inputs[0])
        nt.links.new(sep.outputs[0], bsdf.inputs["Roughness"])
        nt.links.new(sep.outputs[1], bsdf.inputs["Metallic"])
    cache[name] = mat
    return mat


def setup_scene():
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = 900
    scene.render.resolution_y = 1200
    scene.render.film_transparent = False
    world = bpy.data.worlds.new("W")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes["Background"]
    bg.inputs[0].default_value = (0.42, 0.47, 0.52, 1)  # overcast grey-blue
    bg.inputs[1].default_value = 1.1
    sun = bpy.data.objects.new("Sun", bpy.data.lights.new("Sun", "SUN"))
    sun.data.energy = 2.2
    sun.data.angle = math.radians(25)  # soft overcast shadow
    sun.rotation_euler = (math.radians(52), 0, math.radians(35))
    scene.collection.objects.link(sun)
    return scene


def main():
    opts = parse_args()
    groups = read_mesh(opts["mesh"])
    verts, faces = build_mesh(groups, 1.0)
    mats = {}
    for _, _, _, mi in faces:
        if mi not in mats:
            mats[mi] = len(mats)
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete()
    me = bpy.data.meshes.new("Mesh")
    me.from_pydata([v for v in verts], [], [f[:3] for f in faces])
    me.update()
    obj = bpy.data.objects.new("Mesh", me)
    bpy.context.collection.objects.link(obj)
    cache = {}
    slot_of = {}
    for mi in sorted(mats):
        m = make_material(mi, cache)
        obj.data.materials.append(m)
        slot_of[mi] = len(obj.data.materials) - 1
    for poly, (_, _, _, mi) in zip(me.polygons, faces):
        poly.material_index = slot_of[mi]
    # smooth shading for organic assets
    for poly in me.polygons:
        poly.use_smooth = True
    scene = setup_scene()
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    # bounds & ground
    xs = [v[0] for v in verts]
    ys = [v[1] for v in verts]
    zs = [v[2] for v in verts]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
    H = max(zs) - min(zs)
    S = max(max(xs) - min(xs), max(ys) - min(ys))
    bpy.ops.mesh.primitive_plane_add(size=S * 3, location=(cx, cy, min(zs) - 0.01))
    ground = bpy.context.object
    gm = bpy.data.materials.new("Ground")
    gm.use_nodes = True
    gm.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.16, 0.14, 0.11, 1)
    gm.node_tree.nodes["Principled BSDF"].inputs["Roughness"].default_value = 1.0
    ground.data.materials.append(gm)
    # camera aimed with a track-to constraint (reliable headless framing)
    cam = bpy.data.objects.new("Cam", bpy.data.cameras.new("Cam"))
    scene.collection.objects.link(cam)
    scene.camera = cam
    cam.data.lens = 50
    target = bpy.data.objects.new("Target", None)
    scene.collection.objects.link(target)
    target.location = (cx, cy, min(zs) + H * 0.48)
    con = cam.constraints.new(type="TRACK_TO")
    con.target = target
    con.track_axis = "TRACK_NEGATIVE_Z"
    con.up_axis = "UP_Y"
    dist = max(S, H) * 1.25
    views = int(opts["views"])
    out = opts["out"]
    os.makedirs(out, exist_ok=True)
    for i in range(views):
        ang = math.radians(25 + i * (300 / max(views - 1, 1)))
        zt = min(zs) + H * (0.55 if views > 1 else 0.5)
        cam.location = (cx + math.cos(ang) * dist, cy + math.sin(ang) * dist, zt)
        scene.render.filepath = os.path.join(out, "view_%d.png" % i)
        bpy.ops.render.render(write_still=True)
        print("RENDERED", scene.render.filepath)
    print("BOUNDS", round(max(xs) - min(xs), 2), round(max(ys) - min(ys), 2), round(H, 2))
    print("MATS", {MATERIAL[k]: v for k, v in mats.items()})
    print("TRIS", len(faces))


main()
