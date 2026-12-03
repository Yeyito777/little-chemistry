#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fog.glsl>

// The planet below and the atmosphere around it, drawn over the vanilla sky above the build top.
// Units are planet radii; the planet's centre is at the origin and the camera at (0, 1 + h, 0).
//
// TextureMat columns, written by SpaceSkyRenderer:
//   [0] sun direction (xyz), sunlight (w: 1 clear, less in rain)
//   [1] h camera altitude, t altitude progress 0..1, clarity (planet over haze), glow weight
//   [2] surface spin, cloud spin, star angle (radians), star visibility
//   [3] detail scale, has world map (0/1), terrain fog end (blocks), unused
// ColorModulator.a: overall strength (output is premultiplied).

uniform sampler2D Sampler0;

layout(location = 0) in vec3 direction;

layout(location = 0) out vec4 fragColor;

const float PI = 3.14159265;
const float RADIUS_BLOCKS = 1000000.0;
const float ATMOSPHERE = 0.10;          // shell thickness
const float RAYLEIGH_HEIGHT = 0.018;
const float MIE_HEIGHT = 0.004;
const vec3 RAYLEIGH = vec3(0.058, 0.135, 0.331) * 1.15 / RAYLEIGH_HEIGHT;
const float MIE = 0.03 / MIE_HEIGHT;
const float SUN = 22.0;
const int VIEW_SAMPLES = 10;
const int LIGHT_SAMPLES = 4;

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

float valueNoise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash13(i);
    float b = hash13(i + vec3(1, 0, 0));
    float c = hash13(i + vec3(0, 1, 0));
    float d = hash13(i + vec3(1, 1, 0));
    float e = hash13(i + vec3(0, 0, 1));
    float g = hash13(i + vec3(1, 0, 1));
    float k = hash13(i + vec3(0, 1, 1));
    float l = hash13(i + vec3(1, 1, 1));
    return mix(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), mix(mix(e, g, f.x), mix(k, l, f.x), f.y), f.z);
}

float fbm(vec3 p) {
    float sum = 0.0;
    float amplitude = 0.5;
    for (int i = 0; i < 4; i++) {
        sum += valueNoise(p) * amplitude;
        p = p * 2.03 + vec3(1.7, 9.2, 3.1);
        amplitude *= 0.5;
    }
    return sum;
}

// Ray/sphere with the constant term c = |o|^2 - r^2 passed in exactly (it is tiny near the surface).
// A miss returns both distances behind the ray, so it never counts as a hit or an interval in front.
vec2 sphere(float b, float c) {
    float d = b * b - c;
    if (d < 0.0) return vec2(-1.0, -1.0);
    d = sqrt(d);
    // The near root as c / (-b + d) when looking down: no cancellation, so the ground stays exact a few blocks below.
    float near = b < 0.0 ? c / (-b + d) : -b - d;
    return vec2(near, -b + d);
}

vec2 densities(vec3 p) {
    float height = max(length(p) - 1.0, 0.0);
    return vec2(exp(-height / RAYLEIGH_HEIGHT), exp(-height / MIE_HEIGHT));
}

// Optical depth from p toward the sun; returns a large value when the planet is in the way (soft at the edge).
vec2 lightDepth(vec3 p, vec3 sun) {
    float r = length(p);
    float b = dot(p, sun);
    float c = r * r - 1.0;
    // Distance of the sun ray's closest approach below the surface, for a soft planet shadow.
    float closest = sqrt(max(r * r - b * b, 0.0));
    float shadow = b > 0.0 ? 1.0 : smoothstep(0.985, 1.0, closest);
    vec2 exit = sphere(b, r * r - (1.0 + ATMOSPHERE) * (1.0 + ATMOSPHERE));
    float len = max(exit.y, 0.0);
    float step = len / float(LIGHT_SAMPLES);
    vec2 depth = vec2(0.0);
    for (int i = 0; i < LIGHT_SAMPLES; i++) {
        depth += densities(p + sun * (step * (float(i) + 0.5))) * step;
    }
    return depth + vec2(1e3) * (1.0 - shadow);
}

