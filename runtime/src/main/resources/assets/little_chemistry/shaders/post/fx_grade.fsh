#version 330
#extension GL_ARB_separate_shader_objects : require

// Little Chemistry screen effects: wobble distortion, chromatic aberration and a colour grade of the world view.
// Grade = (saturation, contrast, brightness, aberration); Wobble = (distortion, speed, time seconds, blur radius).

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform LcScreenFx {
    vec4 Grade;
    vec4 Wobble;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    float amount = Wobble.x;
    if (amount > 0.0) {
        float t = Wobble.z * Wobble.y;
        vec2 offset = vec2(sin(uv.y * 23.0 + t * 5.3) + 0.5 * sin(uv.y * 57.0 - t * 7.1),
                           cos(uv.x * 19.0 + t * 4.7) + 0.5 * cos(uv.x * 43.0 + t * 6.3));
        uv = clamp(uv + offset * amount * 0.008, vec2(0.0), vec2(1.0));
    }
    vec3 color;
    float aberration = Grade.w;
    if (aberration > 0.0) {
        vec2 shift = (uv - 0.5) * aberration * 0.02;
        color = vec3(texture(InSampler, uv + shift).r, texture(InSampler, uv).g, texture(InSampler, uv - shift).b);
    } else {
        color = texture(InSampler, uv).rgb;
    }
    float luma = dot(color, vec3(0.299, 0.587, 0.114));
    color = mix(vec3(luma), color, Grade.x);
    color = (color - 0.5) * Grade.y + 0.5 + Grade.z;
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
