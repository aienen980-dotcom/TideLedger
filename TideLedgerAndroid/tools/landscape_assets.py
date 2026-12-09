"""Build original district materials and lightweight OpenGL ES scenery meshes."""
from pathlib import Path
import math
import struct

import numpy as np
from PIL import Image


ASSETS = Path(__file__).resolve().parents[1] / "assets"
RNG = np.random.default_rng(18017)
SIZE = 512


def tile_noise(cells):
    values = RNG.random((cells, cells), dtype=np.float32)
    u = np.arange(SIZE, dtype=np.float32) * cells / SIZE
    base = u.astype(np.int32)
    f = u - base
    f = f * f * (3 - 2 * f)
    nxt = (base + 1) % cells
    ab = values[base[:, None], base] * (1 - f) + values[base[:, None], nxt] * f
    cd = values[nxt[:, None], base] * (1 - f) + values[nxt[:, None], nxt] * f
    return ab * (1 - f[:, None]) + cd * f[:, None]


def texture(name, low, high, hardness, buried, woven=False):
    coarse, medium, dense = tile_noise(6), tile_noise(31), tile_noise(109)
    grain = RNG.random((SIZE, SIZE), dtype=np.float32)
    tone = np.clip(.22 * coarse + .42 * medium + .24 * dense + .12 * grain,0,1)
    color = np.array(low) + tone[..., None] * (np.array(high) - low)
    height = (.55 * medium + .30 * dense + .15 * grain) * hardness
    if woven:
        y, x = np.mgrid[:SIZE,:SIZE]
        warp = np.cos(x*math.tau/8)
        weft = np.cos(y*math.tau/8)
        weave = warp*.56 + weft*np.where((x//4+y//4)%2==0,.52,-.32)
        color *= 1+.10*weave[...,None]
        height += weave*.058
    dx = (np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)) * 1.48
    dy = (np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)) * 1.48
    normal = np.stack((-dx,-dy,np.ones_like(dx)),axis=-1)
    normal /= np.linalg.norm(normal,axis=2,keepdims=True)
    roughness = np.clip(buried + .17*tone - .06*coarse, .25, .98)
    mask = np.stack((roughness,np.zeros_like(tone),.70+.29*tone),axis=-1)
    for layer, data in (("Base",color),("Normal",(normal*.5+.5)*255),("Packed",mask*255)):
        Image.fromarray(np.rint(np.clip(data,0,255)).astype(np.uint8)).save(ASSETS/"tex"/f"{name}_{layer}.png",optimize=True)


