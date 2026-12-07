#version 330
#extension GL_ARB_separate_shader_objects : require

// Little Chemistry screen effects: one direction of a box blur whose radius (LcScreenFx.Wobble.w) changes per frame.

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform LcBlurDir {
    vec2 BlurDir;
};

layout(std140) uniform LcScreenFx {
    vec4 Grade;
    vec4 Wobble;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    float radius = round(Wobble.w);
    if (radius < 0.5) {
        fragColor = texture(InSampler, texCoord);
        return;
    }
    vec2 sampleStep = BlurDir / InSize;
    vec4 blurred = vec4(0.0);
    for (float a = -radius + 0.5; a <= radius; a += 2.0) {
        blurred += texture(InSampler, texCoord + sampleStep * a);
    }
    blurred += texture(InSampler, texCoord + sampleStep * radius) / 2.0;
    fragColor = blurred / (radius + 0.5);
}
