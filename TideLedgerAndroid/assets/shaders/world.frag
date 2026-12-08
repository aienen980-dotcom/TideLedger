#version 300 es
precision highp float;
in vec3 vWorld,vNormal;
in vec2 vUv;
in vec4 vLight;
layout(location=0) out vec4 pixel;
uniform sampler2D uColor,uMask,uBump,uDepth,uPhotoSky,uDetailTex;
uniform sampler2D uAsphalt,uAsphaltMask,uAsphaltBump,uSoil,uSoilMask,uSoilBump;
uniform vec3 uEye,uTint,uFacility,uSurvey,uRelay;
uniform float uStorm,uDark,uRough,uMetal,uEmission,uWorldUV,uTexture,uShadows,uViewModel,uTime,uDetail,uShadowTexel,uExposure;
uniform float uActor,uFacilityOn;
uniform float uHdr,uSoftShadow,uFlashGain,uDetailLayer;
uniform vec3 uFlashPos,uFlashColor;
uniform int uMaterial,uMap;
const vec3 sun=vec3(-0.39,-0.46,0.795);

struct Surface {
    vec3 color;
    vec3 normal;
    vec3 mask;
};

float patchField(vec2 p){
    vec2 f=fract(p),cell=floor(p);
    f=f*f*(3.0-2.0*f);
    vec4 dots=vec4(dot(cell,vec2(127.1,311.7)))+vec4(0.0,127.1,311.7,438.8);
    vec4 h=fract(sin(dots)*43758.547);
    return mix(mix(h.x,h.y,f.x),mix(h.z,h.w,f.x),f.y);
}

float blendWeight(vec3 normal,int axis){
    return pow(abs(normal[axis]),5.0);
}

vec3 reorient(vec3 n,vec3 dx,vec3 dy,vec2 ux,vec2 uy,vec3 sampleN){
    float det=ux.x*uy.y-ux.y*uy.x;
    if(abs(det)<.00000001) return n;
    vec3 tangent=(dx*uy.y-dy*ux.y)*sign(det);
    vec3 bitangent=(dy*ux.x-dx*uy.x)*sign(det);
    tangent-=n*dot(n,tangent);
    float length2=dot(tangent,tangent);
    if(length2<.00000001) return n;
    tangent*=inversesqrt(length2);
    vec3 crossAxis=cross(n,tangent);
    bitangent=crossAxis*(dot(crossAxis,bitangent)<0.0?-1.0:1.0);
    return normalize(n*max(.34,sampleN.z)+(tangent*sampleN.x+bitangent*sampleN.y)*.71);
}

Surface sampleSurface(sampler2D colorMap,sampler2D maskMap,sampler2D normalMap,
                      vec3 n,vec2 uv,vec2 ux,vec2 uy,vec3 dx,vec3 dy){
    Surface result;
    vec4 albedo=textureGrad(colorMap,uv,ux,uy);
    if(uMaterial==37&&albedo.a<.37) discard;
    result.color=pow(albedo.rgb,vec3(2.16));
    result.mask=vec3(uRough,uMetal,1.0);
    result.normal=n;
    float detailRange=1.0-smoothstep(48.0,92.0,length(uEye-vWorld));
    if(uDetail>.1&&detailRange>.02){
        result.mask=textureGrad(maskMap,uv,ux,uy).rgb;
        vec3 bump=textureGrad(normalMap,uv,ux,uy).rgb*2.0-1.0;
        result.normal=reorient(n,dx,dy,ux,uy,vec3(bump.xy*uDetail,bump.z));
        // A high-frequency detail sheet adds the wear/aggregate scale that the
        // 1-2 m albedo tile cannot carry. Sampled in world space so props and
        // terrain share the same grain.
        if(uDetailLayer>.5&&uMaterial!=37&&uMaterial!=10){
            vec3 n0=result.normal;
            vec3 tangent=abs(n0.z)>.72?normalize(cross(n0,vec3(0,1,0))):normalize(cross(n0,vec3(0,0,1)));
            vec3 bitangent=cross(n0,tangent);
            vec2 duv=(abs(n0.z)>.72?vWorld.xy:(abs(n0.x)>.72?vWorld.yz:vWorld.xz))*3.15;
            vec4 detail=texture(uDetailTex,duv);
            vec2 dn=detail.xy*2.0-1.0;
            result.normal=normalize(n0+(tangent*dn.x+bitangent*dn.y)*.20*uDetail);
            result.color*=mix(1.0,.80,detail.b*.62);
            result.mask.r=mix(result.mask.r,.76,detail.a*.42);
        }
    }
    return result;
}

