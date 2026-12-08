"""Run in Blender 4.x. Generates original mesh kits from centimeter design dimensions."""

import math
from pathlib import Path
import random
import sys

import bpy
from mathutils import Vector

PROJECT = Path(__file__).resolve().parents[1]
SOURCE = PROJECT / "RawAssets"
SLOTS = {}
MODELS = {}
SURFACES = {
    "Ground": ((.095, .114, .119), .71, 0),
    "Concrete": ((.27, .28, .26), .76, 0),
    "Teal": ((.052, .179, .15), .54, .15),
    "Oxide": ((.245, .085, .064), .62, .13),
    "Cargo": ((.28, .30, .13), .65, .04),
    "Hardware": ((.17, .218, .234), .40, .66),
    "Weapon": ((.044, .053, .055), .51, .21),
    "Fabric": ((.071, .115, .094), .83, 0),
    "Medical": ((.30, .053, .039), .72, 0),
    "Stripe": ((.48, .28, .063), .63, 0),
    "Water": ((.025, .067, .082), .32, .17),
    "Signal": ((1, .39, .07), .33, 0),
    "ColdSignal": ((.12, .66, .57), .35, 0),
}


def reset():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    bpy.context.scene.unit_settings.system = "METRIC"


def mat(key):
    if key in SLOTS:
        return SLOTS[key]
    item = bpy.data.materials.new(key)
    SLOTS[key] = item
    item.use_nodes = True
    shader = item.node_tree.nodes.get("Principled BSDF")
    color, rough, metal = SURFACES[key]
    shader.inputs["Base Color"].default_value = (*color, 1)
    shader.inputs["Roughness"].default_value = rough
    shader.inputs["Metallic"].default_value = metal
    image_path = SOURCE / "Textures" / f"{key}_Base.png"
    if image_path.exists():
        texture = item.node_tree.nodes.new("ShaderNodeTexImage")
        texture.image = bpy.data.images.load(str(image_path), check_existing=True)
        item.node_tree.links.new(texture.outputs["Color"], shader.inputs["Base Color"])
        masks = item.node_tree.nodes.new("ShaderNodeTexImage")
        masks.image = bpy.data.images.load(str(SOURCE / "Textures" / f"{key}_Packed.png"), check_existing=True)
        masks.image.colorspace_settings.name = "Non-Color"
        split = item.node_tree.nodes.new("ShaderNodeSeparateColor")
        item.node_tree.links.new(masks.outputs["Color"], split.inputs["Color"])
        item.node_tree.links.new(split.outputs["Red"], shader.inputs["Roughness"])
        normal = item.node_tree.nodes.new("ShaderNodeTexImage")
        normal.image = bpy.data.images.load(str(SOURCE / "Textures" / f"{key}_Normal.png"), check_existing=True)
        normal.image.colorspace_settings.name = "Non-Color"
        normal_node = item.node_tree.nodes.new("ShaderNodeNormalMap")
        normal_node.inputs["Strength"].default_value = .55
        item.node_tree.links.new(normal.outputs["Color"], normal_node.inputs["Color"])
        item.node_tree.links.new(normal_node.outputs["Normal"], shader.inputs["Normal"])
        if key in {"Ground", "Concrete"}:
            world = item.node_tree.nodes.new("ShaderNodeNewGeometry")
            rotate = item.node_tree.nodes.new("ShaderNodeVectorRotate")
            rotate.rotation_type = "EULER_XYZ"
            rotate.inputs["Rotation"].default_value = (.53, .47, .05)
            repeat = item.node_tree.nodes.new("ShaderNodeVectorMath")
            repeat.operation = "SCALE"
            repeat.inputs[3].default_value = .35
            item.node_tree.links.new(world.outputs["Position"], rotate.inputs["Vector"])
            item.node_tree.links.new(rotate.outputs["Vector"], repeat.inputs[0])
            for surface in (texture, normal, masks):
                item.node_tree.links.new(repeat.outputs[0], surface.inputs["Vector"])
    if key in ("Signal", "ColdSignal"):
        shader.inputs["Emission Color"].default_value = (*color, 1)
        shader.inputs["Emission Strength"].default_value = 2.6
    item.diffuse_color = (*color, 1)
    return item


