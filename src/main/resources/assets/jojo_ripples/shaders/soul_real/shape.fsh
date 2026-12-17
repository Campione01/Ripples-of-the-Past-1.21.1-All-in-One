#version 330 core

// The shape grid (an atlas, soul_common.glsl tileOf), the drawn souls' rows: each texel the cloud's shape before its
// erosion (soul_shape.glsl shapeAt) at the middle of its cell.

#include "soul_common.glsl"
#include "soul_shape.glsl"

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
    fragColor = shapeAt(s, vec3(xz.x, y, xz.y));
}
