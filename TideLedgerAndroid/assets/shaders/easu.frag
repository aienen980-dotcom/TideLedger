#version 300 es
precision highp float;
// FSR 1 EASU (Edge-Adaptive Spatial Upsampling), adapted to GLES 3 from the
// MIT-licensed FidelityFX FSR 1 algorithm/reference port.
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform sampler2D uLdr;
uniform vec2 uInputResolution;
uniform vec2 uOutputResolution;

vec3 easuLoad(vec2 p) {
    return texture(uLdr, clamp(p, vec2(0.0), vec2(1.0))).rgb;
}

void easuCon(out vec4 c0,out vec4 c1,out vec4 c2,out vec4 c3,
             vec2 inViewport,vec2 inSize,vec2 outSize) {
    c0=vec4(inViewport.x/outSize.x,inViewport.y/outSize.y,
            .5*inViewport.x/outSize.x-.5,.5*inViewport.y/outSize.y-.5);
    c1=vec4(1.0,1.0,1.0,-1.0)/inSize.xyxy;
    c2=vec4(-1.0,2.0,1.0,2.0)/inSize.xyxy;
    c3=vec4(0.0,4.0,0.0,0.0)/inSize.xyxy;
}

void easuTap(inout vec3 aC,inout float aW,vec2 off,vec2 dir,vec2 len,
             float lob,float clp,vec3 c) {
    vec2 v=vec2(dot(off,dir),dot(off,vec2(-dir.y,dir.x)));
    v*=len;
    float d2=min(dot(v,v),clp);
    float wB=.4*d2-1.0;
    float wA=lob*d2-1.0;
    wB=1.5625*wB*wB-.5625;
    wA=wA*wA;
    float w=wB*wA;
    aC+=c*w;
    aW+=w;
}

void easuSet(inout vec2 dir,inout float len,float w,
             float lA,float lB,float lC,float lD,float lE) {
    float lenX=max(abs(lD-lC),abs(lC-lB));
    float dirX=lD-lB;
    dir.x+=dirX*w;
    lenX=clamp(abs(dirX)/lenX,0.0,1.0);
    lenX*=lenX;
    len+=lenX*w;
    float lenY=max(abs(lE-lC),abs(lC-lA));
    float dirY=lE-lA;
    dir.y+=dirY*w;
    lenY=clamp(abs(dirY)/lenY,0.0,1.0);
    lenY*=lenY;
    len+=lenY*w;
}

void easu(out vec3 pix,vec2 ip,vec4 c0,vec4 c1,vec4 c2,vec4 c3) {
    vec2 pp=ip*c0.xy+c0.zw;
    vec2 fp=floor(pp);
    pp-=fp;
    vec2 p0=fp*c1.xy+c1.zw;
    vec2 p1=p0+c2.xy;
    vec2 p2=p0+c2.zw;
    vec2 p3=p0+c3.xy;
    vec4 off=vec4(-.5,.5,-.5,.5)*c1.xxyy;
    vec3 bC=easuLoad(p0+off.xw); float bL=bC.g+.5*(bC.r+bC.b);
    vec3 cC=easuLoad(p0+off.yw); float cL=cC.g+.5*(cC.r+cC.b);
    vec3 iC=easuLoad(p1+off.xw); float iL=iC.g+.5*(iC.r+iC.b);
    vec3 jC=easuLoad(p1+off.yw); float jL=jC.g+.5*(jC.r+jC.b);
    vec3 fC=easuLoad(p1+off.yz); float fL=fC.g+.5*(fC.r+fC.b);
    vec3 eC=easuLoad(p1+off.xz); float eL=eC.g+.5*(eC.r+eC.b);
    vec3 kC=easuLoad(p2+off.xw); float kL=kC.g+.5*(kC.r+kC.b);
    vec3 lC=easuLoad(p2+off.yw); float lL=lC.g+.5*(lC.r+lC.b);
    vec3 hC=easuLoad(p2+off.yz); float hL=hC.g+.5*(hC.r+hC.b);
    vec3 gC=easuLoad(p2+off.xz); float gL=gC.g+.5*(gC.r+gC.b);
    vec3 oC=easuLoad(p3+off.yz); float oL=oC.g+.5*(oC.r+oC.b);
    vec3 nC=easuLoad(p3+off.xz); float nL=nC.g+.5*(nC.r+nC.b);
    vec2 dir=vec2(0.0);
    float len=0.0;
    easuSet(dir,len,(1.0-pp.x)*(1.0-pp.y),bL,eL,fL,gL,jL);
    easuSet(dir,len,pp.x*(1.0-pp.y),cL,fL,gL,hL,kL);
    easuSet(dir,len,(1.0-pp.x)*pp.y,fL,iL,jL,kL,nL);
    easuSet(dir,len,pp.x*pp.y,gL,jL,kL,lL,oL);
    vec2 dir2=dir*dir;
    float dirR=dir2.x+dir2.y;
    bool zro=dirR<(1.0/32768.0);
    dirR=inversesqrt(dirR);
    dirR=zro?1.0:dirR;
    dir.x=zro?1.0:dir.x;
    dir*=vec2(dirR);
    len*=.5;
    len*=len;
    float stretch=dot(dir,dir)/(max(abs(dir.x),abs(dir.y)));
    vec2 len2=vec2(1.0+(stretch-1.0)*len,1.0-.5*len);
    float lob=.5-.29*len;
    float clp=1.0/lob;
    vec3 min4=min(min(fC,gC),min(jC,kC));
    vec3 max4=max(max(fC,gC),max(jC,kC));
    vec3 aC=vec3(0.0);
    float aW=0.0;
    easuTap(aC,aW,vec2(0.0,-1.0)-pp,dir,len2,lob,clp,bC);
    easuTap(aC,aW,vec2(1.0,-1.0)-pp,dir,len2,lob,clp,cC);
    easuTap(aC,aW,vec2(-1.0,1.0)-pp,dir,len2,lob,clp,iC);
    easuTap(aC,aW,vec2(0.0,1.0)-pp,dir,len2,lob,clp,jC);
    easuTap(aC,aW,vec2(0.0,0.0)-pp,dir,len2,lob,clp,fC);
    easuTap(aC,aW,vec2(-1.0,0.0)-pp,dir,len2,lob,clp,eC);
    easuTap(aC,aW,vec2(1.0,1.0)-pp,dir,len2,lob,clp,kC);
    easuTap(aC,aW,vec2(2.0,1.0)-pp,dir,len2,lob,clp,lC);
    easuTap(aC,aW,vec2(2.0,0.0)-pp,dir,len2,lob,clp,hC);
    easuTap(aC,aW,vec2(1.0,0.0)-pp,dir,len2,lob,clp,gC);
    easuTap(aC,aW,vec2(1.0,2.0)-pp,dir,len2,lob,clp,oC);
    easuTap(aC,aW,vec2(0.0,2.0)-pp,dir,len2,lob,clp,nC);
    pix=min(max4,max(min4,aC/aW));
}

void main(){
    vec4 c0,c1,c2,c3;
    easuCon(c0,c1,c2,c3,uInputResolution,uInputResolution,uOutputResolution);
    vec3 c;
    easu(c,vUv*uOutputResolution,c0,c1,c2,c3);
    pixel=vec4(c,1.0);
}
