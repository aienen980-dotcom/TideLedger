# Offscreen preview of the Northwood sample block (west 100 x 120 m).
# Rebuilds terrain from the engine formula, scatters the same conifer mix as
# native/northwood.cpp and renders with the real engine textures.
# Usage: blender -b -P tools/preview_northwood.py -- --out /tmp/northwood_preview
import bpy, math, struct, os, sys, json

def argv_after_dd():
    argv = sys.argv
    return argv[argv.index("--") + 1:] if "--" in argv else []

opts = {"out": "/tmp/northwood_preview"}
args = argv_after_dd()
i = 0
while i < len(args):
    if args[i] == "--out":
        opts["out"] = args[i + 1]; i += 2
    else:
        i += 1

ROOT = "/root/workspace/TideLedger-0.42.0/engine/TideLedgerAndroid"
MESH_DIR = os.path.join(ROOT, "assets/meshes")
TEX_DIR = os.path.join(ROOT, "assets/tex")

MATERIAL_NAMES = ["Ground", "Concrete", "Teal", "Oxide", "Cargo", "Hardware", "Weapon",
                  "Fabric", "Medical", "Stripe", "Water", "Signal", "ColdSignal", "YardMark",
                  "PumpMark", "FreightMark", "Silt", "Shale", "SaltGrass", "GuardTwill",
                  "SalvageCanvas", "TreadSteel", "Ballast", "BayLabel", "FirCanopy", "RailAsphalt",
                  "RailConcrete", "RailSheet", "RailVerge", "RailBrick", "RailFloor", "YardDrum",
                  "YardDolly", "YardRack", "YardBarrier", "YardCrate", "RailSign", "RailFoliage"]

# ---- scene reset before touching bpy data ----
bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.engine = "BLENDER_EEVEE"
scene.render.resolution_x = 1000
scene.render.resolution_y = 1150
scene.eevee.taa_render_samples = 24
scene.view_settings.look = "AgX - Medium High Contrast"

world = bpy.data.worlds.new("World")
world.use_nodes = True
world.node_tree.nodes["Background"].inputs[0].default_value = (0.50, 0.545, 0.575, 1)
world.node_tree.nodes["Background"].inputs[1].default_value = 0.95
scene.world = world

