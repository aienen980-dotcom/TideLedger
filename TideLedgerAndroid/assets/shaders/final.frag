#version 300 es
precision highp float;
// RCAS (Robust Contrast Adaptive Sharpening) + chromatic aberration, applied
// after the FSR1 EASU pass. GLES 3 port of the MIT FidelityFX FSR1 reference.
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform sampler2D uLdr;
uniform vec2 uResolution;
uniform float uSharpness,uChroma;
const float kRcasLimit=.25;

vec3 rcasLoad(vec2 p){
    return texture(uLdr,(p+.5)/uResolution).rgb;
}
vec3 rcas(vec2 ip,float con){
    vec2 p=floor(ip);
    vec3 b=rcasLoad(p+vec2(0,-1));
    vec3 d=rcasLoad(p+vec2(-1,0));
    vec3 e=rcasLoad(p);
    vec3 f=rcasLoad(p+vec2(1,0));
    vec3 h=rcasLoad(p+vec2(0,1));
    float bL=b.g+.5*(b.r+b.b),dL=d.g+.5*(d.r+d.b),eL=e.g+.5*(e.r+e.b);
    float fL=f.g+.5*(f.r+f.b),hL=h.g+.5*(h.r+h.b);
    float nz=.25*(bL+dL+fL+hL)-eL;
    nz=clamp(abs(nz)/(max(max(bL,dL),max(eL,max(fL,hL)))-min(min(bL,dL),min(eL,min(fL,hL)))),0.0,1.0);
    nz=1.0-.5*nz;
    vec3 mn4=min(b,min(f,h)),mx4=max(b,max(f,h));
    vec3 hitMin=mn4/(4.0*mx4);
    vec3 hitMax=(vec3(1.0)-mx4)/(4.0*mn4-4.0);
    vec3 lobeRGB=max(-hitMin,hitMax);
    float lobe=max(-kRcasLimit,min(max(lobeRGB.r,max(lobeRGB.g,lobeRGB.b)),0.0))*con;
    lobe*=nz;
    return (lobe*(b+d+h+f)+e)/(4.0*lobe+1.0);
}
void main(){
    float con=exp2(-uSharpness);
    vec2 ip=vUv*uResolution;
    vec3 c=rcas(ip,con);
    vec2 ab=vUv-.5;
    vec2 off=ab*uChroma*dot(ab,ab)*2.4;
    if(uChroma>0.0){
        c.r=texture(uLdr,vUv+off).r;
        c.b=texture(uLdr,vUv-off).b;
    }
    pixel=vec4(clamp(c,0.0,1.0),1.0);
}
