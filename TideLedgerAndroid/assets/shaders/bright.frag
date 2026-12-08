#version 300 es
precision highp float;
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform sampler2D uScene;
uniform vec2 uTexel;
uniform float uThreshold,uKnee;
void main(){
    // Four taps keep the half-resolution bloom from crawling when the camera moves.
    vec2 t=uTexel;
    vec3 c=texture(uScene,vUv).rgb;
    c+=texture(uScene,vUv+vec2( t.x, t.y)).rgb;
    c+=texture(uScene,vUv+vec2(-t.x, t.y)).rgb;
    c+=texture(uScene,vUv+vec2( t.x,-t.y)).rgb;
    c+=texture(uScene,vUv+vec2(-t.x,-t.y)).rgb;
    c*=0.2;
    float l=dot(c,vec3(.2126,.7152,.0722));
    float weight=smoothstep(uThreshold,uThreshold+uKnee,l);
    pixel=vec4(c*weight,1.0);
}