Surface tile(vec3 n,vec2 uv,vec2 ux,vec2 uy,vec3 dx,vec3 dy){
    return sampleSurface(uColor,uMask,uBump,n,uv,ux,uy,dx,dy);
}

Surface blendSurface(Surface a,Surface b,float coverage){
    return Surface(mix(a.color,b.color,coverage),
                   normalize(mix(a.normal,b.normal,coverage)),mix(a.mask,b.mask,coverage));
}

vec2 plane(vec3 v,int axis){
    return axis==0?v.yz:axis==1?v.xz:v.xy;
}

float materialScale(){
    if(uMaterial==0) return .38;
    if(uMaterial==1) return .39;
    if(uMaterial==2||uMaterial==3) return .49;
    if(uMaterial==5) return .58;
    if(uMaterial==21) return 1.35;
    if(uMaterial==22) return .50;
    if(uMaterial==17) return .55;
    if(uMaterial==25) return .43;
    if(uMaterial==26) return .54;
    if(uMaterial==27) return .47;
    if(uMaterial==28) return .37;
    if(uMaterial==29) return .56;
    if(uMaterial==30) return .44;
    return .48;
}

// Smooth value noise with two octaves; used for wet masks so puddles read as
// organic shapes instead of the bilinear cell grid of patchField.
float valueNoise(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.0-2.0*f);
    float a=fract(sin(dot(i,vec2(127.1,311.7)))*43758.5453);
    float b=fract(sin(dot(i+vec2(1,0),vec2(127.1,311.7)))*43758.5453);
    float c=fract(sin(dot(i+vec2(0,1),vec2(127.1,311.7)))*43758.5453);
    float d=fract(sin(dot(i+vec2(1,1),vec2(127.1,311.7)))*43758.5453);
    return mix(mix(a,b,f.x),mix(c,d,f.x),f.y);
}
float organic(vec2 p){
    return valueNoise(p)*.62+valueNoise(p*2.13+vec2(5.2,1.3))*.26+valueNoise(p*4.41+vec2(-3.1,7.7))*.12;
}

// The photo sky is also the reflection probe for puddles: the same lat-long
// projection the sky pass uses, so standing water mirrors the actual clouds.
vec3 photoSky(vec3 dir){
    dir=normalize(dir);
    vec2 uv=vec2(fract(atan(dir.y,dir.x)*(1.0/6.2831853)+.5),
                 acos(clamp(dir.z,-1.0,1.0))*(1.0/3.1415927));
    vec3 raw=texture(uPhotoSky,uv).rgb;
    vec3 photo=raw*raw*3.2;
    float grey=dot(photo,vec3(.2126,.7152,.0722));
    photo=mix(photo,grey*vec3(.91,1.01,1.11),uStorm*.69);
    return photo*(1.0-.42*uStorm);
}

vec2 groundVariation(vec2 p){
    return vec2(patchField(p*.137+vec2(4.3,2.9)),patchField(p*.123+vec2(-3.1,9.1)))-.5;
}

Surface projectedTile(vec3 n,vec2 uv,vec2 ux,vec2 uy,vec3 dx,vec3 dy,float variation){
    Surface base=tile(n,uv,ux,uy,dx,dy);
    if(variation>.001){
        // Two incommensurate sizes keep the formwork stains from repeating
        // in rows, while all three PBR layers share their second projection.
        mat2 turn=mat2(.61,.23,-.23,.61);
        Surface alternate=tile(n,turn*uv+vec2(6.71,-3.17),turn*ux,turn*uy,dx,dy);
        return blendSurface(base,alternate,variation);
    }
    return base;
}

