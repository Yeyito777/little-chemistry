#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fog.glsl>

// One invented sky object, drawn on a cube around the camera (fragment position = view direction in world axes).
// Written by WeatherSkyRenderer / SkyGeometry.parameters; the CPU preview (SkyGeometry.shade) mirrors this file.
//   TextureMat[0] direction (xyz), kind (w: 0 body, 1 aurora, 2 comet, 3 meteors)
//   TextureMat[1] main colour (rgb), size (w, radians)
//   TextureMat[2] secondary colour (rgb), glow (w)
//   TextureMat[3] phase, pattern, rate, seed
//   ColorModulator: ring colour (rgb), strength (a)
//   ModelOffset: seconds, has ring, daylight

layout(location = 0) in vec3 direction;

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x), mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
}

float fbm(vec2 p) {
    float sum = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += noise(p) * amplitude;
        p = p * 2.03 + vec2(1.7, 9.2);
        amplitude *= 0.5;
    }
    return sum;
}

vec3 surface(vec2 q, vec3 base, vec3 second, int pattern, float seed, float time) {
    if (pattern == 1) { // craters
        float shade = 0.0;
        vec2 g = q * 3.2 + seed;
        vec2 cell = floor(g);
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec2 c = cell + vec2(x, y);
                vec2 h = hash22(c);
                float radius = 0.15 + 0.3 * h.x;
                float dist = length(g - c - h);
                shade += smoothstep(radius, radius * 0.6, dist) * 0.5 - smoothstep(radius * 1.15, radius, dist) * smoothstep(radius * 0.8, radius, dist) * 0.25;
            }
        }
        vec3 col = mix(base, second, clamp(fbm(q * 2.5 + seed) * 1.2 - 0.1, 0.0, 1.0));
        return col * (1.0 - clamp(shade, -0.3, 0.45));
    }
    if (pattern == 2) { // bands
        float band = 0.5 + 0.5 * sin(q.y * 13.0 + fbm(q * vec2(2.0, 6.0) + seed) * 4.0);
        return mix(base, second, band);
    }
    if (pattern == 3) { // spots
        return mix(base, second, smoothstep(0.55, 0.62, fbm(q * 3.0 + seed)));
    }
    if (pattern == 4) { // swirls
        vec2 w = q + 0.4 * vec2(fbm(q * 2.0 + seed + time * 0.01), fbm(q * 2.0 - seed));
        return mix(base, second, smoothstep(0.35, 0.7, fbm(w * 3.0)));
    }
    return base;
}

