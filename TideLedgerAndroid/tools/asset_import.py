"""TideLedger 资产接入工具：GLB/glTF -> 原生 .mesh（多材质组，兼容 TideRenderer.readMesh）。

用法（Blender 4.x 背景模式）:
  blender -b -P asset_import.py -- --glb <源文件> --name <资源名> --budget 800 \
      [--materials 5,4,21] [--out <meshes 目录>] [--probe]

输出格式（与 Java readMesh 一致, little endian）:
  u32 group_count
  每组: u32 material, u32 vertices(3 的倍数), vertices*8 个 f32 (px,py,pz, nx,ny,nz, u,1-v)
"""
import json
import math
import struct
import sys
from pathlib import Path

import bpy
from mathutils import Vector

MATERIAL_COUNT = 38


def parse_args() -> dict:
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    opts = {"glb": None, "name": None, "budget": 800, "materials": None,
            "out": None, "probe": False, "uv-mode": ""}
    i = 0
    while i < len(argv):
        key = argv[i].lstrip("-")
        if key == "probe":
            opts["probe"] = True
            i += 1
            continue
        opts[key] = argv[i + 1]
        i += 2
    opts["budget"] = int(opts["budget"])
    if opts["materials"]:
        opts["materials"] = [int(v) for v in str(opts["materials"]).split(",") if v.strip()]
    return opts


def fail(msg: str) -> None:
    print(f"ERR {msg}", flush=True)
    sys.exit(1)


def stats_of_objects(objects) -> dict:
    tris = 0
    materials = []
    for obj in objects:
        obj.data.calc_loop_triangles()
        tris += len(obj.data.loop_triangles)
        for slot in obj.material_slots:
            if slot.material and slot.material.name not in materials:
                materials.append(slot.material.name)
    return {"tris": tris, "materials": materials}


def main() -> None:
    opts = parse_args()
    if not opts["glb"] or not opts["name"]:
        fail("需要 --glb 与 --name")

    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    bpy.ops.import_scene.gltf(filepath=str(opts["glb"]))
    meshes = [o for o in bpy.context.scene.objects if o.type == "MESH"]
    if not meshes:
        fail("导入后没有网格对象")

    info = stats_of_objects(meshes)
    if opts["probe"]:
        print("PROBE " + json.dumps(info, ensure_ascii=False), flush=True)
        return

    budget = opts["budget"]
    if info["tris"] > budget:
        ratio = budget / info["tris"]
        for obj in meshes:
            mod = obj.modifiers.new("Mobile mesh", "DECIMATE")
            mod.ratio = ratio
            mod.use_collapse_triangulate = True
        bpy.context.view_layer.update()
        meshes = [o for o in bpy.context.scene.objects if o.type == "MESH"]

    # 原点 = 合并包围盒底部中心
    points = [o.matrix_world @ Vector(c) for o in meshes for c in o.bound_box]
    low = Vector(tuple(min(p[i] for p in points) for i in range(3)))
    high = Vector(tuple(max(p[i] for p in points) for i in range(3)))
    origin = Vector(((low.x + high.x) * 0.5, (low.y + high.y) * 0.5, low.z))

    engine_materials = opts["materials"] or [5, 4, 21, 20]
    if len(engine_materials) < len(info["materials"]):
        engine_materials = (engine_materials * ((len(info["materials"]) // len(engine_materials)) + 1))[:len(info["materials"])]

    graph = bpy.context.evaluated_depsgraph_get()
    groups = []  # [(material, [floats])]
    for obj in meshes:
        evaluated = obj.evaluated_get(graph)
        geom = evaluated.to_mesh()
        geom.calc_loop_triangles()
        geom.calc_normals_split()  # to_mesh() 副本不复制 corner_normals，需要显式计算
        uv = geom.uv_layers.active
        normals = obj.matrix_world.to_3x3().inverted().transposed()
        slot = 0
        offset = 0
        mat_index = engine_materials[0] if len(engine_materials) == 1 else 5
        if obj.material_slots and obj.material_slots[0].material:
            try:
                slot = info["materials"].index(obj.material_slots[0].material.name)
            except ValueError:
                slot = 0
            mat_index = min(engine_materials[slot], MATERIAL_COUNT - 1)
        raw = []
        for tri in geom.loop_triangles:
            for i in tri.loops:
                p = obj.matrix_world @ geom.vertices[geom.loops[i].vertex_index].co - origin
                n = (normals @ geom.corner_normals[i].vector).normalized()
                t = uv.data[i].uv if uv else (0.0, 0.0)
                raw.append((p, n, t))
        evaluated.to_mesh_clear()
        # 源网格常带退化 UV（全 0 或单点）——低模树没有展开。--uv-mode cyl 用圆柱展开
        # 覆盖：u = 环绕角，v = 高度，让树皮/针叶贴图在锥面上产生纹理变化。
        if raw and opts.get("uv-mode") == "cyl":
            us = [r[2][0] for r in raw]
            vs = [r[2][1] for r in raw]
            if max(us) - min(us) < 0.01 and max(vs) - min(vs) < 0.01:
                zmin = min(r[0].z for r in raw)
                zmax = max(r[0].z for r in raw)
                span = max(zmax - zmin, 1e-6)
                raw = [(p, n, (math.atan2(p.y, p.x) / (2 * math.pi) + 0.5, (p.z - zmin) / span))
                       for p, n, _ in raw]
        values = []
        for p, n, t in raw:
            values.extend((*p, *n, t[0], 1 - t[1]))
        if not values:
            continue
        if values and len(values) % 24 != 0:
            fail(f"顶点数据非 3 的倍数: {obj.name}")
        groups.append((mat_index, values))

    if not groups:
        fail("没有可导出的几何")

    total_tris = sum(len(v) // 24 for _, v in groups)
    if total_tris > budget * 1.05:
        fail(f"减面后仍超预算: {total_tris} > {budget}")

    if opts["out"]:
        out_dir = Path(opts["out"])
    else:
        out_dir = Path(__file__).resolve().parents[1] / "assets/meshes"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_path = out_dir / f"{opts['name']}.mesh"
    with out_path.open("wb") as f:
        f.write(struct.pack("<I", len(groups)))
        for material, values in groups:
            f.write(struct.pack("<II", material, len(values) // 8))
            f.write(struct.pack(f"<{len(values)}f", *values))

    report = {
        "name": opts["name"],
        "source": str(opts["glb"]),
        "file": str(out_path),
        "bytes": out_path.stat().st_size,
        "groups": [{"material": m, "tris": len(v) // 24} for m, v in groups],
        "tris": total_tris,
        "budget": budget,
        "sizeMeters": [round(high[i] - low[i], 3) for i in range(3)],
        "origin": [round(origin.x, 3), round(origin.y, 3), round(origin.z, 3)],
        "materialMap": {info["materials"][i]: engine_materials[i] for i in range(len(info["materials"]))},
        "allFinite": all(math.isfinite(x) for _, v in groups for x in v),
    }
    print("STATS " + json.dumps(report, ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
