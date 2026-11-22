#version 150

uniform sampler2D DepthSampler;

in vec2 texCoord0;

out vec4 fragColor;

void main() {
    float depth = texture(DepthSampler, texCoord0).r;
    // A private target's clear depth: nothing of its own to write here.
    if (depth >= 1.0) {
        discard;
    }
    fragColor = vec4(0.0);
    gl_FragDepth = depth;
}
