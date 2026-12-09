#!/usr/bin/env python3
"""Build Workbench.mesh: a real frame table instead of three scaled boxes.

Units are metres, origin at the floor centre; top surface at z=0.89.
Run from TideLedgerAndroid so the output lands in assets/meshes.
"""
from pathlib import Path
import struct

OUT = Path("assets/meshes/Workbench.mesh")
groups = {}


def box(material, cx, cy, cz, sx, sy, sz):
    verts = groups.setdefault(material, [])
    x0, x1 = cx - sx / 2, cx + sx / 2
    y0, y1 = cy - sy / 2, cy + sy / 2
    z0, z1 = cz - sz / 2, cz + sz / 2
    faces = [
        ((0, 0, 1), [(x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]),
        ((0, 0, -1), [(x0, y1, z0), (x1, y1, z0), (x1, y0, z0), (x0, y0, z0)]),
        ((1, 0, 0), [(x1, y0, z1), (x1, y1, z1), (x1, y1, z0), (x1, y0, z0)]),
        ((-1, 0, 0), [(x0, y1, z1), (x0, y0, z1), (x0, y0, z0), (x0, y1, z0)]),
        ((0, 1, 0), [(x0, y1, z1), (x1, y1, z1), (x1, y1, z0), (x0, y1, z0)]),
        ((0, -1, 0), [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)]),
    ]
    for normal, quad in faces:
        for p, uv in zip((quad[0], quad[1], quad[2], quad[0], quad[2], quad[3]),
                         ((0, 0), (1, 0), (1, 1), (0, 0), (1, 1), (0, 1))):
            verts.append((*p, *normal, *uv))


# Top plate and its steel edge band (section 0 material is replaced by the prop call).
box(3, 0, 0, 0.86, 3.00, 0.95, 0.06)
for y in (-0.475, 0.475):
    box(5, 0, y, 0.86, 3.03, 0.035, 0.065)
for x in (-1.4925, 1.4925):
    box(5, x, 0, 0.86, 0.035, 0.92, 0.065)

# Under-top frame and four legs.
for y in (-0.36, 0.36):
    box(5, 0, y, 0.785, 2.86, 0.06, 0.06)
for x in (-1.40, 1.40):
    box(5, x, 0, 0.785, 0.06, 0.80, 0.06)
for x in (-1.40, 1.40):
    for y in (-0.36, 0.36):
        box(5, x, y, 0.40, 0.07, 0.07, 0.80)

# Lower rails, shelf and rubber/steel feet.
for y in (-0.36, 0.36):
    box(5, 0, y, 0.18, 2.84, 0.05, 0.05)
for x in (-1.40, 1.40):
    box(5, x, 0, 0.18, 0.05, 0.78, 0.05)
box(5, 0, 0, 0.205, 2.76, 0.78, 0.035)
for x in (-1.40, 1.40):
    for y in (-0.36, 0.36):
        box(2, x, y, 0.025, 0.105, 0.105, 0.05)

# A small under-top tool rail reads as a workbench rather than a box table.
box(5, 0, 0.335, 0.68, 2.55, 0.025, 0.025)
for x in (-0.85, 0.0, 0.85):
    box(5, x, 0.335, 0.655, 0.035, 0.035, 0.06)

with OUT.open("wb") as fh:
    fh.write(struct.pack("<i", len(groups)))
    for material, verts in groups.items():
        fh.write(struct.pack("<ii", material, len(verts)))
        for v in verts:
            fh.write(struct.pack("<8f", *v))
print(OUT, OUT.stat().st_size, len(groups))
