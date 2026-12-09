"""Bake original, periodic PBR maps and joined scenery for the V39 art pass."""
from pathlib import Path
import math
import struct

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ASSETS = Path(__file__).resolve().parents[1]/"assets"
SIZE = 512
Y, X = np.mgrid[:SIZE,:SIZE].astype(np.float32)/SIZE
RNG = np.random.default_rng(390203)


def ease(lo, hi, x):
    t = np.clip((x-lo)/(hi-lo),0,1)
    return t*t*(3-2*t)


def value_noise(cells_x, cells_y=None):
    cells_y = cells_y or cells_x
    points = RNG.random((cells_y,cells_x),dtype=np.float32)
    x,y = X*cells_x,Y*cells_y
    ix,iy = x.astype(int),y.astype(int)
    u,v = ease(0,1,x-ix),ease(0,1,y-iy)
    nx,ny = (ix+1)%cells_x,(iy+1)%cells_y
    return ((1-u)*points[iy,ix]+u*points[iy,nx])*(1-v) + ((1-u)*points[ny,ix]+u*points[ny,nx])*v


def cells(count, jitter=.32):
    x,y = count*X,count*Y
    ix,iy = x.astype(int),y.astype(int)
    points = RNG.uniform(.5-jitter,.5+jitter,(2,count,count)).astype(np.float32)
    palette = RNG.random((count,count),dtype=np.float32)
    nearest = np.full_like(x,100)
    second = np.full_like(x,100)
    family = np.zeros_like(x)
    fx,fy=np.zeros_like(x),np.zeros_like(x)
    for dy in (-1,0,1):
        for dx in (-1,0,1):
            cx,cy=ix+dx,iy+dy
            lookup = cy%count,cx%count
            u,v=x-cx-points[0][lookup],y-cy-points[1][lookup]
            d = u*u+v*v
            wins = d<nearest
            second = np.where(wins,nearest,np.minimum(d,second))
            nearest = np.where(wins,d,nearest)
            family = np.where(wins,palette[lookup],family)
            fx,fy=np.where(wins,u,fx),np.where(wins,v,fy)
    return np.sqrt(nearest),np.sqrt(second)-np.sqrt(nearest),family,fx,fy


def mix(a,b,t):
    a,b=np.asarray(a,dtype=np.float32),np.asarray(b,dtype=np.float32)
    return a+(b-a)*np.asarray(t,dtype=np.float32)[...,None]


def stitch(data,margin=12):
    """Feather the repeat edge on all channels, leaving the interior texture unaltered."""
    data=np.array(data,dtype=np.float32,copy=True)
    channels=(1,)*(data.ndim-1)
    weight=(1-ease(1,margin,np.arange(margin,dtype=np.float32))).reshape((margin,)+channels)
    for axis in (0,1):
        view=np.moveaxis(data,axis,0)
        lower,upper=view[:margin].copy(),view[-margin:][::-1].copy()
        middle=(lower+upper)*.5
        view[:margin]=lower*(1-weight)+middle*weight
        view[-margin:]=(upper*(1-weight)+middle*weight)[::-1]
    return data


def texture(name, color, height, roughness, metal, ao, wrap=True):
    def neighbors(axis):
        return np.roll(height,-1,axis)-np.roll(height,1,axis) if wrap else np.gradient(height,axis=axis)*2
    if wrap:
        height=stitch(height)
    normal=np.stack((-neighbors(1),-neighbors(0),np.ones_like(height)),axis=-1)
    mask=np.stack([np.broadcast_to(c,height.shape) for c in (roughness,metal,ao)],axis=-1)
    if wrap:
        normal=stitch(normal)
        mask=stitch(mask)
        color=stitch(color)
    normal/=np.linalg.norm(normal,axis=-1,keepdims=True)
    for layer,data in (("Base",color),("Normal",(normal*.5+.5)*255),("Packed",mask*255)):
        im=Image.fromarray(np.rint(np.clip(data,0,255)).astype(np.uint8))
        im.save(ASSETS/"tex"/f"{name}_{layer}.png",optimize=True)