void main() {
    vec3 d = normalize(direction);
    vec3 o = normalize(TextureMat[0].xyz);
    int kind = int(TextureMat[0].w + 0.5);
    vec3 color = TextureMat[1].rgb;
    float size = TextureMat[1].w;
    vec3 second = TextureMat[2].rgb;
    float glow = TextureMat[2].w;
    float phase = TextureMat[3].x;
    int pattern = int(TextureMat[3].y + 0.5);
    float rate = TextureMat[3].z;
    float seed = TextureMat[3].w;
    float strength = ColorModulator.a;
    float time = ModelOffset.x;

    vec3 up = abs(o.y) > 0.99 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0);
    vec3 t1 = normalize(cross(up, o));
    vec3 t2 = cross(o, t1);
    float c = dot(d, o);

    if (kind == 1) { // aurora: curtains along an arc of the sky
        if (d.y <= 0.0) discard;
        float el = asin(clamp(d.y, -1.0, 1.0));
        float az = atan(d.x, -d.z);
        float az0 = atan(o.x, -o.z);
        float el0 = asin(clamp(o.y, -1.0, 1.0));
        float daz = mod(az - az0 + PI, 2.0 * PI) - PI;
        if (abs(daz) > 1.7) discard;
        float side = 1.0 - smoothstep(0.9, 1.7, abs(daz));
        float total = 0.0;
        vec3 col = vec3(0.0);
        for (int layer = 0; layer < 2; layer++) {
            float lf = float(layer);
            float base = el0 - size * 0.5 + lf * size * 0.3
                    + 0.07 * sin(daz * (2.5 + lf) + time * 0.15 * rate + seed + lf * 2.0)
                    + 0.05 * (fbm(vec2(daz * 1.7 + lf * 5.0, time * 0.04 * rate + seed)) - 0.5);
            float y = (el - base) / size;
            if (y < -0.1 || y > 1.4) continue;
            float rays = fbm(vec2(daz * (26.0 + lf * 9.0) + sin(time * 0.25 * rate + daz * 4.0) * 0.6,
                    time * 0.08 * rate + seed * 3.0 + lf * 11.0));
            float vertical = smoothstep(-0.06, 0.05, y) * exp(-max(y, 0.0) * 2.4);
            float intensity = vertical * (0.25 + 1.1 * rays * rays) * side * (layer == 0 ? 1.0 : 0.6);
            col += mix(color, second, clamp(y * 1.3, 0.0, 1.0)) * intensity;
            total += intensity;
        }
        if (total < 0.002) discard;
        fragColor = vec4(col * 1.3 * strength, 0.0);
        return;
    }

    if (c <= 0.05) discard;
    vec2 p = vec2(dot(d, t1), dot(d, t2)) / c;

    if (kind == 2) { // comet: bright head, tail toward phase direction
        float len = tan(size);
        float ang = phase * 2.0 * PI;
        vec2 axis = vec2(sin(ang), cos(ang));
        float along = dot(p, axis) / len;
        float across = dot(p, vec2(axis.y, -axis.x)) / len;
        if (along < -0.08 || along > 1.05 || abs(across) > 0.25) discard;
        float hr = length(p) / (len * 0.018);
        float head = exp(-hr * hr) * 2.0 + glow * exp(-hr * 0.5) * 0.25;
        float tail = 0.0;
        if (along > 0.0) {
            float width = 0.012 + 0.11 * along;
            tail = exp(-pow(across / width, 2.0)) * (1.0 - smoothstep(0.25, 1.0, along))
                    * (0.55 + 0.45 * fbm(vec2(along * 9.0 - time * 0.15, across * 30.0 + seed)));
        }
        vec3 col = color * head + second * tail;
        if (head + tail < 0.002) discard;
        fragColor = vec4(col * strength, 0.0);
        return;
    }

    if (kind == 3) { // meteor shower: streaks flying out of the radiant
        float perMinute = max(rate, 1.0);
        float period = 8.0 * 60.0 / perMinute;
        float lifeFrac = min(0.9, 0.7 / period);
        float len = tan(size);
        float intensity = 0.0;
        for (int i = 0; i < 8; i++) {
            float fi = float(i);
            float tt = time / period + hash12(vec2(fi, seed));
            float k = floor(tt);
            float f = fract(tt);
            if (f > lifeFrac) continue;
            float progress = f / lifeFrac;
            vec2 h = hash22(vec2(k * 7.13 + fi, seed + 3.1));
            float ang = h.x * 2.0 * PI;
            vec2 dir = vec2(cos(ang), sin(ang));
            vec2 start = dir * (0.08 + h.y * 1.3);
            vec2 head = start + dir * len * progress * 1.4;
            vec2 tail = head - dir * len * min(progress * 2.5, 1.0) * 0.55;
            vec2 seg = head - tail;
            float tseg = clamp(dot(p - tail, seg) / max(dot(seg, seg), 1e-6), 0.0, 1.0);
            float dist = length(p - (tail + seg * tseg));
            float width = 0.0022 / c;
            intensity += exp(-pow(dist / width, 2.0)) * tseg * (1.0 - progress * 0.7) * 2.2;
        }
        if (intensity < 0.002) discard;
        fragColor = vec4((color * intensity + vec3(intensity * 0.25)) * strength, 0.0);
        return;
    }

    // Body: a lit sphere with a pattern, optional ring, and halo.
    float radius = tan(size);
    vec2 q = p / radius;
    float r = length(q);
    bool hasRing = ModelOffset.y > 0.5;
    float reach = max(1.0 + glow * 3.0, hasRing ? 2.3 : 1.05);
    if (r > reach) discard;
    vec3 col = vec3(0.0);
    float alpha = 0.0;
    // Ring plane: a tilted ellipse; its near half (below the centre) passes in front of the disc.
    vec2 rq = vec2(q.x * 0.94 + q.y * 0.34, (q.y * 0.94 - q.x * 0.34) / 0.3);
    float rr = length(rq);
    float ringBand = hasRing ? smoothstep(1.32, 1.4, rr) * (1.0 - smoothstep(2.05, 2.15, rr))
            * (0.65 + 0.35 * sin(rr * 40.0 + seed)) : 0.0;
    bool ringFront = rq.y < 0.0;
    if (r < 1.0) {
        vec3 n = vec3(q, sqrt(1.0 - r * r));
        float ph = phase * 2.0 * PI;
        vec3 light = normalize(vec3(sin(ph), 0.15 * sin(ph), cos(ph)));
        float lit = smoothstep(-0.06, 0.18, dot(n, light));
        vec3 base = surface(q, color, second, pattern, seed, time);
        float limb = 0.72 + 0.28 * n.z;
        col = base * limb * mix(0.06, 1.0, lit);
        alpha = 1.0 - smoothstep(0.965, 1.0, r);
        if (ringBand > 0.0 && ringFront) {
            col = mix(col, ColorModulator.rgb * 0.9, ringBand * 0.85);
        }
    } else if (ringBand > 0.0) {
        col = ColorModulator.rgb * 0.9 * ringBand;
        alpha = ringBand * 0.85;
    }
    vec3 halo = vec3(0.0);
    if (glow > 0.0) {
        float g = glow * exp(-max(r - 0.92, 0.0) * 3.0 / max(glow, 0.15)) * 0.6;
        halo = mix(color, second, 0.4) * g * (1.0 - alpha);
    }
    if (alpha < 0.002 && dot(halo, vec3(1.0)) < 0.003) discard;
    fragColor = vec4((col * alpha + halo) * strength, alpha * strength);
}
