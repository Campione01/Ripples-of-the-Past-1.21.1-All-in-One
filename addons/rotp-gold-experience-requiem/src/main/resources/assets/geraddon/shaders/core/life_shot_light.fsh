#version 150

#moj_import <fog.glsl>

// The lights at both ends of Life Shot's beam, -1 to 1 across their card: soft light, and square chips with a glow round them.

uniform float FogStart;
uniform float FogEnd;

in vec2 spot;
in vec4 light;
in float vertexDistance;

out vec4 fragColor;

// A chip is laid over what is behind it, soft light is added to it. The chip's card is this far off in x.
const float CHIP_OFFSET = 8.0;
// The card's edge in sizes of what is drawn on it; GerBeamLight has the same number.
const float CARD_SIZES = 2.6;
const float CHIP_GLOW = 0.34;
const float CHIP_FALLOFF = 0.75;
const float LEAST_COVERAGE = 1.0 / 255.0;

float glow(vec2 p, float falloff) {
    return max(exp(-falloff * dot(p, p)) - exp(-falloff * CARD_SIZES * CARD_SIZES), 0.0);
}

void main() {
    bool chip = spot.x > 0.5 * CHIP_OFFSET;
    vec2 p = (chip ? vec2(spot.x - CHIP_OFFSET, spot.y) : spot) * CARD_SIZES;
    float reach = max(abs(p.x), abs(p.y));
    float pixel = max(fwidth(reach), 1.0e-3);
    float shape = chip ? max(1.0 - smoothstep(1.0 - pixel, 1.0 + pixel, reach), CHIP_GLOW * glow(p, CHIP_FALLOFF)) : glow(p, 1.0);
    float strength = shape * light.a * linear_fog_fade(vertexDistance, FogStart, FogEnd);
    if (strength < LEAST_COVERAGE) discard;
    // The Stand queue drops what has no coverage at all, so added light keeps the least there is.
    fragColor = vec4(light.rgb * strength, chip ? strength : LEAST_COVERAGE);
}