TEXMATS = {}
def tex_material(index):
    global TEXMATS
    if index in TEXMATS:
        return TEXMATS[index]
    name = MATERIAL_NAMES[index]
    m = bpy.data.materials.new("mat_%s" % name)
    m.use_nodes = True
    nt = m.node_tree
    bsdf = nt.nodes["Principled BSDF"]
    base_path = os.path.join(TEX_DIR, name + "_Base.png")
    if os.path.exists(base_path):
        tex = nt.nodes.new("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(base_path)
        tex.extension = "REPEAT"
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nor_path = os.path.join(TEX_DIR, name + "_Normal.png")
    if os.path.exists(nor_path):
        ntex = nt.nodes.new("ShaderNodeTexImage")
        ntex.image = bpy.data.images.load(nor_path)
        ntex.image.colorspace_settings.name = "Non-Color"
        nmap = nt.nodes.new("ShaderNodeNormalMap")
        nt.links.new(ntex.outputs["Color"], nmap.inputs["Color"])
        nt.links.new(nmap.outputs["Normal"], bsdf.inputs["Normal"])
    pk_path = os.path.join(TEX_DIR, name + "_Packed.png")
    if os.path.exists(pk_path):
        ptex = nt.nodes.new("ShaderNodeTexImage")
        ptex.image = bpy.data.images.load(pk_path)
        ptex.image.colorspace_settings.name = "Non-Color"
        sep = nt.nodes.new("ShaderNodeSeparateColor")
        nt.links.new(ptex.outputs["Color"], sep.inputs["Color"])
        nt.links.new(sep.outputs["Red"], bsdf.inputs["Roughness"])   # R = roughness
        nt.links.new(sep.outputs["Blue"], bsdf.inputs["Specular IOR Level"]) if "Specular IOR Level" in [s.name for s in bsdf.inputs] else None
    TEXMATS[index] = m
    return m

def HashCell(x, y):
    h = (x * 374761393 + y * 668265263) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return (h ^ (h >> 16)) & 0xFFFFFFFF

def Noise2(x, y):
    ix = math.floor(x); iy = math.floor(y)
    fx = x - ix; fy = y - iy
    ux = fx * fx * (3 - 2 * fx); uy = fy * fy * (3 - 2 * fy)
    a = HashCell(ix, iy) & 65535; b = HashCell(ix + 1, iy) & 65535
    c = HashCell(ix, iy + 1) & 65535; d = HashCell(ix + 1, iy + 1) & 65535
    ab = a + (b - a) * ux; cd = c + (d - c) * ux
    return (ab + (cd - ab) * uy) / 65535.0

def fbm(x, y, octaves):
    v = 0.0; amp = 0.5; f = 1.0
    for _ in range(octaves):
        v += amp * Noise2(x * f, y * f); amp *= 0.5; f *= 2.07
    return v * 2.0 - 1.0

def Mound(x, y, cx, cy, rx, ry):
    dx = (x - cx) / rx
    dy = (y - cy) / ry
    return math.exp(-(dx * dx + dy * dy))

def Landscape(x, y):
    ridge_wave = 26.0 * fbm(y * .005, 3.7, 3)
    cx = -170.0 - ridge_wave
    z = 44.0 * math.exp(-((x - cx) / 100.0) ** 2)
    for py, h in ((-150.0, 10.0), (-10.0, 14.0), (140.0, 9.0)):
        z += h * math.exp(-(((x - cx) / 74.0) ** 2 + ((y - py) / 96.0) ** 2))
    z += 20.0 * Mound(x, y, -18, 208, 96, 84)
    z += 15.0 * Mound(x, y, 152, -148, 98, 88)
    z += 9.0 * Mound(x, y, 52, 44, 118, 108)
    ridge_mask = math.exp(-((x - cx) / 60.0) ** 2)
    z += 8.0 * (1.0 - abs(fbm(x * .014 + 2.1, y * .014 + 5.3, 4))) * ridge_mask
    gully = 1.0 - abs(fbm(x * .021 + 7.7, y * .021 + 3.1, 3))
    z -= 6.0 * (gully ** 3) * min(1.0, max(0.0, z / 18.0))
    creek = -64.0 + 24.0 * fbm(y * .01, 1.3, 3)
    z -= 11.0 * math.exp(-((x - creek) / 15.0) ** 2) * min(1.0, max(.35, (220.0 - abs(y)) / 120.0))
    detail = fbm(x * .05, y * .05, 5)
    z += detail * (1.4 + 2.2 * min(1.0, max(0.0, z / 25.0)))
    return z


def load_mesh(path):
    data = open(path, "rb").read()
    off = 0
    def u32():
        nonlocal off
        v = struct.unpack("<I", data[off:off+4])[0]; off += 4; return v
    groups = u32()
    verts, uvs, faces, mats = [], [], [], []
    for _ in range(groups):
        mat = u32(); n = u32()
        base = len(verts)
        for _ in range(n):
            f = struct.unpack("<8f", data[off:off+32]); off += 32
            verts.append((f[0], f[1], f[2]))
            uvs.append((f[6], 1 - f[7]))
        for k in range(n // 3):
            faces.append((base + k*3, base + k*3 + 1, base + k*3 + 2)); mats.append(mat)
    return verts, uvs, faces, mats

# whole-map terrain on the engine 2 m grid (241 x 241 vertices)
NX, NY = 241, 241
verts, faces = [], []
for iy in range(NY):
    for ix in range(NX):
        x = -240. + ix * 2.
        y = -240. + iy * 2.
        verts.append((x, y, Landscape(x, y)))
for iy in range(NY - 1):
    for ix in range(NX - 1):
        a = iy * NX + ix
        faces.append((a, a + 1, a + NX + 1, a + NX))
tme = bpy.data.meshes.new("Terrain")
tme.from_pydata(verts, [], faces)
tme.update()
uvl = tme.uv_layers.new(name="UVMap")
for loop in tme.loops:
    co = tme.vertices[loop.vertex_index].co
    uvl.data[loop.index].uv = (co.x * .41, co.y * .41)  # engine Terrain::Vertices uvl
terrain_obj = bpy.data.objects.new("Terrain", tme)
scene.collection.objects.link(terrain_obj)
terrain_obj.data.materials.append(tex_material(0))  # Ground turf

LIB = {}
for name in ("SpruceYoung", "SpruceMid", "SpruceTall", "ShaleOutcrop", "SaltGrass", "Windbreak", "ForestStump", "ForestBoulder", "MossyBoulder"):
    p = os.path.join(MESH_DIR, name + ".mesh")
    if os.path.exists(p):
        LIB[name] = load_mesh(p)

def add_mesh_object(name, src, location, scale, yaw, mat_indices):
    verts, uvs, faces, fmats = src
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], faces)
    me.update()
    for k in mat_indices:
        me.materials.append(tex_material(k))
    remap = {old: idx for idx, old in enumerate(mat_indices)}
    for poly, old in zip(me.polygons, fmats):
        poly.material_index = remap.get(old, 0)
    uvl = me.uv_layers.new(name="UVMap")
    for loop in me.loops:
        uvl.data[loop.index].uv = uvs[loop.vertex_index]
    ob = bpy.data.objects.new(name, me)
    scene.collection.objects.link(ob)
    ob.location = location
    ob.scale = scale
    ob.rotation_euler = (0, 0, yaw)
    return ob

