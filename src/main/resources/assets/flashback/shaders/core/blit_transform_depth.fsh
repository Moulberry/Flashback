#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

layout(std140) uniform TransformDepth {
    float near;
    float far;
};

void main() {
    float z = texture(InSampler, texCoord).r;

    // Linearize depth
    float linear = near * far / (far + z * (near - far));
    float normalized = linear / max(near, far);
    if (near > far) {
        normalized = 1.0 - normalized;
    }

    fragColor = vec4(normalized, 0.0, 0.0, 0.0);
}
