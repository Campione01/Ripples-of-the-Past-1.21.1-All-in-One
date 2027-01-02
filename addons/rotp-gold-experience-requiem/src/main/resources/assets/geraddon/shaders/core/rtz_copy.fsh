#version 150

// A golden copy of a body under a shader pack (GerRtzPackCopy): the body in full light, in the rewind's gold, as the game draws
// it without a pack.

// The Stand queue drops what has no coverage at all.
const float LEAST_COVERAGE = 1.0 / 255.0;

uniform sampler2D Sampler0;
uniform vec3 Gold;
uniform float Opacity;

in vec4 tint;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 skin = texture(Sampler0, texCoord0) * tint;
    if (skin.a < 0.1) {
        discard;
    }
    float coverage = max(skin.a * Opacity, LEAST_COVERAGE);
    // The queue takes the colour multiplied by its coverage already.
    fragColor = vec4(skin.rgb * Gold * coverage, coverage);
}
