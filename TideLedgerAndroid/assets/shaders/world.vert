#version 300 es
precision highp float;
layout(location=0) in vec3 position;
layout(location=1) in vec3 normal;
layout(location=2) in vec2 texcoord;
uniform mat4 uViewProjection, uModel, uSunMatrix;
uniform float uTime,uWind,uVegetation;
out vec3 vWorld, vNormal;
out vec2 vUv;
out vec4 vLight;
void main(){
    vec4 world=uModel*vec4(position,1.0);
    if(uVegetation>.5){
        // Trees, bushes and weeds bend from the root; the phase varies with
        // world position so a group does not move in lockstep.
        float bend=pow(clamp(position.z/7.0,0.0,1.0),1.7)*uWind;
        float phase=uTime*1.35+world.x*.21+world.y*.17;
        world.x+=(sin(phase)*.135+sin(phase*2.13+1.1)*.045)*bend;
        world.y+=(cos(phase*.91+.6)*.075+sin(phase*1.7)*.025)*bend;
    }
    vWorld=world.xyz;
    mat3 basis=mat3(uModel);
    vec3 extent=vec3(dot(basis[0],basis[0]),dot(basis[1],basis[1]),dot(basis[2],basis[2]));
    vNormal=normalize(basis*(normal/max(extent,vec3(.000001))));
    vUv=texcoord;
    vLight=uSunMatrix*world;
    gl_Position=uViewProjection*world;
}
