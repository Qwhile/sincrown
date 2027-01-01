#version 150
in vec2 local;
in vec4 tint;
uniform float Clock;
out vec4 fragColor;
void main() {
    float d = dot(local,local);
    if (d >= 1.0) discard;
    float core = exp(-d*82.0);
    float halo = exp(-d*5.5) + 0.42*exp(-d*21.0);
    float flare = exp(-abs(local.y)*68.0 - abs(local.x)*3.2);
    float filament = 0.69 + 0.31*sin(Clock*4.0 + local.x*37.0 + local.y*2.2);
    float rays = exp(-abs(local.x)*8.5 - abs(local.y)*2.5)*filament;
    float light = (0.39*halo + 0.68*core + 0.56*flare + 0.63*rays)*(1.0-smoothstep(0.68,1.0,d));
    fragColor = vec4(mix(tint.rgb,vec3(1.0),0.55*core),min(1.0,tint.a*light));
}
