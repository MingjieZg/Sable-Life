#version 150
uniform sampler2D Scene;
uniform vec2 ViewportSize;
uniform vec2 Flow;
uniform mat4 Clip;
uniform mat4 InverseClip;
in vec2 uv;
out vec4 fragColor;
void main() {
    float t=Flow.x;
    // Local cube in [-.5,.5]. Clamp the entry to the near plane for viewers inside.
    vec4 nearPoint=InverseClip*vec4(uv,-1.,1.);
    vec4 midPoint=InverseClip*vec4(uv,0.,1.);
    vec3 start=nearPoint.xyz/nearPoint.w;
    vec3 ray=normalize(midPoint.xyz/midPoint.w-start);
    vec3 inv=mix(vec3(-1.),vec3(1.),step(vec3(0.),ray))/max(abs(ray),vec3(.000001));
    vec3 a0=(-.5-start)*inv, a1=(.5-start)*inv;
    vec3 lo=min(a0,a1), hi=max(a0,a1);
    float enter=max(0.,max(lo.x,max(lo.y,lo.z)));
    float leave=min(hi.x,min(hi.y,hi.z));
    if(leave<=enter) discard;
    vec4 screen=Clip*vec4(start+ray*enter,1.);
    gl_FragDepth=clamp(.5+.5*screen.z/screen.w,0.,1.);
    vec3 local=start+ray*((enter+leave)*.5);
    float h=local.y+.5;
    float x=local.x+local.z+.045*h*sin(9.0*h-3.0*t);
    float edge=(1.-smoothstep(.29,.5,max(abs(local.x),abs(local.z))))*smoothstep(0.,.22,leave-enter);
    float envelope=edge*smoothstep(0.0,.07,h)*(1.0-smoothstep(.20,1.0,h));
    if(envelope<.002) discard;
    float eddy=sin(22.0*x+8.0*h-5.0*t);
    float a=sin(27.0*h-9.0*t+2.0*eddy);
    float b=sin(47.0*h-14.0*t-13.0*x+1.4*a);
    vec2 bend=vec2(a+.44*b,.38*eddy+.21*b);
    float pixels=min(12.0,.009*ViewportSize.y)*Flow.y*envelope;
    fragColor=texture(Scene,clamp((gl_FragCoord.xy+pixels*bend)/ViewportSize,vec2(.0001),vec2(.9999)));
}