vec3 rotateZ(vec3 v, float a) {
    float s = sin(a), c = cos(a);
    return vec3(c * v.x - s * v.y, s * v.x + c * v.y, v.z);
}

vec3 starFrame(vec3 d, float angle) {
    // Inverse of vanilla's star transform: rotateY(-90 deg) then rotateX(angle).
    vec3 v = vec3(-d.z, d.y, d.x);
    float s = sin(angle), c = cos(angle);
    return vec3(v.x, c * v.y + s * v.z, -s * v.y + c * v.z);
}

vec3 starField(vec3 d) {
    vec3 light = vec3(0.0);
    for (int layer = 0; layer < 2; layer++) {
        float scale = layer == 0 ? 180.0 : 420.0;
        vec3 p = d * scale;
        vec3 cell = floor(p);
        float h = hash13(cell + float(layer) * 17.0);
        float threshold = layer == 0 ? 0.965 : 0.93;
        if (h > threshold) {
            vec3 at = vec3(hash13(cell + 1.7), hash13(cell + 3.1), hash13(cell + 5.3));
            float dist = length(fract(p) - at);
            float brightness = (h - threshold) / (1.0 - threshold);
            float size = layer == 0 ? 0.09 : 0.06;
            vec3 tint = mix(vec3(0.75, 0.85, 1.0), vec3(1.0, 0.86, 0.7), hash13(cell + 9.9));
            light += tint * smoothstep(size, 0.0, dist) * (0.35 + 1.4 * brightness * brightness) * (layer == 0 ? 1.0 : 0.55);
        }
    }
    // The galaxy: a faint band of dust and light around one great circle.
    vec3 axis = normalize(vec3(0.35, 0.62, 0.70));
    float band = exp(-pow(dot(d, axis) / 0.20, 2.0));
    float dust = fbm(d * 5.0 + 3.0);
    float lanes = smoothstep(0.35, 0.75, fbm(d * 11.0 - 7.0));
    light += vec3(0.50, 0.55, 0.80) * band * dust * (0.10 + 0.08 * lanes) * (1.0 - 0.5 * lanes * band);
    return light;
}

// The baked texture holds the surface in its top half (alpha: open water) and clouds in its bottom half.
vec2 mapUv(vec3 q, float layer) {
    float lon = atan(q.x, q.y);
    float lat = asin(clamp(q.z, -1.0, 1.0));
    float v = clamp(lat / PI + 0.5, 0.002, 0.998);
    return vec2(lon / (2.0 * PI) + 0.5, (v + layer) * 0.5);
}

vec4 surface(vec3 n, float detailScale, float pixelSize, out float water) {
    vec3 q = rotateZ(n, TextureMat[2].x);
    vec4 texel = texture(Sampler0, mapUv(q, 0.0));
    vec3 color = texel.rgb;
    water = texel.a;
    // Fine detail when the planet is close, faded out where it would alias.
    float detail = fbm(q * detailScale) - 0.5;
    float fade = 1.0 - smoothstep(0.15, 0.6, pixelSize * detailScale);
    color *= 1.0 + detail * mix(0.22, 0.05, water) * fade;
    // Clouds turn at their own pace.
    float clouds = texture(Sampler0, mapUv(rotateZ(n, TextureMat[2].y), 1.0)).r;
    return vec4(color, clouds);
}

