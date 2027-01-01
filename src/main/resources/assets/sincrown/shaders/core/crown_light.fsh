#version 150
in vec4 tint;
in vec3 view;
uniform float Clock;
out vec4 fragColor;
void main() {
    float phase = dot(view, vec3(7.0, 14.0, 5.0)) - Clock * 9.0;
    float filament = pow(0.5 + 0.5 * sin(phase + 1.6 * sin(view.y * 6.0 + Clock * 3.0)), 6.0);
    float hot = smoothstep(0.54, 0.99, tint.a);
    vec3 radiance = mix(tint.rgb, vec3(1.0), 0.28 * hot + 0.14 * filament);
    // Keep geometry intersecting the eye from filling the viewport.
    float nearFade = smoothstep(0.075, 0.43, length(view));
    fragColor = vec4(radiance, nearFade * tint.a * (0.86 + 0.31 * filament + 0.09 * hot));
}
