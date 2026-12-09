"""Build a high-fidelity fir tree for TideLedger from Poly Haven fir_tree_01 photos.

Structure:
  - trunk: 10-sided tapered cylinder, 15 m tall, bark photo texture
  - canopy: 12 layers x 3 crossed alpha cards, twig photo atlas, cone-shaped

Writes assets/meshes/FirTree01.mesh (engine groups: 38=FirBark trunk, 39=FirTwig canopy)
and renders a preview for inspection.

Engine .mesh layout: u32 group_count, then per group u32 material, u32 vert_count,
then per vertex 8 floats (px,py,pz, nx,ny,nz, u, 1-v).
"""
import bpy
import os
import math
import struct
from mathutils import Vector

ROOT = "/root/workspace/TideLedger-0.42.0/engine/TideLedgerAndroid"
TEX = os.path.join(ROOT, "assets", "tex")
OUT = os.path.join(ROOT, "assets", "meshes", "FirTree01.mesh")
PREVIEW = "/tmp/fir_tree_preview"

MAT_BARK = 38
MAT_TWIG = 39

N = 10
H = 15.0
SEG = 5
LAYERS = 16
CARDS_PER_LAYER = 4


def trunk_verts():
    verts = []
    rings = []
    for t in range(SEG + 1):
        f = t / SEG
        z = H * f
        r = 0.26 * (1.0 - f) + 0.04 * f
        rings.append((z, r))
    for t, (z, r) in enumerate(rings):
        for i in range(N):
            a = 2.0 * math.pi * i / N
            px, py = r * math.cos(a), r * math.sin(a)
            nx, ny = math.cos(a), math.sin(a)
            u = i / N
            v = t / SEG * 4.0
            verts.append((px, py, z, nx, ny, 0.0, u, 1.0 - v))
    for t in range(SEG):
        for i in range(N):
            a = t * N + i
            b = t * N + (i + 1) % N
            c = (t + 1) * N + (i + 1) % N
            d = (t + 1) * N + i
            verts.append(verts[a])
            verts.append(verts[b])
            verts.append(verts[c])
            verts.append(verts[a])
            verts.append(verts[c])
            verts.append(verts[d])
    # triangles were appended as full vertices: rebuild as smooth-shaded triangle soup
    # trunk_verts returns only the triangle vertices (each with its own normal/uv)
    return verts


def build_trunk():
    rings = []
    for t in range(SEG + 1):
        f = t / SEG
        rings.append((H * f, 0.26 * (1.0 - f) + 0.04 * f))
    # base ring vertices for UV/normals
    base = []
    for t, (z, r) in enumerate(rings):
        for i in range(N):
            a = 2.0 * math.pi * i / N
            base.append((r * math.cos(a), r * math.sin(a), z, math.cos(a), math.sin(a), 0.0,
                         i / N, 1.0 - (t / SEG * 4.0)))
    tris = []
    for t in range(SEG):
        for i in range(N):
            a = t * N + i
            b = t * N + (i + 1) % N
            c = (t + 1) * N + (i + 1) % N
            d = (t + 1) * N + i
            tris += [base[a], base[b], base[c], base[a], base[c], base[d]]
    return tris


def build_canopy():
    verts = []
    # twig photo clusters inside the atlas (normalised u,v): keep each card inside one cluster
    # twig photo clusters measured from the alpha coverage grid (u,v): dense needle regions only
    clusters = [(0.45, 0.45), (0.45, 0.35), (0.55, 0.65), (0.75, 0.25), (0.85, 0.75)]
    for L in range(LAYERS):
        f = L / (LAYERS - 1)
        z = 1.8 + f * (14.6 - 1.8)
        rad = 2.8 * (1.0 - f) + 0.40 * f
        cw = rad * 2.6
        ch = 3.7 * (1.0 - f) + 1.6 * f
        for k in range(CARDS_PER_LAYER):
            cu, cv = clusters[(L * CARDS_PER_LAYER + k) % len(clusters)]
            half = 0.052
            u0, v0 = cu - half, max(0.01, cv - half)
            u1, v1 = cu + half, min(0.99, cv + half)
            ang = math.radians(k * 360.0 / CARDS_PER_LAYER + L * 23.0)
            ex = Vector((math.cos(ang), math.sin(ang), 0.0))
            ey = Vector((-math.sin(ang), math.cos(ang), 0.0))
            nx, ny = ey.x, ey.y
            zb = z - ch * 0.45
            zt = zb + ch
            corners = [(-0.5, 0.0), (0.5, 0.0), (0.5, 1.0), (-0.5, 1.0)]
            uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
            quad = []
            for (sx, sz), (uu, vv) in zip(corners, uvs):
                p = ex * (sx * cw) + Vector((0.0, 0.0, zb + sz * (zt - zb)))
                quad.append((p.x, p.y, p.z, nx, ny, 0.0, uu, 1.0 - vv))
            verts += [quad[0], quad[1], quad[2], quad[0], quad[2], quad[3]]
    return verts


