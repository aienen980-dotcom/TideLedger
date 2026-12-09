"""Add visual detail and produce the mobile vertex buffers from the original mesh kit."""

import math
import struct
import sys
from collections import defaultdict
from pathlib import Path

import bpy

PROJECT = Path(__file__).resolve().parents[1]
UE = PROJECT.parent / "TideLedger"
sys.path.insert(0, str(UE / "Tools"))
from generate_meshes import box, rounded, tube, mat, SURFACES

MATERIALS = ("Ground","Concrete","Teal","Oxide","Cargo","Hardware","Weapon","Fabric",
             "Medical","Stripe","Water","Signal","ColdSignal","YardMark","PumpMark","FreightMark")
for name in ("YardMark", "PumpMark", "FreightMark"):
    SURFACES[name]=((.19,.25,.25),.61,.14)


def adorn(name):
    if name=="Carbine":
        for side in (-1,1):
            box((7.3,side*2.8,.7),(5.85,.25,2.05),"Hardware",.10)
            box((12,side*2.69,2.77),(6.7,.23,.57),"Teal",.06)
            box((22,side*3.42,.88),(10.5,.16,1.26),"Weapon",.12)
            for x in (27,29.5,32,34.5,37):
                box((x,side*3.38,2.74),(1.56,.2,.77),"Hardware",.11,(0,-11,0))
            for x in (3.6,10.4,21.0,35.6):
                tube((x,side*2.4,-.23),(x,side*2.95,-.23),.24,"Hardware",8)
        box((-.3,0,3.03),(5.4,4.90,.6),"Hardware",.15)
    elif name=="Optic":
        reset()
        box((-.10,0,1.18),(8.7,6.5,2.38),"Weapon",.39)
        box((-.4,0,2.57),(5.8,6.27,1.01),"Hardware",.18)
        vertices,faces=[],[]
        profiles=((-2.8,3.76,3.55),(-2.4,4.02,3.80),(2.4,4.02,3.80),
                  (2.8,3.76,3.55),(2.8,3.20,2.98),(2.52,3.01,2.82),
                  (-2.52,3.01,2.82),(-2.8,3.20,2.98))
        sides=20
        for x,ry,rz in profiles:
            for i in range(sides):
                angle=2*math.pi*i/sides
                y=math.copysign(abs(math.cos(angle))**.76,math.cos(angle))*ry
                z=math.copysign(abs(math.sin(angle))**.76,math.sin(angle))*rz
                vertices.append((x*.01,y*.01,(z+6.23)*.01))
        for j in range(len(profiles)):
            following=(j+1)%len(profiles)
            for i in range(sides):
                next_i=(i+1)%sides
                faces.append((j*sides+i,j*sides+next_i,following*sides+next_i,following*sides+i))
        geometry=bpy.data.meshes.new("Canted sight frame")
        geometry.from_pydata(vertices,[],faces)
        geometry.materials.append(mat("Weapon"))
        geometry.materials.append(mat("Hardware"))
        geometry.update()
        sight=bpy.data.objects.new("Sight housing",geometry)
        bpy.context.collection.objects.link(sight)
        uv=geometry.uv_layers.new()
        for polygon in geometry.polygons:
            row=polygon.index//sides
            column=polygon.index%sides
            polygon.material_index=1 if row in (0,2,4,6) else 0
            polygon.use_smooth=row in (1,5)
            for k,loop in enumerate(polygon.loop_indices):
                uv.data[loop].uv=((column+(1 if k in (1,2) else 0))/sides,
                                  (row+(1 if k>1 else 0))/len(profiles))
        for side in (-1,1):
            box((1.85,side*3.58,4.64),(1.4,1.09,1.31),"Hardware",.20)
        box((.25,3.96,6.68),(2.04,.77,2.54),"Weapon",.26)
        box((-3.89,0,1.12),(1.14,4.92,1.35),"Teal",.16)
    elif name=="Sleeve":
        for y in (-2.3,0,2.3):
            box((-14,y,-.79),(13.6,.21,.30),"Weapon",.11,(0,-14,0))
        for y in (-1.90,0,1.90):
            rounded((2.24,y,2.91),(1.70,.65,.63),"Weapon")
        box((-6,0,1.43),(4.4,7.2,.97),"Cargo",.34)
    elif name=="Helmet":
        for side in (-1,1):
            box((-3,side*10.67,-2.4),(9.2,3.5,9.5),"Weapon",1.1)
            box((3.4,side*9.5,4.0),(9.4,1.85,2.59),"Hardware",.68)
        box((-3,0,11.9),(9,6.2,1.25),"Fabric",.6)
    elif name=="Operator":
        for side in (-1,1):
            box((2,side*17,15),(30,8.9,5.8),"Hardware",1.8,(0,-9,0))
            box((14.8,side*14.3,-3.6),(8.1,11.2,12.9),"Fabric",1.6)
        box((-16.5,0,2),(12,28,36),"Cargo",3.3)
        for y in (-7,7): box((-22.9,y,2),(2.7,2.5,28),"Weapon",.75)
    elif name=="Container":
        for y in (-115,116):
            box((405,y,116),(4.4,99,78),"Oxide",2)
            for height in (61,186):
                box((406,y,height),(11,58,14),"Hardware",2)
        for x in (-361,359):
            for side in (-1,1):
                box((x,side*197,95),(11,8,145),"Hardware",1.15)
    elif name=="Crate":
        for side in (-1,1):
            box((side*35.6,-30.5,-4),(9,5.3,36),"Hardware",1.1)
            box((side*32.6,28.6,-4),(9,4.7,33),"Weapon",1.0)
        box((.2,-32.3,2.0),(28,5.1,4.1),"Hardware",1.4)
    elif name=="Pump":
        for y in (-61,61):
            tube((-195,y,136),(-195,y,189),7.6,"Hardware")
            tube((-195,y,185),(-161,y,212),8.0,"Oxide")
        box((-111,-131,83),(64,10,29),"Stripe",1.9)


