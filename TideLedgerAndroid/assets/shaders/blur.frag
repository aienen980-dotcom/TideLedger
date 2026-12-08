#version 300 es
precision highp float;
in vec2 vUv;
layout(location=0) out vec4 pixel;
uniform sampler2D uSource;
uniform vec2 uDirection;
void main(){
    // Nine-tap separable Gaussian; two passes at half resolution make a soft glow.
    vec3 c=texture(uSource,vUv).rgb*0.2270270;
    c+=texture(uSource,vUv+uDirection*1.3846154).rgb*0.1945946;
    c+=texture(uSource,vUv-uDirection*1.3846154).rgb*0.1945946;
    c+=texture(uSource,vUv+uDirection*3.2307692).rgb*0.1216216;
    c+=texture(uSource,vUv-uDirection*3.2307692).rgb*0.1216216;
    c+=texture(uSource,vUv+uDirection*5.0769231).rgb*0.0540541;
    c+=texture(uSource,vUv-uDirection*5.0769231).rgb*0.0540541;
    c+=texture(uSource,vUv+uDirection*6.9230769).rgb*0.0162162;
    c+=texture(uSource,vUv-uDirection*6.9230769).rgb*0.0162162;
    pixel=vec4(c,1.0);
}
