#version 300 es
precision mediump float;
in mediump vec2 screen;
layout(location=0) out vec4 pixel;
uniform float uStorm,uTime,uAspect;
void main(){
    vec2 p=vec2(screen.x*uAspect+screen.y*.24,screen.y);
    vec2 g=p*vec2(136.,15.);
    float column=floor(g.x);
    float seed=fract(sin(column*.617+1.7)*341.72);
    g.y+=uTime*(17.+seed*8.)+seed*58.;
    vec2 f=fract(g);
    float streak=(1.-smoothstep(.019,.068,abs(f.x-.5)))*smoothstep(.22,.42,f.y)*(1.-smoothstep(.56,.71,f.y));
    float mask=step(.72,fract(sin(dot(floor(g),vec2(12.7,.218)))*269.3));
    pixel=vec4(.58,.71,.80,streak*mask*smoothstep(.53,.85,uStorm)*.46);
}
