"""Bake two orthographic foliage views from Poly Haven's Fir Tree 01 (variant C)."""
from pathlib import Path
import math
import sys
import bpy
from mathutils import Vector

args=sys.argv[sys.argv.index("--")+1:]
source=Path(args[0]).resolve()
output=Path(args[1]).resolve()
output.mkdir(parents=True,exist_ok=True)
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=str(source))
mesh=[o for o in bpy.context.scene.objects if o.type=="MESH"]
selected=[o for o in mesh if "fir_tree_01_c" in o.name]
if selected:
    for o in mesh:
        if o not in selected:
            bpy.data.objects.remove(o,do_unlink=True)
    mesh=selected
assert mesh
points=[o.matrix_world@Vector(p) for o in mesh for p in o.bound_box]
low=Vector(tuple(min(p[i] for p in points) for i in range(3)))
high=Vector(tuple(max(p[i] for p in points) for i in range(3)))
center=(low+high)*.5
extent=max(high-low)*1.074
for m in {m for o in mesh for m in o.data.materials if m and m.node_tree}:
    nodes=m.node_tree.nodes
    bs=next((n for n in nodes if n.type=="BSDF_PRINCIPLED"),None)
    surface=next((n for n in nodes if n.type=="OUTPUT_MATERIAL"),None)
    if bs and surface:
        emission=nodes.new("ShaderNodeEmission")
        base=bs.inputs["Base Color"]
        emission.inputs["Color"].default_value=base.default_value
        if base.links:
            m.node_tree.links.new(base.links[0].from_socket,emission.inputs["Color"])
        m.node_tree.links.new(emission.outputs[0],surface.inputs["Surface"])
camera=bpy.data.objects.new("Foliage card camera",bpy.data.cameras.new("Ortho"))
bpy.context.collection.objects.link(camera)
scene=bpy.context.scene
scene.camera=camera
camera.data.type="ORTHO"
camera.data.ortho_scale=extent
camera.data.clip_end=extent*6
scene.render.engine="CYCLES"
scene.cycles.device="CPU"
scene.cycles.samples=4
scene.cycles.use_denoising=False
scene.render.resolution_percentage=100
scene.render.resolution_x=scene.render.resolution_y=512
scene.render.film_transparent=True
scene.render.image_settings.file_format="PNG"
scene.render.image_settings.color_mode="RGBA"
scene.view_settings.view_transform="Standard"
for i,side in enumerate(((0,-1,0),(1,0,0))):
    camera.location=center+Vector(side)*extent*2
    camera.rotation_euler=(center-camera.location).to_track_quat("-Z","Y").to_euler()
    scene.render.filepath=str(output/f"RailFir-{i}.png")
    bpy.ops.render.render(write_still=True)
print("Foliage bounds",tuple(round(x,2) for x in high-low),flush=True)
