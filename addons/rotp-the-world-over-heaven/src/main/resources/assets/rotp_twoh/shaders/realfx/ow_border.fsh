#version 330 core
// The border of a place: a thin line of violet light on the ground that is there, with a breath of it beside the line. For
// the SURFACE layer, mixed by the most, so that two stretches do not add up where they meet.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform sampler2D FrameCopy;
uniform float HalfWide;
uniform float Clock;
uniform vec3 MidGlow;
uniform vec3 LiteGlow;

const float THIN = 0.028;   // half the line's width in blocks
const float SOFT = 0.10;    // so far behind the surface it is still seen: grass and carpets stand over the ground

in vec2 vAt;
in vec3 vPlace;
flat in float vMuch;

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    float pixel = fwidth(vAt.y);
    if (sceneViewZ(px) - dot(vPlace, Fwd) < -SOFT) discard;
    float x = abs(vAt.y);
    float n = fbm2(vec3(vAt.x * 0.55, vAt.y * 1.5, Clock * 0.012));
    float thin = max(THIN * (0.75 + 0.5 * n), 0.75 * pixel);
    float core = exp(-(x * x) / (thin * thin));
    float breath = exp(-x / 0.10) * (0.25 + 1.1 * n) * (1.0 - smoothstep(0.6 * HalfWide, HalfWide, x));
    // the breath lights the ground by its own colour, the line is light of its own
    vec3 ground = toLin(texelFetch(FrameCopy, ivec2(px), 0).rgb);
    vec3 c = (0.22 + 0.62 * n) * core * mix(MidGlow, LiteGlow, 0.75)
            + breath * MidGlow * (0.05 + 1.1 * dot(ground, REALFX_LUMA));
    c *= vMuch;
    if (c.b < 0.0008) discard;
    fragColor = vec4(c, 0.0);
}