void main() {
    float strength = ColorModulator.a;
    vec3 rd = normalize(direction);
    vec3 sun = normalize(TextureMat[0].xyz);
    float sunlight = TextureMat[0].w;
    float h = TextureMat[1].x;
    float clarity = TextureMat[1].z;
    float glow = TextureMat[1].w;
    float starVisibility = TextureMat[2].w;

    vec3 ro = vec3(0.0, 1.0 + h, 0.0);
    float b = (1.0 + h) * rd.y;
    vec2 planet = sphere(b, h * (2.0 + h));
    vec2 shell = sphere(b, (h - ATMOSPHERE) * (2.0 + h + ATMOSPHERE));
    bool hitsPlanet = planet.x > 0.0;

    // Single scattering along the view ray inside the shell.
    vec3 inscatter = vec3(0.0);
    vec2 viewDepth = vec2(0.0);
    float start = max(shell.x, 0.0);
    float end = hitsPlanet ? min(shell.y, planet.x) : shell.y;
    if (end > start) {
        float step = (end - start) / float(VIEW_SAMPLES);
        vec3 rayleighSum = vec3(0.0);
        vec3 mieSum = vec3(0.0);
        for (int i = 0; i < VIEW_SAMPLES; i++) {
            vec3 p = ro + rd * (start + step * (float(i) + 0.5));
            vec2 density = densities(p) * step;
            viewDepth += density;
            vec2 toSun = lightDepth(p, sun);
            vec3 attenuation = exp(-(RAYLEIGH * (viewDepth.x + toSun.x) + MIE * 1.1 * (viewDepth.y + toSun.y)));
            rayleighSum += density.x * attenuation;
            mieSum += density.y * attenuation;
        }
        float mu = dot(rd, sun);
        float rayleighPhase = 3.0 / (16.0 * PI) * (1.0 + mu * mu);
        float g = 0.76;
        float miePhase = 3.0 / (8.0 * PI) * ((1.0 - g * g) * (1.0 + mu * mu))
                / ((2.0 + g * g) * pow(1.0 + g * g - 2.0 * g * mu, 1.5));
        inscatter = SUN * sunlight * (rayleighSum * RAYLEIGH * rayleighPhase + mieSum * MIE * miePhase);
    }
    vec3 transmittance = exp(-(RAYLEIGH * viewDepth.x + MIE * 1.1 * viewDepth.y));

    vec3 color;
    float alpha;
    if (hitsPlanet) {
        vec3 n = normalize(ro + rd * planet.x);
        float pixelSize = planet.x * 0.002;
        float water;
        vec4 ground = surface(n, TextureMat[3].x, pixelSize, water);
        float lambert = dot(n, sun);
        float day = smoothstep(-0.08, 0.10, lambert);
        // Sunlight reaching the ground has crossed the atmosphere too: reddens near the terminator.
        vec3 sunColor = exp(-RAYLEIGH * RAYLEIGH_HEIGHT * 0.6 / max(lambert + 0.12, 0.03)) * sunlight;
        vec3 lit = ground.rgb * sunColor * (0.18 + 0.82 * max(lambert, 0.0)) * day;
        vec3 cloud = vec3(0.95) * sunColor * (0.25 + 0.75 * max(lambert, 0.0)) * day;
        lit = mix(lit, cloud, ground.a);
        // Sun glint on open water.
        vec3 reflected = reflect(rd, n);
        float glint = pow(max(dot(reflected, sun), 0.0), 180.0) * water * (1.0 - ground.a) * day;
        lit += sunColor * glint * 1.6;
        lit += ground.rgb * 0.012 * (1.0 - day);
        // Haze over the ground is toned down from the physical value so continents still read from orbit.
        vec3 physical = lit * 1.3 * transmittance + inscatter * 0.6;
        // Within the terrain's fog range the planet stays fog, matching the fogged edge of the real ground drawn over it.
        float fogEnd = TextureMat[3].z;
        float beyondTerrain = smoothstep(fogEnd, fogEnd * 1.25 + 16.0, planet.x * RADIUS_BLOCKS);
        color = mix(FogColor.rgb, 1.0 - exp(-physical * 1.4), clarity * beyondTerrain);
        alpha = 1.0;
    } else {
        vec3 light = inscatter;
        float mu = dot(rd, sun);
        // Glare around the sun in thin air.
        light += vec3(1.0, 0.96, 0.9) * (pow(max(mu, 0.0), 900.0) * 3.0 + pow(max(mu, 0.0), 40.0) * 0.08) * sunlight;
        vec3 stars = starField(starFrame(rd, TextureMat[2].z)) * starVisibility * transmittance;
        color = (1.0 - exp(-light * 1.4)) * glow + stars;
        alpha = 0.0;
    }
    fragColor = vec4(color * strength, alpha * strength);
}