def write_mesh(path, groups):
    with open(path, "wb") as f:
        f.write(struct.pack("<I", len(groups)))
        for mat, verts in groups:
            f.write(struct.pack("<II", mat, len(verts)))
            for v in verts:
                f.write(struct.pack("<8f", *v))


def make_material(name, base, normal, packed, alpha=False):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    bsdf.inputs["Roughness"].default_value = 0.85
    if base:
        img = bpy.data.images.load(os.path.join(TEX, base))
        img.pack()
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = img
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
        if alpha:
            nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
            mat.blend_method = "CLIP"
    if normal:
        img = bpy.data.images.load(os.path.join(TEX, normal))
        img.pack()
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = img
        nm = nt.nodes.new("ShaderNodeNormalMap")
        nt.links.new(tex.outputs["Color"], nm.inputs["Color"])
        nt.links.new(nm.outputs["Normal"], bsdf.inputs["Normal"])
    if packed:
        img = bpy.data.images.load(os.path.join(TEX, packed))
        img.pack()
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = img
        # project Packed: R=rough G=metal B=AO
        sep = nt.nodes.new("ShaderNodeSeparateColor")
        nt.links.new(tex.outputs["Color"], sep.inputs["Color"])
        nt.links.new(sep.outputs["Red"], bsdf.inputs["Roughness"])
    return mat


def build_blender_mesh(trunk, canopy):
    me = bpy.data.meshes.new("FirTree01")
    ob = bpy.data.objects.new("FirTree01", me)
    bpy.context.collection.objects.link(ob)
    allv = trunk + canopy
    me.from_pydata([(v[0], v[1], v[2]) for v in allv], [], [(i, i + 1, i + 2) for i in range(0, len(allv), 3)])
    me.update()
    uv = me.uv_layers.new()
    for i, l in enumerate(me.loops):
        vi = l.vertex_index
        uv.data[i].uv = (allv[vi][6], 1.0 - allv[vi][7])
    # material slots: 0 = bark (trunk), 1 = twig (canopy)
    bark = make_material("FirBark", "FirBark_Base.png", "FirBark_Normal.png", "FirBark_Packed.png")
    twig = make_material("FirTwig", "FirTwig_Base.png", "FirTwig_Normal.png", "FirTwig_Packed.png", alpha=True)
    me.materials.append(bark)
    me.materials.append(twig)
    # assign material indices per polygon
    n_trunk_tris = len(trunk) // 3
    for p in me.polygons:
        p.material_index = 0 if p.index < n_trunk_tris else 1
        p.use_smooth = True
    return ob


def main():
    os.makedirs(PREVIEW, exist_ok=True)
    trunk = build_trunk()
    canopy = build_canopy()
    write_mesh(OUT, [(MAT_BARK, trunk), (MAT_TWIG, canopy)])
    print("MESH", OUT, os.path.getsize(OUT), "bytes, trunk verts", len(trunk), "canopy verts", len(canopy))

    for obj in list(bpy.data.objects):
        bpy.data.objects.remove(obj, do_unlink=True)
    ob = build_blender_mesh(trunk, canopy)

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
    tgt.location = (0.0, 0.0, H * 0.45)
    con = co.constraints.new("TRACK_TO")
    con.target = tgt
    con.track_axis = "TRACK_NEGATIVE_Z"
    con.up_axis = "UP_Y"
    dist = 22.0
    for i, ang in enumerate((30, 150, 270)):
        a = math.radians(ang)
        co.location = (dist * math.cos(a), dist * math.sin(a), H * 0.55)
        scene.render.filepath = os.path.join(PREVIEW, "tree_%d.png" % i)
        bpy.ops.render.render(write_still=True)
        print("RENDERED", scene.render.filepath)


main()
