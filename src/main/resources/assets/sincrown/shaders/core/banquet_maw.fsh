#version 150

uniform sampler2D Sampler0;
uniform sampler2D NoiseSampler;
uniform float MawTime;
in vec2 skyUV;
in vec3 localRay;
out vec4 fragColor;

const float PI = 3.14159265359;
const float TAU = 6.28318530718;
// Dome-local frame: azimuth pi, elevation 38 degrees. Camera-right when looking west is -Z.
const vec3 AXIS = vec3(-0.7880108, 0.6156615, 0.0);
const vec3 UP = vec3(0.6156615, 0.7880108, 0.0);
const vec3 KEY = normalize(vec3(-0.55, 0.70, 0.55));
const vec3 HALF_KEY = normalize(KEY + vec3(0.0, 0.0, 1.0));

// Root radius, outer lip, fang length, tooth count. Progressive foreshortening down the throat.
const vec4 RING[6] = vec4[6](
    vec4(0.300, 0.333, 0.086, 20.0),
    vec4(0.245, 0.274, 0.070, 15.0),
    vec4(0.192, 0.218, 0.055, 12.0),
    vec4(0.145, 0.168, 0.042,  9.0),
    vec4(0.104, 0.125, 0.031,  7.0),
    vec4(0.072, 0.094, 0.022,  5.0)
);

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    return fract(2.0 * p * p);
}

// Both static textures have a single, linearly filtered level. Explicit LOD keeps samples defined
// even in non-uniform flow (e.g. a quad spanning two different tooth rows).
vec4 nz(vec2 uv) {
    return textureLod(NoiseSampler, uv, 0.0);
}

vec3 wall(float r, float a, float breath) {
    float depth = clamp(r / 0.33, 0.0, 1.0);
    vec4 folds = nz(vec2(a * (11.0 / TAU), r * 5.0 + 0.09 * sin(breath - r * 12.0)));
    float band = sin(r * 93.0 + breath + folds.r * 4.0);
    vec3 flesh = vec3(0.21, 0.056, 0.055) * depth * depth * (0.45 + folds.a + 0.2 * band);
    return vec3(0.008, 0.004, 0.013) + flesh;
}