Surface scenicSurface(vec3 n,vec3 dx,vec3 dy){
    vec3 w=vec3(blendWeight(n,0),blendWeight(n,1),blendWeight(n,2));
    w/=max(.0001,w.x+w.y+w.z);
    w=smoothstep(vec3(.012),vec3(.98),w);
    w/=max(.0001,w.x+w.y+w.z);
    float scale=materialScale();
    vec3 p=vWorld;
    // Keep brick courses, panel ribs and tread rows aligned. Only the irregular
    // scans use a continuous, world-space offset to hide their repeat cadence.
    if(uMaterial==0||uMaterial==25) p.xy+=groundVariation(p.xy)*.81;
    // Low-frequency coordinate warp breaks the exact 2-3 m repeat on walls and
    // roads without visibly bending brick courses.
    if(uMaterial==1||uMaterial==25||uMaterial==26||uMaterial==27||uMaterial==29||uMaterial==30){
        vec2 warp=vec2(organic(p.xy*.052+vec2(3.1,7.7)),
                       organic(p.xy*.047+vec2(-2.3,4.9)))-.5;
        p.xy+=warp*1.15;
    }
    if(uMaterial==1||uMaterial==17||uMaterial==22||uMaterial==26||uMaterial==30){
        p+=vec3(groundVariation(p.xy+p.z*vec2(.61,-.33)),
                patchField(p.xz*.13+p.y*.09)-.5)*.74;
    }
    p*=scale;
    vec3 px=dFdx(p),py=dFdy(p);
    float variation=0.0;
    if(uMaterial==1||uMaterial==26){
        float near=1.0-smoothstep(22.0,49.0,length(vWorld-uEye));
        variation=near*(.32+.33*patchField(vWorld.xy*.176+vWorld.z*.13));
    }
    int major=w.x>=w.y&&w.x>=w.z?0:w.y>=w.z?1:2;
    // Most structural faces need a single projection. Rounded faces and slopes
    // blend projections, using world gradients to keep the mip and normal continuous.
    if(w[major]>.99999) return projectedTile(n,plane(p,major),plane(px,major),plane(py,major),dx,dy,variation);
    Surface surface=Surface(vec3(0),vec3(0),vec3(0));
    for(int axis=0;axis<3;axis++){
        if(w[axis]<=0.0) continue;
        Surface layer=projectedTile(n,plane(p,axis),plane(px,axis),plane(py,axis),dx,dy,variation);
        surface.color+=layer.color*w[axis];
        surface.mask+=layer.mask*w[axis];
        surface.normal+=layer.normal*w[axis];
    }
    surface.normal=normalize(surface.normal);
    // A second, incommensurate brick/concrete projection breaks the remaining
    // 2.6 m repeat; mixed at low weight it reads as patched masonry, not a
    // visible rotated pattern.
    if((uMaterial==29||uMaterial==26)&&uDetail>.85){
        vec3 p2=p*.78+vec3(4.3,7.1,2.9);
        vec3 px2=dFdx(p2),py2=dFdy(p2);
        Surface alt=projectedTile(n,plane(p2,major),plane(px2,major),plane(py2,major),dx,dy,0.0);
        float macro=organic(vWorld.xy*.043+vWorld.z*.031);
        surface=blendSurface(surface,alt,.16+.14*macro);
    }
    return surface;
}

float distanceTo(vec2 p,vec2 a,vec2 b){
    vec2 d=b-a;
    float k=clamp(dot(p-a,d)/max(.001,dot(d,d)),0.0,1.0);
    return length(p-a-k*d);
}

float rectangle(vec2 p,vec2 center,vec2 extent){
    vec2 edge=abs(p-center)-extent;
    return 1.0-smoothstep(-1.05,1.9,max(edge.x,edge.y));
}

float reservoirEdge(vec2 p,float centerY,float halfY){
    vec2 edge=abs(p-vec2(.40,centerY))-vec2(53.1,halfY);
    return abs(max(edge.x,edge.y));
}

