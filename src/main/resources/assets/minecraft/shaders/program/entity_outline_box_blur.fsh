#version 150

// Replaces the vanilla pass. Same five-texel window and the same alpha (half the sum of the five samples, the vanilla
// 2.5 times the mean), but the colour is the mean of the samples weighted by their alpha. Vanilla divides the colour by
// 2.5 without regard to alpha, so every blur pass pulled the colour towards the transparent black beside the outline.
// The taps land on texel centres, so the linear filter the chain sets for this pass changes nothing.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 sampleStep;

out vec4 fragColor;

void main() {
    vec3 colour = vec3(0.0);
    float coverage = 0.0;
    for (int tap = -2; tap <= 2; tap++) {
        vec4 sampled = texture(DiffuseSampler, texCoord + sampleStep * float(tap));
        colour += sampled.rgb * sampled.a;
        coverage += sampled.a;
    }
    fragColor = vec4(coverage > 0.0 ? colour / coverage : vec3(0.0), coverage * 0.5);
}