def pavement():
    coarse,wet,grain,pits=value_noise(5),value_noise(16,8),value_noise(187),value_noise(117)
    _,border,_,_,_=cells(13)
    crack=(1-ease(.003,.042,border))*ease(.49,.79,value_noise(9))
    spall=ease(.63,.85,value_noise(37))*ease(.35,.73,coarse)
    pit=ease(.68,.92,pits)*ease(.34,.68,grain)
    tone=.23*coarse+.23*wet+.39*grain+.15*pits
    concrete=mix((79,77,67),(190,181,158),tone)
    concrete*=1-.31*crack[...,None]-.28*pit[...,None]
    concrete=mix(concrete,(156,137,109),spall*.48)
    texture("Concrete",concrete,1.32*grain+.28*wet-.83*crack-.95*pit-.53*spall,.69+wet*.16,0,.94-.22*pit-.16*crack)

    r,border,family,_,_=cells(96)
    gravel=ease(.16,.29,border)*(1-ease(.35,.69,r))
    cracks=crack*.71
    color=mix((39,42,43),(106,103,92),tone+.45*gravel*family)
    color*=1-.35*cracks[...,None]
    texture("Ground",color,.65*grain+.88*gravel-.55*cracks,.78+.13*coarse,0,.88+.1*wet-.19*cracks)


def scree():
    r,edge,family,fx,fy=cells(23,.38)
    grit=value_noise(144)
    stone=ease(.015,.16,edge)
    facets=.48+np.clip(1.7*fx-.62*fy,-.48,.48)
    dirt=mix((51,45,34),(111,100,78),value_noise(11)*.53+.32*grit)
    mineral=mix((64,64,57),(160,151,128),.16+.51*family+.23*facets+.14*grit)
    ballast=mix(dirt,mineral,stone)
    height=4.15*stone*(.52+family*.61)-1.65*r+.44*grit
    texture("Ballast",ballast,height,.78+grit*.18,0,.66+.33*stone)
    patches=value_noise(7)
    dust=ease(.23,.82,patches)
    silt=mix(mix((71,63,49),(130,112,86),dust*.63+grit*.28),mineral,.08+.24*stone*(1-dust))
    texture("Silt",silt,.22*height+1.03*grit,.76+.16*patches,0,.85+.12*grit)

    warped=Y + .028*np.sin(X*math.tau*3)+.009*np.sin(X*math.tau*9)
    strata=.5+.5*np.sin(warped*math.tau*18)
    color=mix((55,54,48),(169,163,142),.18+.35*patches+.21*strata+.22*grit)
    seams=(1-ease(.04,.17,edge))*ease(.52,.81,patches)
    color*=1-.29*seams[...,None]
    texture("Shale",color,1.3*strata+.93*grit-.81*seams,.69+.25*grit,0,.90+.09*strata-.16*seams)


def coating(name, paint, under, tendency):
    cloud,drips,grain=value_noise(12,17),value_noise(43,7),value_noise(158)
    _,areas,_,_,_=cells(38)
    chip=ease(.54-tendency,.84-tendency,cloud*.50+drips*.36+grain*.14)
    scratches=(1-ease(.021,.085,areas))*ease(.58,.81,value_noise(15,23))
    wear=np.clip(chip+scratches*.63,0,1)
    surface=mix(np.array(paint)*.64,np.array(paint)*1.20,.31*cloud+.31*grain+.33*drips)
    oxide=mix(np.array(under)*.59,np.array(under)*1.19,.49*grain+.39*drips)
    bright=ease(.71,.94,grain)*ease(.39,.67,wear)
    color=mix(surface,oxide,wear)
    color=mix(color,(170,165,148),bright*.53)
    texture(name,color,.5*grain-.71*wear-.46*scratches,.47+.31*wear+.13*grain,.49*(1-wear),.94-.19*wear)


