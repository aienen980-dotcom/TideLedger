"""Pack Poly Haven CC0 art for TideRenderer. Supply the downloaded asset folders."""
from pathlib import Path
import sys
from PIL import Image, ImageDraw, ImageFont
import numpy as np
sys.dont_write_bytecode=True
from joined_assets import Mesh, stitch

assets=Path(__file__).resolve().parents[1]/"assets"
root=Path(sys.argv[1])
scene_materials=(
    ("RailAsphalt","worn_asphalt",768),
    ("RailConcrete","concrete_wall_003",768),
    ("RailSheet","rusty_corrugated_iron",640),
    ("RailVerge","grass_path_3",640),
    ("RailBrick","factory_brick",768),
    ("RailFloor","damaged_concrete_floor",768),
)
object_materials=(
    ("YardDrum","barrel_03",512),
    ("YardDolly","hand_truck",640),
    ("YardRack","worn_metal_rack",512),
    ("YardBarrier","concrete_road_barrier_02",640),
    ("YardCrate","wooden_crate_02",640),
)

def read(paths,size):
    return Image.open(next(iter(paths))).convert("RGB").resize((size,size),Image.Resampling.LANCZOS)

def convert(output,base,normal,arm,repeat=False):
    if repeat:
        def edge(image):
            return Image.fromarray(np.rint(stitch(np.asarray(image),margin=12)).astype(np.uint8))
        base,normal,arm=map(edge,(base,normal,arm))
    folder=assets/"tex"
    base.save(folder/f"{output}_Base.png",optimize=True)
    normal.save(folder/f"{output}_Normal.png",optimize=True)
    ao,rough,metal=arm.split()
    Image.merge("RGB",(rough,metal,ao)).save(folder/f"{output}_Packed.png",optimize=True)

for tag,name,size in scene_materials:
    folder=root/name
    convert(tag,read(folder.glob("Diffuse.*"),size),
            read(folder.glob("nor_gl.*"),size),read(folder.glob("arm.*"),size),repeat=True)
for tag,name,size in object_materials:
    folder=root/name/"textures"
    convert(tag,read(folder.glob("*_diff_1k.*"),size),
            read(folder.glob("*_nor_gl_1k.*"),size),read(folder.glob("*_arm_1k.*"),size))

# An original sign, textured as a used enamel plate.
plate=Image.new("RGB",(768,384),(46,58,60))
d=ImageDraw.Draw(plate)
d.rounded_rectangle((14,15,752,368),radius=13,fill=(44,65,58),outline=(155,162,139),width=10)
d.rectangle((40,39,725,119),fill=(187,150,73))
d.rectangle((40,123,725,129),fill=(89,89,67))
for x,y in ((29,29),(737,29),(29,353),(737,353)):
    d.ellipse((x-5,y-5,x+5,y+5),fill=(107,104,85),outline=(45,48,39))
def ink(pos,value,size,color):
    try:
        font=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",size)
    except OSError:
        font=ImageFont.load_default(size=size)
    d.text(pos,value,font=font,fill=color,anchor="lt")
ink((59,64),"TIDE RAIL WORKS",35,(40,54,45))
ink((53,165),"S2  /  WHEEL SHOP",57,(213,212,172))
ink((58,286),"LOADING AND INSPECTION",24,(178,193,172))
rng=np.random.default_rng(40204)
rgb=np.asarray(plate,dtype=np.float32).copy()
rgb-=rng.uniform(0,15,rgb.shape[:2])[...,None]
rgb=np.clip(rgb,0,255).astype(np.uint8)
convert("RailSign",Image.fromarray(rgb),Image.new("RGB",plate.size,(128,128,255)),Image.new("RGB",plate.size,(245,164,35)))
sign=Mesh()
sign.quad(36,(-.014,-1.40,-.66),(-.014,-1.40,.66),(-.014,1.40,.66),(-.014,1.40,-.66),
          ((1,1),(1,0),(0,0),(0,1)))
sign.box(5,(.032,0,0),(.077,2.84,1.35))
sign.save("RailSign")