def meters(v):
    return Vector(v) * .01


def bevel(obj, radius, segments=2):
    if radius <= 0:
        return
    rounded = obj.modifiers.new("Roundovers", "BEVEL")
    rounded.width = radius * .01
    rounded.segments = segments
    rounded.affect = "EDGES"
    rounded.angle_limit = .33
    bpy.ops.object.modifier_apply(modifier=rounded.name)
    normals = obj.modifiers.new("Surface normals", "WEIGHTED_NORMAL")
    normals.keep_sharp = True
    bpy.ops.object.modifier_apply(modifier=normals.name)


def box(pos, size, coating, radius=.3, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(size=1, location=meters(pos))
    obj = bpy.context.object
    obj.dimensions = meters(size)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.rotation_euler = tuple(math.radians(v) for v in rot)
    bevel(obj, radius)
    obj.data.materials.append(mat(coating))
    return obj


def tube(a, b, radius, coating, sides=14, ring=False):
    start, end = meters(a), meters(b)
    delta = end - start
    if ring:
        bpy.ops.mesh.primitive_torus_add(major_segments=sides, minor_segments=6,
                                        major_radius=radius * .01, minor_radius=radius * .19 * .01,
                                        location=(start + end) / 2)
    else:
        bpy.ops.mesh.primitive_cylinder_add(vertices=sides, radius=radius * .01, depth=delta.length,
                                            location=(start + end) / 2)
    obj = bpy.context.object
    obj.rotation_euler = delta.to_track_quat("Z", "Y").to_euler()
    obj.data.materials.append(mat(coating))
    for face in obj.data.polygons:
        face.use_smooth = len(face.vertices) <= 4
    if not ring:
        bevel(obj, min(.22, radius * .11))
    return obj


def rounded(pos, radii, coating):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=14, ring_count=8, location=meters(pos))
    obj = bpy.context.object
    obj.scale = meters(radii)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(mat(coating))
    for face in obj.data.polygons:
        face.use_smooth = True
    return obj


def export(name, pieces):
    bpy.ops.object.select_all(action="DESELECT")
    for part in pieces:
        part.select_set(True)
    bpy.context.view_layer.objects.active = pieces[0]
    bpy.ops.object.join()
    item = bpy.context.object
    item.name = name
    item.data.name = name
    bpy.context.scene.cursor.location = Vector((0, 0, 0))
    bpy.ops.object.origin_set(type="ORIGIN_CURSOR")
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    file = SOURCE / "Meshes" / f"{name}.fbx"
    bpy.ops.export_scene.fbx(filepath=str(file), use_selection=True, object_types={"MESH"},
                             apply_unit_scale=True, axis_forward="-Y", axis_up="Z",
                             mesh_smooth_type="FACE", use_mesh_modifiers=True, bake_anim=False)
    item.hide_render = True
    item.hide_set(True)
    MODELS[name] = item