def custom(name):
    if name=="Cabinet":
        box((0,0,97),(56,107,194),"Teal",6)
        box((31,0,112),(8,97,136),"Hardware",2.1)
        box((36,2,101),(11,72,55),"Weapon",1.9)
        for y in (-26,-12,3,18,32): box((35,y,126),(12,7,8),"ColdSignal",1)
        for z in (30,38,46,54): box((34,10,z),(8,46,2.3),"Oxide",.48)
        box((0,0,5),(62,109,10),"Hardware",1.83)
        box((35,-29,149),(8,16,13),"Stripe",1.45)
    elif name=="Skid":
        for y in (-37,0,37): box((0,y,6),(121,17,12),"Oxide",1.3)
        for x in (-49,-26,0,26,49): box((x,0,15),(19,92,5.5),"Cargo",1.15)
        for y in (-43,43): box((0,y,12),(123,6,10),"Hardware",1)
    else:
        material={"YardSign":"YardMark","PumpSign":"PumpMark","FreightSign":"FreightMark"}[name]
        widths={"YardSign":300,"PumpSign":430,"FreightSign":270}
        width=widths[name]
        height=width/3.1
        box((0,0,0),(9,width+5,height+6),"Hardware",1.5)
        bpy.ops.mesh.primitive_plane_add(size=2)
        obj=bpy.context.object
        obj.location.x=.048
        # Map the plate horizontally across its face, from the viewer's left to right.
        for vert in obj.data.vertices:
            x,y=vert.co.x,vert.co.y
            vert.co=(0,x*width*.005,y*height*.005)
        obj.data.materials.append(mat(material))
        if name in ("YardSign","FreightSign"):
            foot=154 if name=="YardSign" else 264
            top=height*.43
            for y in (-width*.43,width*.43):
                box((-1,y,-(foot+top)*.5),(10,10,foot-top),"Hardware",1.3)


def bake(name):
    groups=defaultdict(list)
    for obj in bpy.context.scene.objects:
        if obj.type!="MESH":
            continue
        mesh=obj.data
        mesh.calc_loop_triangles()
        matrix=obj.matrix_world
        normals=matrix.to_3x3().inverted().transposed()
        uv=mesh.uv_layers.active
        for tri in mesh.loop_triangles:
            key=mesh.materials[tri.material_index].name.split(".")[0] if mesh.materials else "Hardware"
            material=MATERIALS.index(key) if key in MATERIALS else 5
            for loop in tri.loops:
                co=matrix @ mesh.vertices[mesh.loops[loop].vertex_index].co
                no=(normals @ mesh.corner_normals[loop].vector).normalized()
                tex=uv.data[loop].uv if uv else (0,0)
                groups[material].extend((*co,*no,tex[0],1-tex[1]))
    with (PROJECT/"assets/meshes"/f"{name}.mesh").open("wb") as out:
        out.write(struct.pack("<I",len(groups)))
        for material,verts in groups.items():
            out.write(struct.pack("<II",material,len(verts)//8))
            out.write(struct.pack(f"<{len(verts)}f",*verts))
    print(name,sum(len(group)//8 for group in groups.values()))


def reset():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)


if __name__=="__main__":
    for path in sorted((UE/"RawAssets/Meshes").glob("*.fbx")):
        reset()
        bpy.ops.import_scene.fbx(filepath=str(path))
        adorn(path.stem)
        bake(path.stem)
    for name in ("Cabinet","Skid","YardSign","PumpSign","FreightSign"):
        reset()
        custom(name)
        bake(name)
