"""Render the ORIGINAL Poly Haven fir_tree_01 glTF for comparison with our
converted game mesh. Same camera/lighting as the game-preview renders so the
three images (original / converted / in-game) line up.

Usage: blender -b -P tools/render_original_fir.py -- --gltf <path> --out <dir>
"""
import bpy
import os
import sys
import math
from mathutils import Vector

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
opts = {"gltf": "/root/workspace/TideLedger-0.42.0/art/imports/fir_tree/fir_tree_01_1k.gltf",
        "out": "/tmp/fir_original_preview"}
for i in range(0, len(argv) - 1, 2):
    opts[argv[i].lstrip("-")] = argv[i + 1]

for obj in list(bpy.data.objects):
    bpy.data.objects.remove(obj, do_unlink=True)

bpy.ops.import_scene.gltf(filepath=opts["gltf"])
objs = [o for o in bpy.data.objects if o.type == "MESH"]
print("IMPORTED", len(objs), "meshes")
tris = 0
for o in objs:
    o.data.calc_loop_triangles()
    tris += len(o.data.loop_triangles)
print("ORIGINAL_TRIS", tris)

# bounds
mn = Vector((1e9, 1e9, 1e9))
mx = Vector((-1e9, -1e9, -1e9))
for o in objs:
    for c in o.bound_box:
        w = o.matrix_world @ Vector(c)
        mn = Vector((min(mn.x, w.x), min(mn.y, w.y), min(mn.z, w.z)))
        mx = Vector((max(mx.x, w.x), max(mx.y, w.y), max(mx.z, w.z)))
cx = (mn.x + mx.x) / 2
cy = (mn.y + mx.y) / 2
H = mx.z - mn.z
S = max(mx.x - mn.x, mx.y - mn.y)
print("BOUNDS", round(mx.x - mn.x, 2), round(mx.y - mn.y, 2), round(H, 2))

scene = bpy.context.scene
scene.render.engine = "BLENDER_EEVEE"
scene.render.resolution_x = 900
scene.render.resolution_y = 1200
scene.render.image_settings.file_format = "PNG"
world = bpy.data.worlds.new("W")
scene.world = world
world.use_nodes = True
world.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.58, 0.63, 1)
world.node_tree.nodes["Background"].inputs[1].default_value = 1.0
sun = bpy.data.lights.new("Sun", "SUN")
so = bpy.data.objects.new("Sun", sun)
bpy.context.collection.objects.link(so)
sun.energy = 2.4
so.rotation_euler = (math.radians(40), 0, math.radians(30))
cam = bpy.data.cameras.new("Cam")
co = bpy.data.objects.new("Cam", cam)
bpy.context.collection.objects.link(co)
scene.camera = co
cam.lens = 45
tgt = bpy.data.objects.new("Tgt", None)
bpy.context.collection.objects.link(tgt)
tgt.location = (cx, cy, mn.z + H * 0.45)
con = co.constraints.new("TRACK_TO")
con.target = tgt
con.track_axis = "TRACK_NEGATIVE_Z"
con.up_axis = "UP_Y"
dist = max(S, H) * 22.0 / 15.0
os.makedirs(opts["out"], exist_ok=True)
for i, ang in enumerate((30, 150)):
    a = math.radians(ang)
    co.location = (cx + dist * math.cos(a), cy + dist * math.sin(a), mn.z + H * 0.55)
    scene.render.filepath = os.path.join(opts["out"], "original_%d.png" % i)
    bpy.ops.render.render(write_still=True)
    print("RENDERED", scene.render.filepath)