# ---- scatter (mirror of native/northwood.cpp) ----
rng = [0x4e4f5254]
def random():
    r = rng[0]
    r ^= (r << 13) & 0xFFFFFFFF
    r ^= r >> 17
    r ^= (r << 5) & 0xFFFFFFFF
    rng[0] = r & 0xFFFFFFFF
    return (rng[0] & 65535) / 65535.0

X0, X1 = -238., -142.
Y0, Y1 = -58., 58.
spawn = (-226., -54.)
gates = [(-218., 205.), (-72., 188.), (142., -178.), (-182., -202.)]
def clear(x, y):
    if math.hypot(x - spawn[0], y - spawn[1]) < 11.: return True
    for gx, gy in gates:
        if math.hypot(x - gx, y - gy) < 13.: return True
    if math.hypot(x + 150., y + 25.) < 15.: return True
    if math.hypot(x + 186., y - 40.) < 12.: return True
    return False

CELL = 5.2
TREES = []
counts = {"tall": 0, "mid": 0, "young": 0, "rock": 0, "grass": 0}
x = X0
while x < X1:
    y = Y0
    while y < Y1:
        px = x + (random() - .5) * CELL * 1.5
        py = y + (random() - .5) * CELL * 1.5
        y += CELL
        if px < X0 or px > X1 or py < Y0 or py > Y1: continue
        if clear(px, py): continue
        if random() < .27: continue
        roll = random()
        yaw = random() * 6.2831853
        gz = Landscape(px, py)
        TREES.append((px, py))
        if roll < .16:
            s = .88 + random() * .38
            add_mesh_object("tree", LIB["SpruceTall"], (px, py, gz - 1.10), (s, s, s), yaw, [16, 24]); counts["tall"] += 1
        elif roll < .58:
            s = .82 + random() * .42
            add_mesh_object("tree", LIB["SpruceMid"], (px, py, gz - 1.10), (s, s, s), yaw, [16, 24]); counts["mid"] += 1
        elif roll < .86:
            s = .85 + random() * .5
            add_mesh_object("tree", LIB["SpruceYoung"], (px, py, gz - 0.90), (s * 1.1, s * 1.1, s * .9), yaw, [16, 24]); counts["young"] += 1
        elif roll < .94:
            s = .8 + random() * 1.6
            add_mesh_object("rock", LIB["ShaleOutcrop"], (px, py, gz - 0.45), (s * 1.4, s * 1.2, s * .8), yaw, [17]); counts["rock"] += 1
        else:
            s = .5 + random() * .7
            add_mesh_object("scrub", LIB["SaltGrass"], (px, py, gz), (s, s, s), yaw, [18]); counts["grass"] += 1
    x += CELL

for _ in range(180):
    px = X0 + random() * (X1 - X0)
    py = Y0 + random() * (Y1 - Y0)
    if clear(px, py): continue
    s = .42 + random() * .6
    add_mesh_object("scrub", LIB["SaltGrass"], (px, py, Landscape(px, py)), (s * 1.3, s, s * .7), random() * 6.28, [18])

for _ in range(260):
    px = X0 + random() * (X1 - X0)
    py = Y0 + random() * (Y1 - Y0)
    s = .3 + random() * .45
    add_mesh_object("tuft", LIB["SaltGrass"], (px, py, Landscape(px, py)), (s * 1.2, s * 1.2, s), random() * 6.28, [18])

# stumps and boulders (mirror of native/northwood.cpp 2d)
def near_tree(px, py, radius):
    for tx, ty in TREES:
        if math.hypot(px - tx, py - ty) < radius: return True
    return False
for _ in range(40):
    px = X0 + random() * (X1 - X0)
    py = Y0 + random() * (Y1 - Y0)
    s = .8 + random() * .5
    if clear(px, py) or near_tree(px, py, 2.2): continue
    add_mesh_object("stump", LIB["ForestStump"], (px, py, Landscape(px, py) - 0.80), (s, s, s), random() * 6.28, [16, 35, 24])
for _ in range(20):
    px = X0 + random() * (X1 - X0)
    py = Y0 + random() * (Y1 - Y0)
    s = .7 + random() * .7
    if clear(px, py) or near_tree(px, py, 3.2): continue
    add_mesh_object("boulder", LIB["ForestBoulder"], (px, py, Landscape(px, py) - 0.45), (s, s, s), random() * 6.28, [17, 24])
