#version 330 core
// For each texel of a body's field the nearest one where the body is not seen (x, y) and the nearest one where it is (z, w),
// by jump flooding; below 0 where none has been found. Jump 0 begins: a texel is what the pixel under its middle is. What
// stands before the body ends it as its own outline does, so nothing flows under a fist.
// With Edge, for a layer: the nearest one where the body is seen (x, y), and the nearest one farther within than its edge (z, w).
#include "bend_field.glsl"

uniform int Jump;
uniform sampler2D Found;
uniform sampler2D GroupDepth;       // of the body alone, 1 where it is not
uniform sampler2D SceneDepth;
uniform vec2 DepthRange;            // a depth d lies x / ((1 - d) + d y) blocks before the eye
uniform vec3 Hidden;                // BendField.Body.hidden
uniform float Edge;                 // BendField.EDGE_SHARE, 0 for a mark

out vec4 fragColor;

#include "bend_seen.glsl"

void main() {
    ivec2 here = ivec2(gl_FragCoord.xy);
    if (Jump == 0) {
        ivec2 px = clamp(pixelAt(here), ivec2(0), textureSize(GroupDepth, 0) - 1);
        bool seen = isSeen(px);
        if (Edge > 0.0) {
            fragColor = vec4(seen ? vec2(here) : vec2(-1.0), seen && isWithin(px) ? vec2(here) : vec2(-1.0));
            return;
        }
        fragColor = seen ? vec4(-1.0, -1.0, here) : vec4(here, -1.0, -1.0);
        return;
    }
    vec4 best = vec4(-1.0);
    vec2 least = vec2(1.0e12);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 at = here + ivec2(x, y) * Jump;
            if (any(lessThan(at, ivec2(0))) || any(greaterThan(at, lastTexel()))) continue;
            vec4 found = texelFetch(Found, at, 0);
            vec2 off = found.xy - vec2(here);
            float squared = dot(off, off);
            if (found.x >= 0.0 && squared < least.x) {
                least.x = squared;
                best.xy = found.xy;
            }
            off = found.zw - vec2(here);
            squared = dot(off, off);
            if (found.z >= 0.0 && squared < least.y) {
                least.y = squared;
                best.zw = found.zw;
            }
        }
    }
    fragColor = best;
}