vec4 row(vec2 p, int i, float beat, float px) {
    vec4 spec = RING[i];
    float depth = float(i) * 0.2;
    float wave = 2.0 * beat - 2.45 * depth;
    float curl = (i % 2 == 0) ? 1.0 : -1.0;
    float count = spec.w;
    float squeeze = sin(wave) * (0.06 + 0.085 * depth);
    float R = spec.x * (1.0 + squeeze);
    float L = spec.y * (1.0 + 0.80 * squeeze);
    float len = spec.z * (1.0 - 0.145 * sin(wave - 0.64));
    vec2 q = p - (0.003 + 0.007 * depth) * vec2(sin(beat + 3.2 * depth), cos(beat + depth));
    float r = length(q);
    // Reject rows before angular work, lighting or texture reads. Include root jitter and AA.
    if (r > L + 2.0 * px || r < R - len * 1.25 - spec.z * 0.12 - 2.0 * px) return vec4(0.0);
    float a = atan(q.y, q.x);
    float twist = curl * (0.064 * sin(beat + depth * 4.0) + 0.034 * sin(wave));
    float cell = TAU / count;
    // Bend the coordinate system BEFORE choosing a tooth: hooked tips can cross cell boundaries
    // without clipping. Wrap the hash as well, so the -pi/pi join never bisects a different fang.
    float arc = clamp((R - r) / len, 0.0, 1.22);
    float fa = (a - twist + depth * 0.86) / cell - curl * arc * arc * (0.36 - 0.13 * depth);
    float id = mod(floor(fa + 0.5), count);
    float h1 = hash11(id * 1.37 + depth * 53.1 + 0.7);
    float h2 = hash11(id * 2.11 + depth * 17.9 + 4.3);
    float dcell = fract(fa + 0.5) - 0.5 - (h1 - 0.5) * 0.12;
    float tlen = len * (0.76 + 0.48 * h1);
    float s = (R + spec.z * 0.14 * h2 - r) / tlen;
    float sC = clamp(s, 0.0, 1.0);
    float hw = (0.33 + 0.087 * h2) * pow(1.0 - sC, 0.80);
    float u = dcell / max(hw, 1e-4);
    float toothA = 1.0 - smoothstep(-px, px, (abs(dcell) - hw) * cell * r);
    toothA *= 1.0 - smoothstep(-px, px, (s - 1.0) * tlen);
    float lipA = smoothstep(-px, px, r - R);
    float alpha = mix(toothA, 1.0, lipA) * (1.0 - smoothstep(-px, px, r - L));
    if (alpha <= 0.0) return vec4(0.0);
    vec2 rad2 = q / max(r, 1e-4);
    vec2 tan2 = vec2(-rad2.y, rad2.x);
    float g = clamp((r - R) / (L - R), 0.0, 1.0);

    // Fang surface: curled keel; cool violet fill, upper-left key, wet enamel specular
    float uC = clamp(u, -1.0, 1.0);
    float keel = sqrt(max(1.0 - uC * uC, 0.0));
    float nr = keel * (0.35 + 0.65 * (1.0 - sC));
    float nt = uC;
    float nv = 0.38 + 0.30 * (1.0 - sC);
    float nlen = inversesqrt(nt * nt + nr * nr + nv * nv);
    float ndl = (nt * dot(KEY.xy, tan2) + nr * dot(KEY.xy, rad2) + nv * KEY.z) * nlen;
    float lit = 0.34 + 0.84 * max(ndl, 0.0) + 0.22 * max(-ndl, 0.0);

    vec4 gn = nz(vec2(uC * 0.16 + id * 0.371 + depth * 0.613, sC * 0.85 + id * 0.193 + depth * 0.41));
    vec3 alb = mix(vec3(0.44, 0.21, 0.09), vec3(0.92, 0.74, 0.46), smoothstep(0.0, 0.45, sC));
    alb = mix(alb, vec3(1.08, 1.00, 0.86), smoothstep(0.40, 0.86, sC));
    alb *= 0.77 + 0.34 * gn.a + 0.06 * gn.b;
    alb = mix(alb, alb * vec3(0.62, 0.42, 0.28), smoothstep(0.62, 0.95, gn.r) * (1.0 - sC) * 0.70);
    float crack = smoothstep(0.80, 0.93, gn.g) * smoothstep(0.10, 0.30, sC) * (1.0 - smoothstep(0.85, 1.0, sC));
    alb *= 1.0 - 0.45 * crack;

    vec3 fang = alb * (vec3(0.28, 0.22, 0.37) + vec3(1.00, 0.86, 0.66) * lit);
    float ndh = max((nt * dot(HALF_KEY.xy, tan2) + nr * dot(HALF_KEY.xy, rad2) + nv * HALF_KEY.z) * nlen, 0.0);
    float gloss = pow(ndh, 15.0) * 1.35 + pow(ndh, 5.0) * 0.22;
    fang += gloss * vec3(1.00, 0.93, 0.78) * (0.50 + 0.50 * smoothstep(0.06, 0.42, sC)) * (0.55 + 0.70 * gn.a);
    fang += vec3(1.00, 0.46, 0.14) * max(nr * nlen, 0.0)
          * (0.40 + 0.22 * sin(beat + depth * 5.0)) * (0.30 + 0.70 * sC);
    fang *= 1.0 - 0.46 * smoothstep(0.60, 1.0, abs(uC));
    fang *= mix(0.40, 1.0, smoothstep(0.0, 0.24, sC));
    fang *= mix(vec3(1.0), vec3(0.44, 0.32, 0.42), depth);
    fang = mix(fang, vec3(0.050, 0.026, 0.04), depth * 0.24);

    // Gum lip.
    vec4 gn2 = nz(vec2((a - twist) * (7.0 / TAU), g * 0.18 + depth * 3.7 + 0.4));
    float wri = 0.5 + 0.5 * sin(a * count * 2.0 + 5.5 * gn2.g + g * 4.5 + twist * 3.0);
    vec3 gum = mix(vec3(0.26, 0.050, 0.055), vec3(0.60, 0.15, 0.08), smoothstep(0.0, 0.70, g));
    gum = mix(gum, vec3(0.88, 0.34, 0.12), smoothstep(0.55, 1.0, g) * 0.85);
    gum *= 0.66 + 0.62 * gn2.r * (0.50 + 0.50 * wri);
    float lipLit = pow(max(0.0, 0.5 + 0.5 * dot(rad2, vec2(-0.62, 0.78))), 1.25);
    gum *= vec3(0.34, 0.30, 0.52) + vec3(0.88, 0.74, 0.52) * (0.28 + 0.78 * lipLit);
    float wet = smoothstep(0.42, 0.86, gn2.a * (0.55 + 0.45 * g) + 0.26 * sin(g * 11.0 + a * 2.0 + 2.2 * gn2.r));
    gum += vec3(1.00, 0.74, 0.40) * wet * (0.30 + 0.70 * lipLit) * 0.62;
    float rim = smoothstep(0.58, 1.0, g);
    gum += vec3(1.00, 0.52, 0.16) * rim * rim * 1.35 * (0.50 + 0.50 * lipLit);
    gum *= mix(0.48, 1.0, smoothstep(0.0, 0.28, g));
    gum *= mix(vec3(1.0), vec3(0.44, 0.32, 0.42), depth);
    gum = mix(gum, vec3(0.050, 0.026, 0.04), depth * 0.24);

    return vec4(mix(fang, gum, lipA), alpha);
}