Surface landscape(vec3 geometric,vec3 dx,vec3 dy,vec2 uv,vec2 ux,vec2 uy,out float coverage){
    vec2 p=vWorld.xy;
    float macro=organic(p*.085);
    float grit=organic(p*.27+vec2(1.7,5.8));
    float trailWidth=2.4+grit*1.18;
    vec2 turn=mix(uFacility.xy,uSurvey.xy,.56)+vec2(uMap==2?-12.0:12.0,2.1);
    float track=min(distanceTo(p,uFacility.xy,turn),distanceTo(p,turn,uSurvey.xy));
    track=min(track,distanceTo(p,uRelay.xy,uSurvey.xy));
    float trail=(1.0-smoothstep(1.2,trailWidth,track))*.72;
    float yard=0.0;
    vec2 edgeNoise=(vec2(macro,grit)-.5)*1.40;
    if(uMap==0){
        yard=max(rectangle(p+edgeNoise,vec2(-54,-51),vec2(26,12)),
                 rectangle(p+edgeNoise,vec2(4,-13),vec2(30,17)));
    }else if(uMap==1){
        // South inspection street. The north edge meets the built curb. The
        // opposite shoulder breaks into the ground along a noisy edge.
        float ends=abs(p.x+47.5)-37.0+edgeNoise.x;
        float verge=-54.77-p.y+(grit-.5)*.68;
        float curb=p.y+48.58;
        float street=(1.0-smoothstep(-.45,1.0,max(ends,verge)))*
                     (1.0-smoothstep(-.13,.39,curb));
        yard=max(street,rectangle(p+edgeNoise,vec2(39,-51),vec2(48,9.6)));
    }else{
        yard=max(rectangle(p+edgeNoise,vec2(0,-34),vec2(61,7.8)),
                 rectangle(p+edgeNoise,vec2(0,7.16),vec2(61,3.7)));
    }
    coverage=max(yard,trail)*smoothstep(.59,.91,geometric.z);
    float pavementScale=uMap==1?.43:.38;
    Surface asphalt;
    if(coverage>.001){
        asphalt=sampleSurface(uAsphalt,uAsphaltMask,uAsphaltBump,geometric,
                              uv*pavementScale,ux*pavementScale,uy*pavementScale,dx,dy);
        asphalt.color*=.74+.45*macro;
        if(uMap==1){
            // Service street wear: dusty edges, two tyre ruts, patched asphalt and
            // rain-filled potholes. The street runs along x at y≈-51.7.
            float edge=smoothstep(1.5,3.15,abs(p.y+51.65));
            asphalt.color*=mix(1.0,1.14,edge);
            float rut=exp(-pow((p.y+51.05)*2.6,2.0))+exp(-pow((p.y+52.38)*2.6,2.0));
            asphalt.color*=1.0-.12*rut;
            float dampRut=rut*smoothstep(.35,.86,uStorm);
            asphalt.mask.r=mix(asphalt.mask.r,.52,dampRut*.55);
            float patchMask=smoothstep(.58,.78,organic(p*.31+vec2(9.1,2.2)));
            asphalt.color=mix(asphalt.color,asphalt.color*vec3(.78,.84,.74),patchMask*.52);
            float pothole=smoothstep(.72,.86,organic(p*.53+vec2(-4.2,6.7)))*
                          smoothstep(.18,.72,uStorm);
            asphalt.color=mix(asphalt.color,vec3(.038,.032,.026),pothole*.62);
            asphalt.mask.r=mix(asphalt.mask.r,.16,pothole*.72);
            asphalt.color*=1.0-.10*pothole;
        }
        if(coverage>=.999) return asphalt;
    }
    Surface soil=sampleSurface(uSoil,uSoilMask,uSoilBump,geometric,
                               uv*.48,ux*.48,uy*.48,dx,dy);
    float grass=smoothstep(.43,.78,macro+.18*grit)*smoothstep(.53,.93,geometric.z);
    vec3 dry=uMap==2?vec3(.73,.86,.70):uMap==1?vec3(.83,.88,.76):vec3(.76,.90,.72);
    soil.color*=mix(vec3(1.05,1.03,1.01),dry,grass)*(.67+.52*macro);
    soil.mask.r=mix(soil.mask.r,.91,grass*.30);
    if(uMap==1){
        // Ragged green verge and wet gravel shoulder south of the inspection street.
        float south=smoothstep(-54.5,-58.0,p.y);
        float clump=organic(p*vec2(.33,.21)+vec2(4.7,1.1));
        float green=south*pow(clump,2.1)*.82;
        soil.color=mix(soil.color,soil.color*vec3(.52,.76,.35)+vec3(.02,.05,.012),green);
        soil.mask.r=mix(soil.mask.r,.82,green*.42);
        float shoulder=smoothstep(-54.15,-55.05,p.y)*(1.0-smoothstep(-55.1,-57.2,p.y));
        soil.color*=mix(1.0,.86,shoulder*.7);
        soil.mask.r=mix(soil.mask.r,.94,shoulder*.35);
    }
    if(coverage<=.001) return soil;
    return blendSurface(soil,asphalt,coverage);
}

float masonryDamp(vec3 n){
    float vertical=1.0-smoothstep(.34,.78,abs(n.z));
    float stain=patchField(vWorld.xy*.18+vWorld.z*.30);
    float foot=(1.0-smoothstep(.04,.51+stain*.68,vWorld.z))*vertical*.41;
    if(uMap==2){
        vec2 p=vWorld.xy;
        float edge=min(reservoirEdge(p,-8.45,11.05),reservoirEdge(p,22.0,10.30));
        float nearWater=(1.0-smoothstep(.58,1.82,edge))*
                        (1.0-smoothstep(-.53,.31, vWorld.z+stain*.21));
        foot=max(foot,nearWater*vertical*.83);
    }
    return foot;
}

