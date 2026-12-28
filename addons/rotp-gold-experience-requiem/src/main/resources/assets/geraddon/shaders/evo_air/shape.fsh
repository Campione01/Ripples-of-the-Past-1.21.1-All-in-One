#version 330 core

// The outline the flame clings to, first half: Requiem as the evolution's own pass has drawn him, without what has fallen
// off him. The user's body is drawn over it (body.vsh), the larger value wins.

#include "../../evo_real/include/evo_common.glsl"
#include "window.glsl"

// the middle of Requiem's body from the eye, and how far his body reaches from it: across, down, up
uniform vec3 Figure;
uniform vec3 FigureReach;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec2 at = picture(uv);
    vec2 step_ = 0.25 * fwidth(at);
    float cover = 0.0;
    for (int k = 0; k < 4; k++) {
        vec2 q = clamp(at + (vec2(k & 1, k >> 1) * 2.0 - 1.0) * step_, vec2(0.002), vec2(0.998));
        vec4 p = figurePoint(q);
        vec3 off = p.xyz - Figure;
        if (p.w > 0.0 && length(off.xz) < FigureReach.x && off.y > -FigureReach.y && off.y < FigureReach.z) {
            cover += 0.25;
        }
    }
    fragColor = vec4(cover, 0.0, 0.0, 1.0);
}
