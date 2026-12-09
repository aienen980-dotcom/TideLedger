"""Convert a small CC0 glTF set to the game's position/normal/UV buffers using Blender."""
import math
from pathlib import Path
import struct
import sys
import bpy
from mathutils import Vector

src=Path(sys.argv[sys.argv.index("--")+1])
dst=Path(__file__).resolve().parents[1]/"assets/meshes"
scans=(
    ("barrel_03","YardDrum",31,1250),
    ("hand_truck","YardDolly",32,2200),
    ("worn_metal_rack","YardRack",33,1700),
    ("concrete_road_barrier_02","YardBarrier",34,2100),
    ("wooden_crate_02","YardCrate",35,1550),
)
for name,game_name,material,budget in scans:
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    bpy.ops.import_scene.gltf(filepath=str(src/name/f"{name}.gltf"))
    meshes=[obj for obj in bpy.context.scene.objects if obj.type=="MESH"]
    assert meshes
    points=[obj.matrix_world@Vector(c) for obj in meshes for c in obj.bound_box]
    low=Vector(tuple(min(p[i] for p in points) for i in range(3)))
    high=Vector(tuple(max(p[i] for p in points) for i in range(3)))
    origin=Vector(((low.x+high.x)*.5,(low.y+high.y)*.5,low.z))
    face_count=sum(len(obj.data.polygons) for obj in meshes)
    ratio=min(1.0,budget/max(1,face_count))
    for obj in meshes:
        if ratio<1:
            mod=obj.modifiers.new("Mobile mesh","DECIMATE")
            mod.ratio=ratio
            mod.use_collapse_triangulate=True
    bpy.context.view_layer.update()
    graph=bpy.context.evaluated_depsgraph_get()
    values=[]
    for obj in meshes:
        evaluated=obj.evaluated_get(graph)
        geom=evaluated.to_mesh()
        geom.calc_loop_triangles()
        uv=geom.uv_layers.active
        normals=obj.matrix_world.to_3x3().inverted().transposed()
        for tri in geom.loop_triangles:
            for i in tri.loops:
                p=obj.matrix_world@geom.vertices[geom.loops[i].vertex_index].co-origin
                n=(normals@geom.corner_normals[i].vector).normalized()
                t=uv.data[i].uv if uv else (0,0)
                values.extend((*p,*n,t[0],1-t[1]))
        evaluated.to_mesh_clear()
    assert values and len(values)//24<=budget+12 and all(math.isfinite(x) for x in values)
    with (dst/f"{game_name}.mesh").open("wb") as f:
        f.write(struct.pack("<III",1,material,len(values)//8))
        f.write(struct.pack(f"<{len(values)}f",*values))
    print("MESH",game_name,len(values)//24,"tris",tuple(round(x,2) for x in high-low),flush=True)