float masonryRunoff(vec3 n){
    float vertical=1.0-smoothstep(.31,.74,abs(n.z));
    vec2 p=vWorld.xy;
    float grain=patchField(p*vec2(2.55,2.35)+vec2(.23,-.16)*vWorld.z);
    float drips=smoothstep(.47,.83,grain)*patchField(p*.26+vWorld.z*.31);
    return vertical*drips;
}

float rainRing(vec2 p,float t){
    vec2 g=p*2.35;
    vec2 cell=floor(g);
    vec2 f=fract(g)-.5;
    float h=fract(sin(dot(cell,vec2(127.1,311.7)))*43758.5453);
    float phase=fract(t*.62+h);
    float d=length(f);
    return exp(-pow((d-phase*.52)*9.5,2.))*(1.-phase);
}

float wetRipple(vec2 p,float t){
    return rainRing(p*.82,t)*.62+rainRing(p*1.17+vec2(7.1,3.4),t*1.21)*.30;
}

vec3 localLight(vec3 center,vec3 color,vec3 n,float strength){
    vec3 delta=center-vWorld;
    float range2=dot(delta,delta);
    if(range2>920.0) return vec3(0);
    float falloff=pow(max(0.0,1.0-range2/920.0),2.0)*strength/(1.0+range2*.13);
    return color*falloff*max(.08,dot(n,delta*inversesqrt(max(range2,.00001))));
}

float shadow(){
    if(uShadows<.5||uViewModel>.5) return 1.0;
    vec3 p=vLight.xyz/vLight.w*.5+.5;
    if(p.x<.008||p.x>.992||p.y<.008||p.y>.992||p.z<0.0||p.z>1.0) return 1.0;
    float c=max(0.0,dot(normalize(vNormal),sun));
    float bias=mix(.00119,.00043,c);
    if(uMaterial==16||uMaterial==18||uMaterial==24) bias+=.00015;
    float z=p.z-bias;
    float r=uShadowTexel*(uDetail>.8?1.25:1.02);
    float o=2.0*step(z,texture(uDepth,p.xy).r);
    o+=step(z,texture(uDepth,p.xy+vec2(-r*.93,-r*.52)).r);
    o+=step(z,texture(uDepth,p.xy+vec2( r*.57,-r*.91)).r);
    o+=step(z,texture(uDepth,p.xy+vec2(-r*.53, r*.97)).r);
    o+=step(z,texture(uDepth,p.xy+vec2( r*.98, r*.65)).r);
    float soft=0.0;
    if(uSoftShadow>.25){
        // Medium quality: compact 2-tap penumbra. High/ultra: full ring.
        float r2=r*1.9;
        o+=.7*step(z,texture(uDepth,p.xy+vec2(-r2*.97, r2*.24)).r);
        o+=.7*step(z,texture(uDepth,p.xy+vec2( r2*.28, r2*.96)).r);
        soft=2.0;
        if(uSoftShadow>.75){
            o+=.7*step(z,texture(uDepth,p.xy+vec2( r2*.87,-r2*.49)).r);
            o+=.7*step(z,texture(uDepth,p.xy+vec2(-r2*.42,-r2*.91)).r);
            o+=.7*step(z,texture(uDepth,p.xy+vec2(-r2*.66, r2*.75)).r);
            o+=.7*step(z,texture(uDepth,p.xy+vec2( r2*.67, r2*.74)).r);
            soft=6.0;
        }
    }
    float edge=min(min(p.x,p.y),min(1.0-p.x,1.0-p.y));
    return mix(1.0,o/(soft>0.0?6.0+soft*.7:6.0),smoothstep(.015,.13,edge));
}

