#version 300 es
precision highp float;
in vec2 screen;
layout(location=0) out vec4 pixel;
uniform mat4 uInverse;
uniform sampler2D uPhotoSky;
uniform vec3 uEye;
uniform float uStorm,uDark,uTime,uExposure,uHdr;
uniform int uMap;
const vec3 sun=vec3(-.39,-.46,.795);
float hash(vec2 p){return fract(sin(dot(p,vec2(41.731,258.71)))*15652.361);}
float noise(vec2 p){
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),f.x),f.y);
}
float clouds(vec2 p){
    mat2 spin=mat2(.78,.63,-.63,.78);
    float v=.49*noise(p);
    p=spin*p*2.16+vec2(4.3,1.5);v+=.26*noise(p);
    p=spin*p*2.07+vec2(-6.3,3.8);v+=.14*noise(p);
    p=spin*p*2.02;v+=.08*noise(p);
    return v+.03*noise(p*1.81);
}
void main(){
    vec4 p=uInverse*vec4(screen,1.0,1.0);
    vec3 dir=normalize(p.xyz/p.w-uEye);
    float h=max(0.0,dir.z);
    float dusk=smoothstep(.09,.96,uDark);
    vec3 horizon=mix(vec3(.34,.49,.58),vec3(.35,.198,.145),dusk);
    vec3 zenith=mix(vec3(.082,.204,.415),vec3(.035,.075,.164),dusk);
    vec3 sky=mix(horizon,zenith,pow(h,.56));
    float towards=max(0.0,dot(dir,sun));
    float glare=pow(towards,12.0)*(1.0-uStorm);
    sky+=mix(vec3(.33,.27,.19),vec3(.17,.065,.027),dusk)*glare;
    vec2 drift=vec2(uTime*.006,uTime*.0022);
    vec2 cloudUV=dir.xy/(h+.155)*2.7+drift;
    float density=clouds(cloudUV);
    float sheet=smoothstep(.43-.08*uStorm,.69-.06*uStorm,density)*smoothstep(.005,.18,h);
    float rim=clamp((density-clouds(cloudUV+vec2(.086,.102)))*6.9,0.0,1.0);
    vec3 cloud=mix(vec3(.295,.362,.405),vec3(.91,.94,.91),.51+rim*.37);
    cloud=mix(cloud,vec3(.28,.19,.165)*(1.0+rim*.61),dusk)*mix(1.0,.52,uStorm);
    sky=mix(sky,cloud,sheet*.88);
    if(dir.z>-.01){
        vec2 latLong=vec2(fract(atan(dir.y,dir.x)*(1.0/6.2831853)+.5),
                          acos(clamp(dir.z,-1.0,1.0))*(1.0/3.1415927));
        vec3 raw=texture(uPhotoSky,latLong).rgb;
        vec3 photo=raw*raw*3.2;
        float grey=dot(photo,vec3(.2126,.7152,.0722));
        photo=mix(photo,grey*vec3(.91,1.01,1.11),uStorm*.69);
        photo*=1.0-.42*uStorm;
        float photoWeight=uMap==1?.85:uMap==2?.74:.81;
        sky=mix(sky,photo,photoWeight*smoothstep(.004,.10,h)*(1.0-.88*dusk));
    }
    float az=atan(dir.y,dir.x)+float(uMap)*1.71;
    float ridge=.039+.054*pow(.5+.5*sin(az*3.0+.65),2.0)+.019*sin(az*8.0+.38*sin(az*13.0));
    float hill=.014+.039*pow(.5+.5*sin(az*4.0-1.25),2.0)+.015*sin(az*11.0)*sin(az*7.0);
    vec3 distant=mix(vec3(.198,.299,.382),vec3(.162,.147,.183),dusk);
    sky=mix(sky,distant,.74*(1.0-smoothstep(ridge-.004,ridge+.004,dir.z)));
    sky=mix(sky,distant*vec3(.64,.79,.83),.76*(1.0-smoothstep(hill-.003,hill+.003,dir.z)));
    vec3 color=max(vec3(0),sky*uExposure);
    vec3 mapped=pow(clamp((color*(2.15*color+.08))/(color*(2.04*color+.51)+.147),0.0,1.0),vec3(.455));
    pixel=vec4(uHdr>.5?color:mapped,1.0);
}