# Ankled diamond mesh uses thin solid ribbons so no alpha mask is required.
wire=Mesh()
for sign in (-1,1):
    for j in range(-12,25):
        y0=j*.162
        y1=y0+sign*1.93
        t0,t1=sorted(((0-y0)/(y1-y0),(3.27-y0)/(y1-y0)))
        a,b=max(0,t0),min(1,t1)
        if a>=b: continue
        x=sign*.009
        p=np.array((x,y0+(y1-y0)*a-1.635,.10+1.93*a))
        q=np.array((x,y0+(y1-y0)*b-1.635,.10+1.93*b))
        width=np.array((0,.0032,-sign*.0032))
        wire.quad(5,p-width,q-width,q+width,p+width)
for y in (-1.64,1.64):
    wire.box(5,(0,y,1.09),(.070,.078,2.19))
    wire.box(1,(0,y,.09),(.19,.21,.21))
for z in (.10,2.05):
    wire.box(5,(0,0,z),(.052,3.30,.052))
wire.save("RailFence")


def bake_sky(path):
    """Read standard scanline RGBE and encode a compact square-root RGB sky."""
    with path.open("rb") as image:
        for line in image:
            if not line.strip():
                break
        y,rows,x,cols=image.readline().split()
        rows,cols=int(rows),int(cols)
        if (y,x)!=(b"-Y",b"+X"):
            raise ValueError("Unexpected RGBE image orientation")
        field=np.empty((rows,cols,4),np.uint8)
        for j in range(rows):
            marker=image.read(4)
            if len(marker)!=4 or marker[:2]!=b"\x02\x02" or int.from_bytes(marker[2:],"big")!=cols:
                raise ValueError("Invalid Radiance scanline")
            for c in range(4):
                i=0
                while i<cols:
                    tag=image.read(1)
                    if not tag or tag[0]==0:
                        raise ValueError("Invalid Radiance RLE packet")
                    count=tag[0]
                    if count>128:
                        count-=128
                        pixel=image.read(1)
                        field[j,i:i+count,c]=pixel[0]
                    else:
                        field[j,i:i+count,c]=np.frombuffer(image.read(count),dtype=np.uint8)
                    i+=count
        power=field[:,:,3].astype(np.int32)-136
        rgb=np.ldexp(field[:,:,:3].astype(np.float32)+.5,power[:,:,None])
        rgb[field[:,:,3]==0]=0
        upper=rgb[:rows//2] @ np.array((.2126,.7152,.0722))
        peak=np.unravel_index(np.argmax(upper),upper.shape)
        natural=.5+np.arctan2(-.46,-.39)/(2*np.pi)
        rgb=np.roll(rgb,int(natural*cols)-peak[1],axis=1)
        reference=max(.00001,np.percentile(upper,90))
        curve=np.sqrt(np.clip(rgb*(.68/(3.2*reference)),0,1))
        Image.fromarray(np.rint(curve*255).astype(np.uint8)).save(assets/"tex"/"RailSky.png",optimize=True)

bake_sky(root/"kloppenheim_03_puresky"/"kloppenheim_03_puresky.hdr")


# Crossed distant cards preserve the photographed tree's silhouette with four triangles.
folder=assets/"tex"
cards=Image.new("RGBA",(1024,512))
for index in range(2):
    cards.paste(Image.open(root/"fir_cards"/f"RailFir-{index}.png").convert("RGBA"),(index*512,0))
cards.save(folder/"RailFoliage_Base.png",optimize=True)
Image.new("RGB",cards.size,(128,128,255)).save(folder/"RailFoliage_Normal.png")
Image.new("RGB",cards.size,(226,0,239)).save(folder/"RailFoliage_Packed.png")
mast=Mesh()
mast.quad(37,(-3.5,0,-.20),(3.5,0,-.20),(3.5,0,6.8),(-3.5,0,6.8),
          ((.002,.997),(.498,.997),(.498,.003),(.002,.003)))
mast.quad(37,(0,-3.5,-.20),(0,3.5,-.20),(0,3.5,6.8),(0,-3.5,6.8),
          ((.502,.997),(.998,.997),(.998,.003),(.502,.003)))
mast.save("RailFir")