def tread():
    # Alternating raised rhombi arranged as a periodic rolled plate pattern.
    px,py=X*8,Y*8
    parity=(px.astype(int)+py.astype(int))%2
    x,y=(px%1-.5),(py%1-.5)
    u=(x+y)*.7071
    v=(x-y)*.7071
    long=np.where(parity==0,u,v)
    short=np.where(parity==0,v,u)
    diamond=1-ease(.67,1.05,np.abs(long)/.35+np.abs(short)/.14)
    dirt,grain=value_noise(9),value_noise(137)
    metal=mix((51,59,63),(119,125,122),dirt*.39+grain*.21+diamond*.19)
    metal=mix(metal,(115,89,65),ease(.64,.89,dirt)*.25)
    texture("TreadSteel",metal,1.47*diamond+.32*grain,.59+.14*dirt-.13*diamond,.46+.35*diamond,.91+.08*diamond)


def natural_and_cloth():
    grain=value_noise(117)
    needle=ease(.39,.74,value_noise(45,137))
    spruce=mix((33,53,43),(106,129,77),.36*value_noise(8)+.34*needle+.19*grain)
    texture("FirCanopy",spruce,1.08*needle+.58*grain,.73+.19*grain,0,.78+.2*needle)
    grass=mix((54,67,30),(166,150,84),.26*value_noise(9)+.59*value_noise(53,7)+.13*grain)
    texture("SaltGrass",grass,.54*grain+.58*value_noise(98,11),.68+.25*grain,0,.87+.11*grain)
    weave=np.cos(X*math.tau*64)*(.62+.38*np.cos(Y*math.tau*64))+.44*np.cos(Y*math.tau*64)
    for name,low,hi in (("GuardTwill",(38,57,57),(98,121,116)),("SalvageCanvas",(66,48,34),(152,124,86))):
        sun=value_noise(8)
        color=mix(low,hi,.18+.36*sun+.19*grain+.095*weave)
        texture(name,color,.72*weave+.49*grain,.72+.19*sun,0,.89+.1*sun)


def badge_texture():
    panel=Image.new("RGB",(SIZE,SIZE),(26,45,46))
    d=ImageDraw.Draw(panel)
    d.rectangle((21,48,491,464),fill=(30,68,69),outline=(174,187,158),width=11)
    d.rectangle((39,63,473,168),fill=(211,150,62))
    for i in range(35,461,57):
        d.polygon(((i,64),(i+26,64),(i-4,107),(i-28,107)),fill=(51,53,47))
    regular="/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    def text(x,y,message,size,fill):
        try:
            font=ImageFont.truetype(regular,size)
        except OSError:
            font=ImageFont.load_default(size=size)
        d.text((x,y),message,font=font,fill=fill,anchor="lt")
    text(56,118,"TIDE CONTROL",44,(33,45,43))
    text(51,203,"BAY 04",106,(221,222,179))
    text(59,374,"AUTHORIZED SERVICE",31,(187,202,181))
    wear=value_noise(43)*value_noise(130)
    rgb=np.asarray(panel,dtype=np.float32)
    texture("BayLabel",mix(rgb,(109,93,63),ease(.26,.67,wear)*.50),.56*wear,.72,.09,.99,wrap=False)


