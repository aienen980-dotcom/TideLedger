"""Convert the original FBX assets to grouped GLES vertex buffers."""

import struct
from collections import defaultdict
from pathlib import Path

import bpy

root = Path(__file__).resolve().parents[1]
source = root.parent / "TideLedger/RawAssets/Meshes"
destination = root / "assets/meshes"
materials = ["Ground", "Concrete", "Teal", "Oxide", "Cargo", "Hardware", "Weapon",
             "Fabric", "Medical", "Stripe", "Water", "Signal", "ColdSignal"]

for path in sorted(source.glob("*.fbx")):
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    bpy.ops.import_scene.fbx(filepath=str(path))
    groups = defaultdict(list)
    for obj in bpy.context.scene.objects:
        if obj.type != "MESH":
            continue
        data = obj.data
        data.calc_loop_triangles()
        transform = obj.matrix_world
        normal_transform = transform.to_3x3().inverted().transposed()
        uvs = data.uv_layers.active
        for tri in data.loop_triangles:
            slots = data.materials
            label = slots[tri.material_index].name.split(".")[0] if slots else "Hardware"
            material = materials.index(label) if label in materials else 5
            for loop in tri.loops:
                p = transform @ data.vertices[data.loops[loop].vertex_index].co
                n = (normal_transform @ data.corner_normals[loop].vector).normalized()
                uv = uvs.data[loop].uv if uvs else (0, 0)
                groups[material].extend((*p, *n, uv[0], 1 - uv[1]))
    with (destination / (path.stem + ".mesh")).open("wb") as out:
        out.write(struct.pack("<I", len(groups)))
        for material, vertices in groups.items():
            out.write(struct.pack("<II", material, len(vertices) // 8))
            out.write(struct.pack(f"<{len(vertices)}f", *vertices))
    print(path.stem, sum(len(v) // 8 for v in groups.values()))
