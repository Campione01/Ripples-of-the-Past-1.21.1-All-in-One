#version 330 core

// The light grid, laid out as the shape grid: each texel the optical depth of the far shadow steps (soul_cloud.glsl
// farShadow) from the middle of its cell, through the shape grid drawn just before.

#include "soul_common.glsl"
#include "soul_cloud.glsl"

out vec4 fragColor;

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    ivec2 tile = texel / SHAPE_SIDE;
    int rows = SHAPE_LAYERS / SHAPE_TILES;
    int i = tile.y / rows;
    int layer = (tile.y - i * rows) * SHAPE_TILES + tile.x;
    Shot s = shotOf(i);
    vec2 span = shapeSpan(s);
    vec2 xz = ((vec2(texel - tile * SHAPE_SIDE) + 0.5) / float(SHAPE_SIDE) - 0.5) * (2.0 * BOX_R);
    float y = span.x + (span.y - span.x) * (float(layer) + 0.5) / float(SHAPE_LAYERS);
    fragColor = vec4(farShadow(s, vec3(xz.x, y, xz.y)), 0.0);
}