class Mesh:
    def __init__(self):
        self.groups = {}

    def triangle(self, material, a, b, c):
        a,b,c = map(np.asarray,(a,b,c))
        normal = np.cross(b-a,c-a)
        mag = np.linalg.norm(normal)
        if mag < 1e-8:
            return
        normal /= mag
        out = self.groups.setdefault(material, [])
        for p in (a,b,c):
            uv = (p[0]*.66+p[2]*.29,p[1]*.66+p[2]*.31)
            out.extend((*p,*normal,*uv))

    def rings(self, material, rings):
        for lower, upper in zip(rings,rings[1:]):
            for i in range(len(lower)):
                j=(i+1)%len(lower)
                self.triangle(material,lower[i],lower[j],upper[j])
                self.triangle(material,lower[i],upper[j],upper[i])

    def save(self, name):
        with (ASSETS/"meshes"/f"{name}.mesh").open("wb") as out:
            out.write(struct.pack("<I",len(self.groups)))
            for material,data in self.groups.items():
                out.write(struct.pack("<II",material,len(data)//8))
                out.write(np.asarray(data,dtype="<f4").tobytes())


def rock():
    m=Mesh()
    segments=11
    angles=[math.tau*i/segments for i in range(segments)]
    ridge=RNG.uniform(.70,1.21,segments)
    rings=[]
    for z,radius,x,y in ((-.10,.55,0,0),(.15,.57,.05,-.02),(.47,.39,-.025,.02),(.71,.26,-.11,.07),(.88,.11,-.18,.08)):
        rings.append([(x+math.cos(a)*radius*ridge[i],y+math.sin(a)*radius*ridge[i],
                       z+RNG.uniform(-.065,.05)) for i,a in enumerate(angles)])
    m.rings(17,rings)
    for i in range(segments):
        m.triangle(17,rings[-1][i],rings[-1][(i+1)%segments],(-.17,.08,.93))
    m.save("ShaleOutcrop")


def blade(mesh,x,y,width,h,angle,sway):
    right=np.array((math.cos(angle),math.sin(angle),0))
    base=np.array((x,y,-.015))
    mid=base+np.array((sway*math.sin(angle),sway*math.cos(angle),h*.58))
    top=base+np.array((1.78*sway*math.sin(angle),1.78*sway*math.cos(angle),h))
    a,b=base-right*width,base+right*width
    c,d=mid-right*width*.58,mid+right*width*.58
    mesh.triangle(18,a,b,c);mesh.triangle(18,b,d,c);mesh.triangle(18,c,d,top)


def grass():
    m=Mesh()
    for _ in range(42):
        theta=RNG.uniform(0,math.tau)
        distance=RNG.uniform(.03,.62)
        blade(m,math.cos(theta)*distance,math.sin(theta)*distance,RNG.uniform(.015,.043),
              RNG.uniform(.20,.77),theta,RNG.uniform(.08,.27))
    m.save("SaltGrass")


def windbreak():
    m=Mesh()
    sides=10
    angles=[i*math.tau/sides for i in range(sides)]
    def ring(x,y,z,r):
        return [(x+r*math.cos(a),y+r*math.sin(a),z) for a in angles]
    # Wind-shaped shoreline conifer with a crooked stem and layered silhouettes.
    m.rings(17,[ring(0,0,-.04,.16),ring(0,0,1.09,.105),ring(.18,.13,2.80,.068),ring(.45,.17,4.88,.013)])
    for idx in range(8):
        z=1.02+idx*.43
        radius=1.26-idx*.126
        twist=idx*.63
        root=.105*idx
        rim=[]
        for j,a in enumerate(angles):
            skew=a+twist
            r=radius*(.68 if j%2 else 1)*RNG.uniform(.83,1.13)
            rim.append((root+math.cos(skew)*r,.13+math.sin(skew)*r,z+RNG.uniform(-.22,.19)))
        inner=ring(root,.13,z+.38+radius*.32,radius*.24)
        m.rings(18,[ring(root,.13,z-.14,radius*.15),rim,inner])
        for j in range(sides):
            m.triangle(18,inner[j],inner[(j+1)%sides],(root+.12,.13,z+.69))
    m.save("Windbreak")


def casing(mesh, material, center, size, chamfer):
    x,y,z = center
    a,b,c = np.asarray(size)*.5
    rings = []
    for dz, scale in ((-c,.77),(-c+chamfer,1),(c-chamfer,1),(c,.77)):
        rim = ((a-chamfer,-b),(a,-b+chamfer),(a,b-chamfer),(a-chamfer,b),
               (-a+chamfer,b),(-a,b-chamfer),(-a,-b+chamfer),(-a+chamfer,-b))
        rings.append([(x+i*scale,y+j*scale,z+dz) for i,j in rim])
    mesh.rings(material,rings)
    for i in range(8):
        j=(i+1)%8
        mesh.triangle(material,rings[-1][i],rings[-1][j],(x,y,z+c))
        mesh.triangle(material,rings[0][j],rings[0][i],(x,y,z-c))


def role_kits():
    guard=Mesh()
    casing(guard,5,(-.273,.188,.133),(.181,.105,.272),.018)
    casing(guard,6,(-.290,.191,.282),(.116,.087,.055),.012)
    casing(guard,2,(-.284,.188,.436),(.022,.022,.260),.004)
    casing(guard,19,(.207,-.062,.177),(.072,.186,.061),.014)
    for y in (-.126,-.060,.006):
        casing(guard,5,(.247,y,.176),(.026,.028,.042),.006)
    casing(guard,9,(-.016,-.278,.174),(.129,.051,.042),.009)
    guard.save("StationGuardKit")

    salvager=Mesh()
    casing(salvager,20,(-.323,0,.212),(.22,.39,.131),.028)
    casing(salvager,20,(-.325,0,.272),(.19,.34,.070),.019)
    for y in (-.119,.119):
        casing(salvager,6,(-.332,y,.263),(.205,.030,.092),.009)
    casing(salvager,3,(.010,-.205,-.056),(.152,.082,.185),.016)
    casing(salvager,5,(.006,-.217,.048),(.126,.074,.036),.008)
    casing(salvager,9,(.083,-.222,-.068),(.015,.049,.091),.004)
    salvager.save("WreckSalvagerKit")


if __name__ == "__main__":
    texture("Silt",(59,57,47),(147,139,119),.71,.77)
    texture("Shale",(51,57,58),(161,159,142),.94,.69)
    texture("SaltGrass",(44,55,31),(154,152,82),.45,.73)
    rock()
    grass()
    windbreak()
    texture("GuardTwill",(33,45,46),(88,106,105),.37,.74,woven=True)
    texture("SalvageCanvas",(65,51,34),(157,125,82),.49,.77,woven=True)
    role_kits()