vec3 lamps(vec3 n){
    vec3 lamp=vec3(0);
    if(uMap==1){
        lamp+=localLight(vec3(-75,40,7.4),vec3(1.,.52,.24),n,3.1);
        lamp+=localLight(vec3(58,-36,5.1),vec3(1.,.69,.46),n,4.5);
        if(vWorld.x>-73.0&&vWorld.x<-40.0&&vWorld.y>-52.5&&vWorld.y<-37.0){
            lamp+=localLight(vec3(-65.7,-43.35,4.03),vec3(1.,.65,.37),n,1.27);
            lamp+=localLight(vec3(-59.8,-43.35,4.03),vec3(1.,.71,.54),n,1.01);
            lamp+=localLight(vec3(-53.8,-43.35,4.03),vec3(.70,.85,1.),n,1.43);
            lamp+=localLight(vec3(-47.5,-43.35,4.03),vec3(1.,.60,.33),n,1.19);
        }
    }else if(uMap==2){
        lamp+=localLight(vec3(-65,-36,3.8),vec3(.65,.9,1.),n,2.4);
        lamp+=localLight(vec3(68,3,4.1),vec3(.53,.81,.94),n,4.4);
    }else{
        lamp+=localLight(vec3(-64,-39,4.8),vec3(1.,.60,.32),n,3.5);
        lamp+=localLight(vec3(-64,-51,5.7),vec3(1.,.74,.46),n,4.2);
        lamp+=localLight(vec3(17,-12,5.1),vec3(1.,.52,.23),n,4.3);
        lamp+=localLight(vec3(-10,10.2,5.2),vec3(.36,.66,.98),n,3.8);
    }
    float forward=uMap==2?-1.0:1.0;
    lamp+=localLight(uFacility+vec3(forward*3.15,0,.87),vec3(1.,.68,.37),n,.33+3.6*uFacilityOn);
    lamp+=localLight(uFacility+vec3(-forward*.85,-2.30,.72),vec3(1.,.64,.32),n,.69+1.28*uFacilityOn);
    lamp+=localLight(uSurvey+vec3(.0,.70,3.18),vec3(.69,.88,1.),n,1.28);
    return lamp;
}

vec3 tonemap(vec3 color){
    color=max(vec3(0),color);
    return pow(clamp((color*(2.15*color+.08))/(color*(2.04*color+.51)+.147),0.0,1.0),vec3(.455));
}

