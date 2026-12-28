#version 330 core

// Mist and clouds laid over the picture at its full size: of the small picture's nearest points those count that ended at
// the same distance, so no edge of a body or a block runs out into the mist.

#include "../../evo_real/include/evo_common.glsl"

uniform sampler2D Small;
uniform sampler2D Stops;
uniform float Strength;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float stop = min(min(figure.w == 0.0 ? FAR : length(figure.xyz), scene.w == 0.0 ? FAR : length(scene.xyz)), 1000.0);
    ivec2 size = textureSize(Small, 0);
    vec2 at = uv * vec2(size) - 0.5;
    ivec2 base = ivec2(floor(at));
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int y = -1; y <= 2; y++) {
        for (int x = -1; x <= 2; x++) {
            ivec2 q = clamp(base + ivec2(x, y), ivec2(0), size - 1);
            vec2 off = abs(vec2(base + ivec2(x, y)) - at) * 0.5;
            float w = (1.0 - off.x) * (1.0 - off.y);
            w = w * w * exp(-min(abs(texelFetch(Stops, q, 0).r - stop), 60.0) / (0.05 * stop + 0.05)) + 1.0e-6;
            sum += texelFetch(Small, q, 0) * w;
            weights += w;
        }
    }
    fragColor = sum / weights * Strength;
}
