#!/usr/bin/env python3
"""Validate TideLedger .mesh assets and report renderer-facing statistics."""
import struct, sys, math
from pathlib import Path

def material_count():
    sources = Path(__file__).resolve().parents[1] / "app/java/com/tideledger/mobile"
    renderer = (sources / "TideRenderer.java").read_text()
    return len(renderer.split("String[] MATERIAL={", 1)[1].split("};", 1)[0].split(","))


def check(path, material_limit):
    b = path.read_bytes()
    off = 0
    parts = struct.unpack_from('<i', b, off)[0]; off += 4
    if parts <= 0 or parts > 64: raise SystemExit(f"{path.name}: bad part count {parts}")
    total = 0; mats = []
    mn = [1e30] * 3; mx = [-1e30] * 3
    for _ in range(parts):
        mat = struct.unpack_from('<i', b, off)[0]; off += 4
        pts = struct.unpack_from('<i', b, off)[0]; off += 4
        if not (0 <= mat < material_limit): raise SystemExit(f"{path.name}: material {mat} out of range")
        if pts <= 0 or pts % 3: raise SystemExit(f"{path.name}: invalid triangle vertex count")
        mats.append(mat); total += pts
        for _ in range(pts):
            vertex = struct.unpack_from('<8f', b, off); off += 32
            if not all(math.isfinite(v) for v in vertex): raise SystemExit(f"{path.name}: non-finite vertex")
            if 31 <= mat <= 35 and not all(0 <= uv <= 1 for uv in vertex[6:8]):
                raise SystemExit(f"{path.name}: photo atlas UV outside clamp range")
            for i, v in enumerate(vertex[:3]):
                mn[i] = min(mn[i], v); mx[i] = max(mx[i], v)
    if off != len(b): raise SystemExit(f"{path.name}: trailing bytes {len(b)-off}")
    return parts, total, mats, mn, mx


def mesh_tables():
    root = Path(__file__).resolve().parents[1]
    renderer = (root / "app/java/com/tideledger/mobile/TideRenderer.java").read_text()
    java = renderer.split("String[] ASSET={", 1)[1].split("};", 1)[0]
    names = [x.strip().strip('"') for x in java.split(",") if x.strip()]
    header = (root / "native/raid.hpp").read_text()
    block = header.split("Meshes{", 1)[1].split("};", 1)[0]
    native = [x.strip().strip('"') for x in block.split(",") if x.strip()]
    if len(names) != len(native):
        raise SystemExit(f"ASSET/Meshes length mismatch: Java {len(names)}, native {len(native)}")
    if names != native:
        for i,(a,b) in enumerate(zip(names,native)):
            if a != b: raise SystemExit(f"ASSET/Meshes order mismatch at {i}: {a} != {b}")
    for name in names:
        if not (root / "assets/meshes" / f"{name}.mesh").is_file():
            raise SystemExit(f"missing mesh asset: {name}.mesh")
    print(f"OK   Java ASSET and native Meshes agree ({len(names)} entries)")

try:
    mesh_tables()
except IndexError as e:
    raise SystemExit(f"cannot parse ASSET/Meshes tables: {e}")

root = Path(__file__).resolve().parents[1] / "assets/meshes"
bad = 0
total_verts = 0
material_limit = material_count()
for path in sorted(root.glob("*.mesh")):
    try:
        parts, verts, mats, mn, mx = check(path, material_limit)
    except (SystemExit, struct.error) as e:
        print(f"FAIL {e}"); bad += 1; continue
    total_verts += verts
    print(f"OK   {path.name:24s} parts={parts} verts={verts:5d} tris={verts//3:5d} "
          f"materials={mats} bbox=({mn[0]:.1f},{mn[1]:.1f},{mn[2]:.1f})..({mx[0]:.1f},{mx[1]:.1f},{mx[2]:.1f})")
print(f"--- {len(list(root.glob('*.mesh')))} meshes, {total_verts} vertices total, failures={bad}")
sys.exit(1 if bad else 0)