def equipment():
    body = [box((13, 0, .3), (31, 5.2, 8.0), "Weapon", .66),
            box((30, 0, 2.1), (21, 6.55, 6.1), "Weapon", .85),
            box((7, 0, -5.6), (4.1, 3.7, 10), "Fabric", .58, (0, -17, 0)),
            box((-3, 0, .4), (14, 4.7, 5.4), "Weapon", .73),
            box((-9.5, 0, -1.1), (2.4, 5.3, 8.4), "Fabric", .52),
            box((19, 2.64, 2.18), (12.0, .27, 2.9), "Hardware", .16),
            box((8.5, 0, -5.9), (5.4, .9, .72), "Hardware", .06),
            tube((29, 0, 2.65), (53.6, 0, 2.65), 1.09, "Hardware"),
            tube((48.6, 0, 2.65), (54, 0, 2.65), 1.54, "Weapon", 12),
            box((2, 0, 5.2), (3.8, 4.3, 2.2), "Hardware", .25),
            box((37.6, 0, 5.6), (2.7, 3.4, 2.0), "Weapon", .19),
            box((37.6, 0, 7), (1.25, .55, .91), "ColdSignal", .10)]
    for sign in (-1, 1):
        body += [box((2, sign * 1.33, 7.03), (2.9, .8, 2.2), "Weapon", .16),
                 box((31, sign * 3.03, .5), (18.3, .49, 2.6), "Hardware", .22),
                 box((3.6, sign * 2.69, -.2), (5.4, .48, 1.4), "Teal", .16)]
        for x in (4, 11, 24, 33, 39.2):
            body.append(tube((x, sign * 2.58, 2.1), (x, sign * 3.26, 2.1), .31, "Hardware", 8))
    for x in range(4, 42, 2):
        body.append(box((x, 0, 4.5), (1.24, 5.2, .64), "Hardware", .06))
    export("Carbine", body)
    export("Bolt", [box((0, 0, 0), (8.5, .77, 2.18), "Hardware", .37),
                    tube((.3, 0, .27), (.3, 3.3, .27), .59, "Weapon", 10)])
    export("Magazine", [box((0, 0, -5.6), (6.8, 3.6, 12.8), "Weapon", .56, (0, -6, 0)),
                        box((-1.5, 0, -11.1), (7.7, 4.4, 1.3), "Fabric", .25)] +
                       [box((x, sign * 1.81, -6.2), (.5, .35, 9), "Hardware", .1, (0, -6, 0))
                        for x in (-2, 0, 2) for sign in (-1, 1)])
    glass_frame = [box((0, 0, 1.3), (9.1, 6.5, 2.5), "Weapon", .65),
                   tube((-2.6, 0, 6.3), (2.6, 0, 6.3), 3.7, "Weapon", 16, True),
                   tube((-3.1, 0, 6.3), (-2.4, 0, 6.3), 3.44, "Hardware", 16, True),
                   tube((2.6, 0, 6.3), (3.7, 0, 6.3), 3.51, "Hardware", 16, True)]
    for y in (-3.18, 3.18):
        glass_frame.append(box((0, y, 4.0), (5.4, .88, 5), "Weapon", .28))
    export("Optic", glass_frame)
    export("Suppressor", [tube((-.7, 0, 0), (16, 0, 0), 2.45, "Hardware", 16),
                          tube((.1, 0, 0), (4.5, 0, 0), 2.70, "Weapon", 16),
                          tube((15.9, 0, 0), (17.3, 0, 0), 2.50, "Weapon", 16)] +
                         [tube((x, 0, 0), (x+.15, 0, 0), 2.48, "Weapon", 14) for x in (5, 8, 11, 14)])
    export("Grip", [box((0, 0, -4.8), (4.3, 3.4, 10.7), "Fabric", .62, (0, -9, 0)),
                    box((0, 0, .2), (4.9, 4.0, 1.75), "Hardware", .20)])
    export("Sleeve", [rounded((-.4, 0, -.3), (6.0, 4.45, 4.1), "Fabric"),
                      box((-8, 0, -3.75), (24, 8.1, 7), "Fabric", 2.5, (0, -14, 0)),
                      box((-2.8, .15, -1.93), (4.9, 8.5, 6.8), "Weapon", 1.3),
                      rounded((3.8, .55, 1.85), (3.4, 2.2, 2.8), "Weapon")] +
                     [rounded((5.3, -.7 + i, -.2), (2.4, .78, 1.21), "Weapon") for i in range(4)])
    export("Medpack", [box((0, 0, 0), (13.3, 9.2, 5.0), "Medical", 1.14),
                       box((0, 0, 2.54), (1.2, 5.7, .21), "Cargo", .06),
                       box((0, 0, 2.54), (5.7, 1.2, .23), "Cargo", .06)])
    export("Muzzle", [rounded((1, 0, 0), (5.6, 1.07, 1.07), "Signal"),
                      rounded((-1, 0, .2), (1.92, 1.6, 2.3), "Signal")])
    export("Operator", [box((0, 0, 0), (27, 40, 50), "Fabric", 10),
                        box((10, 0, -3), (10, 37, 33), "Cargo", 3)] +
                       [box((17, y, -4), (7, 8, 15), "Weapon", 1.8) for y in (-12, 0, 12)])
    export("Helmet", [rounded((0, 0, 0), (13, 12, 14), "Fabric"),
                      box((8.4, 0, 4.1), (9.0, 20, 6), "Weapon", 2.76),
                      box((11.9, 0, 5), (2.02, 18.4, 2.9), "Teal", .72)])
    export("Arm", [rounded((-.3, 0, 0), (20, 6.9, 7.5), "Fabric"),
                   box((10, 0, 2), (10, 14, 9), "Weapon", 2)])
    export("Leg", [box((0, 0, 0), (22, 19, 65), "Fabric", 7),
                   box((4, 0, -27), (28, 19, 15), "Weapon", 4),
                   box((10, 0, 4), (5, 16, 17), "Cargo", 2.8)])