vec3 corona(vec2 p, float r, float a, float beat, float px) {
    float phase = beat / TAU;
    float u = a / TAU;
    // A narrow white-hot crest surrounded by slower, much broader currents, never a transverse disk.
    float radius = 0.392 + 0.006 * sin(beat * 2.0 - 0.34);
    float d = r - radius;
    vec4 billow = nz(vec2(3.0 * u - phase + d * 1.3, 2.6 * d + 0.1 * sin(beat)));
    vec4 strands = nz(vec2(7.0 * u + phase + billow.r * 0.14, 5.4 * d - phase));
    float heat = 0.52 + 0.56 * billow.r + 0.26 * strands.g + 0.13 * sin(2.0 * a - beat);
    float flame = 0.28 + 0.55 * billow.g + 0.52 * strands.r;
    float edge = d + 0.003 * (billow.r - 0.5);
    float width = max(0.0065, px);
    float core = exp(-edge * edge / (width * width));
    float bloom = exp(-d * d / 0.00155);
    float plume = exp(-abs(d) / (0.066 + 0.034 * flame));
    vec3 glow = vec3(1.00, 0.95, 0.80) * core * heat * 1.23
              + vec3(1.00, 0.53, 0.16) * bloom * heat * 0.80
              + vec3(1.00, 0.36, 0.095) * plume * flame * 0.82
              + vec3(0.25, 0.045, 0.10) * exp(-abs(d) / 0.17) * billow.r;

    // Bend the panorama locally. Blend into the regular interpolated dome UVs outside the lens.
    float lens = 1.0 - smoothstep(0.43, 0.64, r);
    vec2 q = p * (1.0 - radius * radius * lens / (r * r));
    vec3 dir = normalize(AXIS + vec3(0.0, 0.0, -q.x) + q.y * UP);
    vec2 bent = vec2(atan(dir.z, dir.x) / TAU, acos(clamp(dir.y, -1.0, 1.0)) / PI);
    vec2 uv = mix(skyUV, fract(bent), 1.0 - smoothstep(0.64, 0.73, r));
    vec3 sky = textureLod(Sampler0, uv, 0.0).rgb;
    float fade = 1.0 - smoothstep(0.55, 0.76, r);
    return sky * (1.0 - 0.53 * fade) + glow * fade;
}

void main() {
    float facing = dot(localRay, AXIS);
    vec2 p = vec2(-localRay.z, dot(localRay, UP)) / max(facing, 0.01);
    float px = max(length(fwidth(p)) * 0.62, 0.00001);
    float r = length(p);
    if (facing <= 0.0 || r >= 0.76) {
        fragColor = textureLod(Sampler0, skyUV, 0.0);
        return;
    }
    float beat = MawTime * (TAU / 15.2);
    float a = r > 0.00001 ? atan(p.y, p.x) : 0.0;
    float lip = 0.333 * (1.0 + 0.048 * sin(2.0 * beat));
    vec3 col = vec3(0.0);
    if (r > lip - 0.024) col = corona(p, r, a, beat, px);
    if (r < lip + 0.004 + 2.0 * px) {
        col = mix(wall(r, a, beat * 2.0), col, smoothstep(lip - 0.024, lip - 0.006, r));
        for (int i = 5; i >= 0; --i) {
            vec4 layer = row(p, i, beat, px);
            col = mix(col, layer.rgb, layer.a);
        }
    }
    fragColor = vec4(col, 1.0);
}