for _ in range(20):
    px = X0 + random() * (X1 - X0)
    py = Y0 + random() * (Y1 - Y0)
    s = .7 + random() * .6
    if clear(px, py) or near_tree(px, py, 3.2): continue
    add_mesh_object("mossy", LIB["MossyBoulder"], (px, py, Landscape(px, py) - 0.45), (s, s, s), random() * 6.28, [17, 24])

# ---- ranger hut ----
HX, HY = -150., -25.
hb = Landscape(HX, HY)
def box(name, loc, size, mat):
    bpy.ops.mesh.primitive_cube_add(size=1, location=loc)
    ob = bpy.context.active_object
    ob.name = name
    ob.scale = size
    ob.data.materials.append(tex_material(mat))
    return ob

box("hut_base", (HX, HY, hb + .08), (8.4, 6.2, .16), 35)
for sx in (-1, 1):
    for sy in (-1, 1):
        box("hut_post", (HX + sx * 3.9, HY + sy * 2.8, hb + 1.55), (.26, .26, 3.1), 35)
box("hut_wall_n", (HX, HY - 3., hb + 1.55), (8.2, .2, 3.1), 35)
box("hut_wall_s", (HX, HY + 3., hb + 1.55), (8.2, .2, 3.1), 35)
box("hut_wall_w", (HX - 4.1, HY, hb + 1.55), (.2, 6.2, 3.1), 35)
box("hut_wall_e", (HX + 4.1, HY, hb + 1.55), (.2, 6.2, 3.1), 35)
box("hut_roof1", (HX, HY, hb + 3.65), (9.6, 7.4, .22), 5)
box("hut_roof2", (HX, HY, hb + 4.25), (7.4, 5.2, .2), 5)
box("hut_door", (HX + .1, HY - 3.05, hb + 1.25), (1.1, .12, 2.2), 5)

# ---- fire watchtower ----
TX, TY = -186., 40.
tb = Landscape(TX, TY)
for sx in (-1, 1):
    for sy in (-1, 1):
        box("tower_leg", (TX + sx * 2.1, TY + sy * 2.1, tb + 4.9), (.3, .3, 10.4), 35)
box("tower_deck", (TX, TY, tb + 8.6), (4.9, 4.9, .3), 35)
box("tower_floor", (TX, TY, tb + 9.3), (3.6, 3.6, .16), 5)
for sx in (-1, 1):
    box("tower_rail", (TX + sx * 1.8, TY, tb + 9.75), (.16, 3.6, 1.0), 35)
box("tower_rail_n", (TX, TY - 1.8, tb + 9.75), (3.6, .16, 1.0), 35)

# ---- fallen trunks ----
for _ in range(10):
    px = -136. - random() * 8.
    py = -40. + random() * 80.
    s = 1.1 + random() * .7
    add_mesh_object("log", LIB["Windbreak"], (px, py, Landscape(px, py) + .3), (s * .22, s * 6., s * .22), random() * 3.14, [16])

# ---- soft overcast light ----
sun = bpy.data.lights.new("Sun", "SUN")
sun.energy = 2.1
sun.angle = math.radians(15)
sun_obj = bpy.data.objects.new("Sun", sun)
scene.collection.objects.link(sun_obj)
sun_obj.rotation_euler = (math.radians(38), math.radians(10), math.radians(-40))

# ---- cameras ----
cam = bpy.data.objects.new("Cam", bpy.data.cameras.new("Cam"))
scene.collection.objects.link(cam)
scene.camera = cam
cam.data.lens = 30
target = bpy.data.objects.new("Target", None)
scene.collection.objects.link(target)
con = cam.constraints.new(type="TRACK_TO")
con.target = target
con.track_axis = "TRACK_NEGATIVE_Z"
con.up_axis = "UP_Y"

out = opts["out"]
os.makedirs(out, exist_ok=True)
views = [
    ("map_overview", (150., -300., 210.), (-80., 10., 18.)),
    ("ridge_south", (-210., -140., Landscape(-210., -140.) + 12.), (-190., 90., Landscape(-190., 90.) + 2.)),
    ("ground_west", (-172., 12., Landscape(-172., 12.) + 1.75), (-216., 4., Landscape(-216., 4.) + 2.6)),
    ("tower_lookout", (TX, TY + 1.0, tb + 10.6), (-198., -20., Landscape(-198., -20.) + 5.)),
]
for name, loc, tgt in views:
    cam.location = loc
    target.location = tgt
    scene.render.filepath = os.path.join(out, name + ".png")
    bpy.ops.render.render(write_still=True)
    print("RENDERED", scene.render.filepath)

print("COUNTS", json.dumps(counts))
