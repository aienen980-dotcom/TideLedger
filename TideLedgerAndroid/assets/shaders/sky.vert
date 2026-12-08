#version 300 es
precision highp float;
out vec2 screen;
void main(){
    vec2 p=vec2(float((gl_VertexID << 1)&2),float(gl_VertexID&2))*2.0-1.0;
    screen=p;
    gl_Position=vec4(p,1,1);
}
