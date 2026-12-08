#version 300 es
precision highp float;
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform sampler2D uScene,uBloom,uDepth;
uniform vec2 uTexel,uSunScreen;
uniform float uBloomStrength,uVignette,uGrain,uTime,uAO,uGodRay,uSat,uContrast,uCool,uLevel,uWeather;
const vec3 LUMA=vec3(.2126,.7152,.0722);

float hash(vec2 p){
    return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);
}

// The world shader used this curve inline; keeping it here means one tone curve
// for terrain, sky, characters and the viewmodel.
vec3 tonemap(vec3 color){
    color=max(vec3(0),color);
    return pow(clamp((color*(2.15*color+.08))/(color*(2.04*color+.51)+.147),0.0,1.0),vec3(.455));
}

void main(){
    float weather=clamp(uWeather,0.0,1.0);
    vec3 c=texture(uScene,vUv).rgb*mix(1.0,uLevel,mix(.72,1.0,weather));
    c+=texture(uBloom,vUv).rgb*uBloomStrength;

    // Contact darkening from the depth buffer: edges where a nearer surface
    // borders a farther one read as creases and seams.
    if(uAO>0.0){
        float d=texture(uDepth,vUv).r;
        vec2 o=uTexel*2.2;
        float n1=texture(uDepth,vUv+vec2( o.x,0)).r;
        float n2=texture(uDepth,vUv-vec2( o.x,0)).r;
        float n3=texture(uDepth,vUv+vec2(0, o.y)).r;
        float n4=texture(uDepth,vUv-vec2(0, o.y)).r;
        float edge=max(0.0,d-min(min(n1,n2),min(n3,n4)));
        float occ=smoothstep(.0006,.0038,edge);
        c*=1.0-min(.55,occ*.30)*uAO;
    }

    // Screen-space light shafts toward the sun when it is in front of the camera.
    if(uGodRay>0.0&&uSunScreen.x>0.0&&uSunScreen.x<1.0&&uSunScreen.y>0.0&&uSunScreen.y<1.0){
        vec2 delta=(uSunScreen-vUv)/6.0;
        vec2 p=vUv;
        vec3 rays=vec3(0.0);
        float decay=1.0;
        for(int i=0;i<6;i++){
            p+=delta;
            vec2 s=clamp(p,vec2(0.0),vec2(1.0));
            vec3 tapScene=texture(uScene,s).rgb;
            float l=dot(tapScene,LUMA);
            rays+=tapScene*smoothstep(2.4,7.5,l)*decay;
            decay*=0.84;
        }
        c+=rays*uGodRay*0.10;
    }

    vec3 mapped=tonemap(c);
    float l=dot(mapped,LUMA);
    // Cold shadows, warmer highlights: the rainy industrial pocket of the coast.
    vec3 shadowTint=vec3(.79,.93,1.12);
    vec3 highTint=vec3(1.10,1.01,.90);
    vec3 tint=mix(shadowTint,highTint,smoothstep(.06,.86,l));
    mapped*=mix(vec3(1.0),tint,uCool*mix(.55,1.0,weather));
    float grey=dot(mapped,LUMA);
    mapped=mix(vec3(grey),mapped,mix(.92,uSat,weather));
    mapped=clamp((mapped-.45)*uContrast*mix(.94,1.0,weather)+.45,0.0,1.0);
    // A gentle toe keeps the shadows dense without crushing them completely.
    mapped=pow(clamp(mapped,0.0,1.0),vec3(1.06));
    mapped=mapped*.94+.010;
    mapped*=vec3(.965,.99,1.035);

    vec2 q=(vUv-.5)*vec2(1.15,1.0);
    mapped*=1.0-uVignette*dot(q,q)*2.2;
    float g=hash(vUv*vec2(1733.1,977.7)+uTime);
    mapped+=(g-.5)*uGrain;
    pixel=vec4(clamp(mapped,0.0,1.0),1.0);
}