def industrial():
    shell = [box((0, 0, 13), (793, 366, 26), "Teal", 2.5),
             box((0, 0, 252), (793, 368, 24), "Teal", 2.5),
             box((-386, 0, 131), (19, 366, 244), "Teal", 2.9),
             box((386, 0, 131), (19, 366, 244), "Teal", 2.9)]
    for side in (-1, 1):
        shell += [box((0, side * 180, 129), (770, 13, 245), "Teal", 2.0),
                  box((0, side * 188, 21), (796, 14, 20), "Hardware", 1.4),
                  box((0, side * 188, 241), (796, 14, 21), "Hardware", 1.4)]
        for x in range(-356, 357, 33):
            shell.append(box((x, side * 190, 135), (11, 16, 214), "Teal", 2.2))
        for x in (-380, 380):
            shell.append(box((x, side * 179, 130), (22, 31, 258), "Hardware", 2.2))
    for y in (-96, -33, 33, 96):
        shell.append(tube((400, y, 17), (400, y, 246), 3.1, "Hardware"))
    shell.append(box((401, 0, 163), (1.7, 103, 48), "Stripe", .2))
    export("Container", shell)

    crate = [box((0, 0, -4), (86, 57, 46), "Cargo", 4),
             box((0, 0, 20), (90, 60, 7), "Cargo", 2),
             box((0, -29, -4), (81, 3, 36), "Weapon", 1.7)]
    for x in (-26, 26):
        crate.append(box((x, 0, -2), (4.4, 60, 47), "Cargo", .7))
        crate.append(box((x, -32, 10), (11, 5, 11), "Hardware", 1.1))
    crate.append(box((12, -31, -8), (24, 1.3, 12), "Stripe", 1.2))
    export("Crate", crate)
    export("Duffel", [box((0, 0, 2), (49, 34, 34), "Fabric", 9),
                      box((2, 0, 19), (32, 4, 4), "Weapon", 1.4),
                      box((4, -18, 8), (17, 4, 12), "Cargo", 2)])
    pump = [box((0, 0, 21), (414, 261, 42), "Hardware", 8),
            box((0, 5, 80), (403, 239, 85), "Teal", 15),
            tube((-140, -129, 102), (-140, 129, 102), 64, "Teal", 20),
            tube((-140, -153, 101), (-140, -132, 101), 71, "Hardware", 20),
            tube((0, -100, 149), (155, -100, 149), 25, "Hardware", 16),
            tube((157, -100, 116), (157, -100, 197), 26, "Oxide", 16),
            box((138, 41, 154), (118, 113, 128), "Teal", 7),
            box((140, -21, 160), (86, 11, 74), "Hardware", 2)]
    for x in (119, 140, 163):
        pump.append(box((x, -29, 168), (10, 6, 10), "ColdSignal", 1))
    export("Pump", pump)