void main(){
    vec3 geometric=normalize(vNormal);
    bool vegetation=uMaterial==18||uMaterial==24||uMaterial==37;
    if(vegetation&&!gl_FrontFacing) geometric=-geometric;
    vec3 dx=dFdx(vWorld),dy=dFdy(vWorld);
    vec2 ux=dFdx(vUv),uy=dFdy(vUv);
    Surface surface=Surface(vec3(1),geometric,vec3(uRough,uMetal,1.0));
    float pavement=0.0;
    if(uMaterial==16||uMaterial==22){
        vec2 terrainUv=vWorld.xy+groundVariation(vWorld.xy)*.81;
        vec2 terrainX=dFdx(terrainUv),terrainY=dFdy(terrainUv);
        if(uMaterial==16) surface=landscape(geometric,dx,dy,terrainUv,terrainX,terrainY,pavement);
        else {
            // Evaluate projection derivatives before entering the varying edge branch.
            surface=scenicSurface(geometric,dx,dy);
            if(vUv.x<.999){
                vec3 groundNormal=normalize(mix(vec3(0,0,1),geometric,clamp(vUv.x,0.0,1.0)));
                Surface verge=landscape(groundNormal,dx,dy,terrainUv,terrainX,terrainY,pavement);
                surface=blendSurface(verge,surface,smoothstep(.0,.96,vUv.x));
            }
        }
    }else if(uTexture>.5){
        if(uWorldUV>.5) surface=scenicSurface(geometric,dx,dy);
        else surface=tile(geometric,vUv,ux,uy,dx,dy);
    }
    vec3 n=surface.normal;
    vec3 base=surface.color*uTint;
    float rough=surface.mask.r,metal=surface.mask.g,ao=surface.mask.b;
    float wet=0.0;
    float rippleLight=0.0;
    if(uMaterial==1||uMaterial==26||uMaterial==29){
        float damp=masonryDamp(geometric);
        float runoff=masonryRunoff(geometric);
        base*=mix(vec3(1),vec3(.52,.65,.58),damp);
        base*=1.0-runoff*.28;
        rough=mix(rough,.59,damp*.68);
    }
    if((uMaterial==0||uMaterial==1||uMaterial==16||uMaterial==21||uMaterial==22||uMaterial==25||uMaterial==26)&&uDetail>.1&&uStorm>.22){
        // Warped two-scale noise: broad wet fields with a ragged damp edge, then
        // smaller standing pools. Both edges are smooth, so no rectangle seams.
        vec2 q=vWorld.xy;
        q+=(vec2(organic(q*.055+vec2(1.7,4.3)),organic(q*.061+vec2(8.2,-2.1)))-.5)*2.4;
        float pools=organic(q*.20+vec2(2.7,8.1))*.76+organic(q*.47+vec2(-1.3,5.4))*.24;
        pools=mix(pools,organic(q*.31+vec2(9.7,-3.3)),.38);
        float puddleEdge=smoothstep(.40,.68,pools+.13*(organic(q*1.7)-.5));
        float wetField=puddleEdge*smoothstep(.22,.84,uStorm)*smoothstep(.55,.93,geometric.z);
        float wetRim=smoothstep(.10,.45,wetField)*(1.0-smoothstep(.45,.86,wetField));
        wet=wetField;
        if(uMap==1&&uMaterial==16&&vWorld.x>-85.0&&vWorld.x<-10.0&&vWorld.y<-48.0&&vWorld.y>-56.0){
            float wobble=(organic(vWorld.xy*.9+vec2(1.3,-4.1))-.5)*.42;
            float drain=exp(-abs(vWorld.y+48.60+wobble)*1.24)+
                        exp(-abs(vWorld.y+54.58+wobble*1.2)*1.50);
            wet=clamp(wet+drain*pools*uStorm*pavement*.22,0.0,1.0);
        }
        rough=mix(rough,.17,wet*.78);
        rough=mix(rough,.50,wetRim*.42);
        base*=1.0-.31*smoothstep(.05,.55,wet);
        // Falling rain breaks up the puddle normals into expanding rings.
        if(wet>.02&&uDetail>.1){
            vec2 rp=vWorld.xy;
            float fade=1.0-smoothstep(7.0,26.0,length(uEye-vWorld));
            float r0=wetRipple(rp,uTime)*fade;
            float rx=wetRipple(rp+vec2(.30,0.0),uTime)*fade;
            float ry=wetRipple(rp+vec2(0.0,.30),uTime)*fade;
            n=normalize(n+vec3(rx-r0,ry-r0,0.0)*wet*.38);
            rippleLight=r0;
        }
    }
    // Large-scale patina breaks up the brick / concrete repeat on big facades.
    if((uMaterial==29||uMaterial==26)&&uDetail>.85){
        float soot=organic(vWorld.xy*.028+vWorld.z*vec2(.041,-.037));
        base*=mix(1.0,.68,soot*.62);
        base*=mix(1.0,1.10,organic(vWorld.xy*.073+vec2(7.3,1.9))*.55);
    }
    // Fuel and oil patches: darker, glossier ground where vehicles stood.
    if(uMaterial==0||uMaterial==16||uMaterial==22||uMaterial==25){
        float oil=smoothstep(.64,.80,organic(vWorld.xy*.16+vec2(3.7,9.2)))*
                  smoothstep(.30,.62,organic(vWorld.xy*.055+vec2(-1.3,4.1)));
        base*=1.0-.34*oil; rough=mix(rough,.13,oil*.65);
    }
    // Rust bleeding down from metal fixings.
    if(uMaterial==2||uMaterial==3||uMaterial==4||uMaterial==5||uMaterial==21||uMaterial==28){
        float rust=masonryRunoff(geometric);
        base=mix(base,vec3(.21,.09,.05),rust*.46);
        base*=1.0-.16*rust; rough=mix(rough,.78,rust*.42);
    }
    if(uMaterial==7||uMaterial==19||uMaterial==20){
        rough=max(rough,.66);
        base*=mix(1.0,.88,uStorm);
    }
    if(uMaterial==10){
        vec2 p=vWorld.xy;
        float chop=.75+uStorm*.58;
        n=normalize(vec3(.052*sin(p.x*1.12+p.y*.54+uTime*1.07)*chop,
            .039*cos(p.y*.96-p.x*.31-uTime*.93)*chop,1.0));
        wet=1.0;
        float shore=0.0;
        if(uMap==2){
            float edgeX=53.1-abs(p.x-.40);
            float edgeY=max(11.05-abs(p.y+8.45),10.30-abs(p.y-22.0));
            shore=1.0-smoothstep(.08,2.65,min(edgeX,edgeY));
        }
        base=mix(vec3(.022,.063,.079),vec3(.039,.092,.089),shore*.70);
        rough=.17;
    }
    vec3 view=normalize(uEye-vWorld);
    float wetFresnel=pow(1.0-max(0.0,dot(n,view)),4.0);
    float dusk=smoothstep(.09,.96,uDark);
    vec3 sky=mix(vec3(.42,.57,.69),vec3(.115,.185,.30),dusk);
    vec3 direct=mix(vec3(1.69,1.48,1.18),vec3(.64,.38,.23),dusk)*(1.0-.64*uStorm);
    float industrial=0.0;
    float indoors=0.0;
    float windowLight=0.0;
    if(uMap==1){
        industrial=rectangle(vWorld.xy,vec2(-50.0,-49.6),vec2(35.0,16.0));
        vec2 p=vWorld.xy;
        indoors=smoothstep(-69.06,-68.64,p.x)*(1.0-smoothstep(-44.0,-43.63,p.x))*
            smoothstep(-47.12,-46.3,p.y)*(1.0-smoothstep(-39.92,-39.73,p.y))*
            (1.0-smoothstep(4.50,4.82,vWorld.z));
        float entry=min(length((p-vec2(-61.15,-47.19))*vec2(.75,1)),
                        length((p-vec2(-50.3,-47.19))*vec2(.85,1)));
        windowLight=1.0-smoothstep(.55,5.18,entry);
        sky=mix(sky,sky*vec3(.70,.79,.87),industrial*.74);
        direct=mix(direct,direct*vec3(1.03,.96,.85),industrial*.8);
    }
    float occlusion=shadow();
    float facing=max(0.0,dot(n,sun));
    float above=clamp(.5+.5*n.z,0.0,1.0);
    vec3 bounce=vec3(.19,.14,.095)*(1.0-above);
    vec3 ambient=(sky*mix(.235,.74,above)+bounce*.92)*mix(.36,1.0,ao);
    ambient*=mix(1.0,mix(.28,.66,windowLight),indoors*.93);
    vec3 light=ambient+direct*(.035+.965*facing)*mix(.12,1.0,occlusion)+lamps(n)*1.02;
    if(uFlashGain>0.0) light+=localLight(uFlashPos,uFlashColor,n,uFlashGain);
    if(uViewModel>.5){
        light+=mix(vec3(.235,.215,.19),vec3(.15,.155,.16),industrial);
        if(uMaterial==5||uMaterial==2||uMaterial==6){
            base=mix(base,base*vec3(.61,.62,.57),industrial*.67);
            rough=mix(rough,max(rough,.52),industrial*.44);
        }
    }
    if(uActor>.5) light+=sky*.13+bounce*.37;
    if(vegetation) light+=sky*.075+direct*.057*abs(dot(n,sun));
    float gloss=clamp(rough,.10,1.0);
    vec3 halfDir=normalize(sun+view);
    float spec=pow(max(0.0,dot(halfDir,n)),mix(142.0,7.0,gloss))*(1.0-gloss);
    float rim=pow(1.0-max(0.0,dot(n,view)),4.0);
    vec3 reflectance=mix(vec3(.043),mix(vec3(.20),base,.63),metal);
    vec3 color=base*light*(1.0-metal*.44)+direct*reflectance*spec*occlusion+
               sky*(reflectance*.30+rim*(.035+metal*.12))*mix(.63,1.0,ao);
    color+=sky*wet*(.022+.19*rim)+base*uEmission;
    vec3 refl=reflect(-view,n);
    refl.z=abs(refl.z);
    color+=photoSky(refl)*wetFresnel*wet*.44+direct*wet*rippleLight*.035;
    if(uMaterial==16) color+=wet*pavement*sky*(.018+.20*pow(rim,.85));
    if(uMaterial==10){
        float ripple=sin(vWorld.x*1.29+vWorld.y*.86+uTime*.89)*sin(vWorld.y*.67-uTime*.88);
        color+=sky*(.07+.17*rim)*(1.0+.34*ripple*uDetail);
    }
    if((uMaterial>=13&&uMaterial<=15)||uMaterial==23||uMaterial==36) color+=base*.18;
    float dist=length(uEye-vWorld);
    float heightFog=exp(-max(0.0,(vWorld.z+uEye.z)*.5)*.058);
    float fog=1.0-exp(-dist*(.00185+.0058*uStorm)*(.46+.86*heightFog));
    vec3 air=mix(vec3(.218,.310,.386),vec3(.080,.116,.184),dusk);
    // Looking toward the sun warms and brightens the haze; away from it the air stays cold.
    float sunFog=pow(max(0.0,dot(normalize(vWorld-uEye),sun)),3.0);
    air=mix(air,air*vec3(1.26,1.03,.82),sunFog*.46);
    color=mix(color,air,min(.96,fog)*(1.0-uViewModel));
    vec3 lit=color*uExposure;
    if(uHdr>.5) pixel=vec4(lit,1.0);
    else pixel=vec4(tonemap(lit),1.0);
}