def draw_mesh(name, groups):
    with (ASSETS/"meshes"/f"{name}.mesh").open("wb") as out:
        out.write(struct.pack("<I",len(groups)))
        for material,values in groups.items():
            out.write(struct.pack("<II",material,len(values)//8))
            out.write(np.asarray(values,dtype="<f4").tobytes())


class Mesh:
    def __init__(self):
        self.groups={}

    def tri(self,mat,a,b,c,uv=None,normals=None):
        p=np.asarray((a,b,c),dtype=np.float64)
        n=np.cross(p[1]-p[0],p[2]-p[0])
        length=np.linalg.norm(n)
        if length < 1e-8:
            return
        n/=length
        if uv is None:
            axis=int(np.argmax(np.abs(n)))
            uv=p[:,[j for j in range(3) if j!=axis]]*.74
        if normals is None:
            normals=(n,n,n)
        slot=self.groups.setdefault(mat,[])
        for point,normal,tex in zip(p,normals,uv):
            slot.extend((*point,*normal,*tex))

    def quad(self,mat,a,b,c,d,uv=None,normals=None):
        self.tri(mat,a,b,c,uv[:3] if uv else None,normals[:3] if normals else None)
        self.tri(mat,a,c,d,[uv[i] for i in (0,2,3)] if uv else None,
                 [normals[i] for i in (0,2,3)] if normals else None)

    def box(self,mat,center,size):
        center,a=np.asarray(center),np.asarray(size)*.5
        for axis in range(3):
            u,v=(axis+1)%3,(axis+2)%3
            for sign in (-1,1):
                corners=[]
                for i,j in ((-1,-1),(1,-1),(1,1),(-1,1)):
                    point=np.zeros(3)
                    point[axis]=sign*a[axis]
                    point[u]=i*a[u]
                    point[v]=j*sign*a[v]
                    corners.append(point+center)
                self.quad(mat,*corners)

    def save(self,name):
        draw_mesh(name,self.groups)


def pipe():
    mesh=Mesh()
    divisions=16
    rings=((-0.5,.57),(-.483,.62),(-.451,.62),(-.434,.50),
           (.434,.50),(.451,.62),(.483,.62),(.5,.57))
    def ring_point(x,r,a):
        return (x,math.cos(a)*r,math.sin(a)*r)
    for j,((a,ra),(b,rb)) in enumerate(zip(rings,rings[1:])):
        mat=2 if j==3 else 5
        for i in range(divisions):
            ang=math.tau*i/divisions
            end=math.tau*(i+1)/divisions
            n0=np.array(((ra-rb)/(b-a),math.cos(ang),math.sin(ang)))
            n1=np.array(((ra-rb)/(b-a),math.cos(end),math.sin(end)))
            n0/=np.linalg.norm(n0)
            n1/=np.linalg.norm(n1)
            mesh.quad(mat,ring_point(a,ra,ang),ring_point(a,ra,end),ring_point(b,rb,end),ring_point(b,rb,ang),
                      ((a+.5,i/divisions),(a+.5,(i+1)/divisions),(b+.5,(i+1)/divisions),(b+.5,i/divisions)),
                      (n0,n1,n1,n0))
    for end in (-.5,.5):
        for i in range(divisions):
            a,b=(math.tau*j/divisions for j in (i,i+1))
            edge=[ring_point(end,.57,t) for t in (a,b)]
            mesh.tri(5,(end,0,0),*edge[::1 if end>0 else -1])
    groups={m:mesh.groups[m] for m in (2,5)}
    draw_mesh("PipeSpool",groups)


def fittings():
    shutter=Mesh()
    shutter.box(3,(0,0,0),(.78,1.,.99))
    for j in range(17):
        shutter.box(5,(-.433,0,-.469+j*.0586),(.134,.98,.0155))
        shutter.box(3,(-.415,0,-.435+j*.0586),(.138,.98,.042))
    shutter.box(21,(-.079,0,-.48),(.82,1.,.042))
    shutter.save("BayShutter")

    lamp=Mesh()
    lamp.box(5,(0,0,.015),(.51,.31,.23))
    lamp.box(3,(-.16,0,-.098),(.089,.322,.083))
    lamp.box(3,(.16,0,-.098),(.089,.322,.083))
    lamp.box(11,(0,0,-.101),(.318,.231,.052))
    for j in range(-2,3):
        lamp.box(5,(j*.073,0,-.130),(.020,.275,.023))
    lamp.save("WorkLamp")

    sign=Mesh()
    sign.quad(23,(-.012,-.64,-.44),(-.012,-.64,.44),(-.012,.64,.44),(-.012,.64,-.44),
              ((1,1),(1,0),(0,0),(0,1)))
    sign.box(5,(.038,0,0),(.086,1.31,.904))
    sign.save("BayBadge")


def pine():
    mesh=Mesh()
    sides=7
    # Zigzag edge silhouettes keep needles legible at a distance without transparent cards.
    rings=[]
    for z,r in ((-.19,.155),(.42,.134),(1.94,.093),(4.18,.048),(6.2,.009)):
        rings.append([(.043*z+math.cos(i*math.tau/sides)*r,.037*z+math.sin(i*math.tau/sides)*r,z)
                      for i in range(sides)])
    for lower,upper in zip(rings,rings[1:]):
        for j in range(sides):
            k=(j+1)%sides
            mesh.quad(3,lower[j],lower[k],upper[k],upper[j])
    for level in range(9):
        z=1.16+level*.53
        reach=1.53*(1-level/10.5)**.89
        trunk=np.array((.043*z,.037*z,z))
        for branch in range(5):
            a=math.tau*branch/5+level*1.23+RNG.uniform(-.22,.22)
            length=reach*RNG.uniform(.71,1.16)
            axis=np.array((math.cos(a),math.sin(a),0.0))
            side=np.array((-axis[1],axis[0],0.0))
            tip=trunk+axis*length+np.array((0,0,RNG.uniform(-.05,.20)))
            crown=trunk+axis*(length*.29)+np.array((0,0,.366*length))
            edge=[trunk]+[trunk+axis*(distance*length)+side*(width*length) for distance,width in
                          ((.33,-.26),(.47,-.18),(.60,-.22),(.78,-.10))]
            edge+= [tip]+[trunk+axis*(distance*length)+side*(width*length) for distance,width in
                          ((.77,.13),(.61,.23),(.46,.17),(.31,.25))]
            for i in range(len(edge)):
                mesh.tri(24,crown,edge[i],edge[(i+1)%len(edge)])
    draw_mesh("Windbreak",{m:mesh.groups[m] for m in (24,3)})


def salvage_hood():
    # Keep the original face mask and goggle hardware, replacing the hard-shell profile.
    original=(ASSETS/"meshes"/"Helmet.mesh").read_bytes()
    offset=4
    mask={}
    for _ in range(struct.unpack_from("<I",original)[0]):
        material,verts=struct.unpack_from("<II",original,offset)
        offset+=8
        if material in (7,6,2):
            mask[material]=np.frombuffer(original,dtype="<f4",count=verts*8,offset=offset).tolist()
        offset+=verts*32
    mesh=Mesh()
    n=20
    rings=[]
    for z,x,y,rx,ry in ((.017,-.021,.003,.105,.116),(.064,-.032,0,.119,.125),(.127,-.044,-.007,.105,.105),
                       (.178,-.055,-.008,.077,.076),(.202,-.071,-.004,.036,.040)):
        rings.append([(x+math.cos(i*math.tau/n)*rx,y+math.sin(i*math.tau/n)*ry,z+.011*math.cos(i*math.tau/n))
                      for i in range(n)])
    for lower,upper in zip(rings,rings[1:]):
        for i in range(n):
            j=(i+1)%n
            mesh.quad(20,lower[i],lower[j],upper[j],upper[i])
    for i in range(n):
        mesh.tri(20,rings[-1][i],rings[-1][(i+1)%n],(-.076,0,.207))
    for i in range(n):
        a,b=i*math.tau/n,(i+1)*math.tau/n
        def scarf(t,z,r): return (-.017+math.cos(t)*r,math.sin(t)*r,z+.009*math.sin(t*3))
        mesh.quad(20,scarf(a,-.165,.086),scarf(b,-.165,.086),scarf(b,-.092,.111),scarf(a,-.092,.111))
    mask[20]=mesh.groups[20]
    draw_mesh("SalvageHood",mask)


if __name__=="__main__":
    pavement()
    scree()
    coating("Teal",(79,129,125),(131,87,49),.052)
    coating("Oxide",(132,78,54),(102,68,41),.13)
    coating("Hardware",(116,125,125),(129,105,81),.012)
    tread()
    natural_and_cloth()
    badge_texture()
    pipe()
    fittings()
    pine()
    salvage_hood()
