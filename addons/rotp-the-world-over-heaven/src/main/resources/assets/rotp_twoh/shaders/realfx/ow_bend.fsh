#version 330 core
// The moment one writes on oneself, before one's own eyes: the whole picture, drawn anew from its copy, is twisted round its
// middle in one short push. It turns most in a ring about halfway out; round the crosshair and at the very edge it stays as
// it is, so that one can still aim and no border shows.
#include "realfx_common.glsl"

uniform sampler2D FrameCopy; // the finished frame (display values)
uniform float Amount;        // 0 to 1, with the game's own setting for such effects in it

const float MOST = 0.1222;   // radians, 7 degrees
const vec2 CALM = vec2(0.10, 0.34); // from the middle, in heights of the picture: none yet, and all of it
const vec2 EDGE = vec2(0.50, 1.00); // of the way to the picture's edge: still all of it, and none

out vec4 fragColor;

void main() {
    vec2 px = gl_FragCoord.xy;
    vec2 middle = 0.5 * FullSize;
    vec2 way = px - middle;
    vec2 at = abs(way) / middle;
    float turn = Amount * MOST * smoothstep(CALM.x, CALM.y, length(way) / FullSize.y)
            * (1.0 - smoothstep(EDGE.x, EDGE.y, max(at.x, at.y)));
    float c = cos(turn);
    float s = sin(turn);
    vec2 from = middle + vec2(c * way.x - s * way.y, s * way.x + c * way.y);
    fragColor = vec4(texture(FrameCopy, clamp(from, vec2(0.5), FullSize - 0.5) / FullSize).rgb, 1.0);
}
