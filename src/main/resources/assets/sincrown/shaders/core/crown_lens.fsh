#version 150
uniform sampler2D Scene;
uniform float Clock;
in vec2 local;
in vec4 tint;
out vec4 fragColor;
void main() {
    float r = length(local);
    float band = 1.0 - smoothstep(0.0, 0.24, abs(r - 0.72));
    if (band < 0.001) discard;
    vec2 size = vec2(textureSize(Scene, 0));
    vec2 uv = gl_FragCoord.xy / size;
    float ripple = sin(28.0 * r - Clock * 14.0 + local.y * 3.0);
    vec2 dir = local / max(r, 0.01);
    vec2 offset = dir * band * (0.009 + 0.004 * ripple) * size.y / size;
    vec3 refracted = vec3(texture(Scene, uv + offset * 1.24).r,
                          texture(Scene, uv + offset).g,
                          texture(Scene, uv + offset * 0.76).b);
    fragColor = vec4(refracted + tint.rgb * 0.07 * band, tint.a * band);
}
