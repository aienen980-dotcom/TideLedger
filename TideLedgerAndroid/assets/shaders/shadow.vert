#version 300 es
precision highp float;
layout(location=0) in vec3 position;
uniform mat4 uSun,uModel;
void main(){ gl_Position=uSun*uModel*vec4(position,1); }