def place(name, position, yaw=0, scale=1):
    orig = MODELS[name]
    obj = bpy.data.objects.new(name, orig.data)
    bpy.context.collection.objects.link(obj)
    obj.location = meters(position)
    obj.rotation_euler.z = math.radians(yaw)
    obj.scale = (scale, scale, scale)
    return obj


def area(name, at, aim, power, size, color):
    light = bpy.data.lights.new(name, "AREA")
    light.energy = power
    light.shape = "DISK"
    light.size = size
    light.color = color
    obj = bpy.data.objects.new(name, light)
    bpy.context.collection.objects.link(obj)
    obj.location = meters(at)
    obj.rotation_euler = (meters(aim) - obj.location).to_track_quat("-Z", "Y").to_euler()


def plate(text, position, yaw=0, size=30):
    letters = bpy.data.curves.new(text, "FONT")
    letters.body = text
    letters.size = size * .01
    letters.align_x = "CENTER"
    letters.materials.append(mat("ColdSignal"))
    obj = bpy.data.objects.new(text, letters)
    bpy.context.collection.objects.link(obj)
    obj.location = meters(position)
    obj.rotation_euler = (math.pi / 2, 0, math.radians(yaw))


def preview():
    scene = bpy.context.scene
    box((0, 0, -30), (11000, 9000, 60), "Ground", 0)
    rng = random.Random(1904)
    for i in range(5):
        x = 840 + i * 398
        station = place("Container", (x, 1120, 0), 91 if i % 3 == 2 else 90)
        if i % 3 == 0:
            station.data = station.data.copy()
            station.data.materials[0] = mat("Oxide")
        if i in (3, 4):
            place("Container", (x, 1120, 263), 90)
    for x in (-1850, -1450, -930):
        place("Container", (x, 1510, 0), 90)
    for x in range(-2900, 2600, 390):
        box((x, -70, 1), (240, 16, 2), "Stripe", 0)
        box((x, 510, 1), (240, 12, 2), "Stripe", 0)
    for x in (-3500, -1420, 1505, 3290):
        box((x, 2220, 580), (110, 85, 1160), "Oxide", 3)
        box((x + 340, 2220, 1140), (750, 95, 90), "Hardware", 4)
        box((x + 720, 2220, 1060), (190, 93, 24), "Signal", 2)
        area("Yard lamp", (x + 720, 2220, 1050), (x + 720, 1100, 0), 6300, 1.6, (1, .49, .22))
    box((580, 2900, 279), (4900, 170, 558), "Concrete", 7)
    box((580, 2900, 560), (5080, 215, 58), "Hardware", 2.5)
    for x in range(-1750, 2790, 490):
        box((x, 2793, 257), (64, 81, 518), "Hardware", 2.5)
        box((x, 2760, 50), (98, 105, 21), "Oxide", 2.5)
    box((565, 2777, 97), (4670, 31, 25), "Oxide", 2)
    box((1350, 2788, 151), (1050, 37, 20), "Hardware", 1)
    for v in range(9):
        box((1450, 2790 - v * 30, 22 * v + 9), (560, 44, 19), "Hardware", 2)
    for x, y, z in ((1200, 2150, 53), (-2080, 880, 73), (-480, 2130, 66)):
        box((x, y, z), (118, 450, z * 2), "Concrete", 8, (0, 0, 10))
    for i in range(35):
        x, y = rng.uniform(-2300, 2500), rng.uniform(-800, 2900)
        box((x, y, 1), (rng.uniform(18, 75), rng.uniform(16, 135), 2), "Water", .25,
            (0, 0, rng.uniform(0, 180)))
    box((-2510, 1980, 307), (620, 77, 614), "Concrete", 5)
    box((330, 2748, 458), (1350, 26, 155), "Hardware", 1.2)
    plate("02  /  TIDE STATION", (340, 2734, 414), 0, 103)
    for j in range(15):
        y, x = rng.uniform(750, 2160), rng.uniform(-2120, 2090)
        place("Crate", (x, y, 26), rng.uniform(-25, 25), rng.uniform(.70, 1.26))
    place("Pump", (-380, 1190, 0), -8)
    place("Pump", (-850, 1780, 0), 4)

    cam_data = bpy.data.cameras.new("Preview")
    cam_data.lens = 27
    cam = bpy.data.objects.new("Preview", cam_data)
    bpy.context.collection.objects.link(cam)
    cam.location = meters((-1130, -1080, 166))
    target = meters((240, 2000, 270))
    cam.rotation_euler = (target - cam.location).to_track_quat("-Z", "Y").to_euler()
    scene.camera = cam
    # These are the source view-model meshes, shown at their authored local offsets.
    for name, offset in (
        ("Carbine", (0, 0, 0)), ("Optic", (11, 0, 3.8)),
        ("Magazine", (16, 0, -4)), ("Suppressor", (51, 0, 2.65)),
        ("Grip", (34, 0, -2.75)), ("Sleeve", (32, -3.6, -4.9)),
    ):
        obj = place(name, (0, 0, 0))
        obj.parent = cam
        x, y, z = offset
        obj.location = meters((15 + y, -17.5 + z, -30 - x))
        obj.rotation_euler = (0, math.pi / 2, math.pi / 2)
    world = scene.world or bpy.data.worlds.new("Storm")
    scene.world = world
    world.use_nodes = True
    sky_nodes = world.node_tree.nodes
    background = sky_nodes.get("Background")
    coords = sky_nodes.new("ShaderNodeTexCoord")
    cloud = sky_nodes.new("ShaderNodeTexNoise")
    cloud.inputs["Scale"].default_value = 3.7
    cloud.inputs["Detail"].default_value = 3.0
    ramp = sky_nodes.new("ShaderNodeValToRGB")
    ramp.color_ramp.elements[0].position = .21
    ramp.color_ramp.elements[0].color = (.021, .049, .069, 1)
    ramp.color_ramp.elements[1].position = .76
    ramp.color_ramp.elements[1].color = (.29, .35, .36, 1)
    world.node_tree.links.new(coords.outputs["Normal"], cloud.inputs["Vector"])
    world.node_tree.links.new(cloud.outputs["Fac"], ramp.inputs["Fac"])
    world.node_tree.links.new(ramp.outputs["Color"], background.inputs[0])
    background.inputs[1].default_value = .62
    area("Coastal diffuse", (-1100, -400, 1650), (300, 1400, 0), 18000, 17, (.66, .79, 1))
    area("Cool fill", (2050, 855, 480), (-950, 360, 100), 3200, 9, (.29, .62, .73))
    area("Foreground bounce", (-1134, -1054, 216), (-1070, -935, 135), 12, .5, (.89, .92, 1))
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 66
    scene.cycles.use_denoising = False
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 6
    scene.render.resolution_x = 1280
    scene.render.resolution_y = 720
    scene.render.resolution_percentage = 100
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.exposure = -.20
    scene.render.image_settings.file_format = "JPEG"
    scene.render.image_settings.quality = 91
    scene.render.filepath = str(PROJECT / "Docs" / "AssetPreview.jpg")
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    reset()
    (SOURCE / "Meshes").mkdir(parents=True, exist_ok=True)
    equipment()
    industrial()
    if "--preview" in sys.argv:
        preview()
    print("Exported", len(MODELS), "FBX meshes")
