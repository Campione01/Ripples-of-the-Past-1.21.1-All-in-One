#version 330 core
// The whirlwind's funnel, realistic (CANON-FX.md 12.4.2), a VOLUME pass (premultiplied linear colour, coverage): a
// shell at the classic column's radius (0.55 r at the ground to r at 7 blocks, 0.18 R + 0.1 thick); along
// phi = theta - w t - 0.5 h three broad bands and fine streaks bent by the noise; fbm turning with it and rising 0.45
// block a tick; a skirt of thrown-up dust; wisps over the last 2 blocks. Lit by the sun (Henyey-Greenstein 0.45, a
// two-sample shadow toward it) and the sky. The lead-in ring is whirlwind_lead.fsh.
// CamPos is set per pass to the camera in the pass's frame (an anchor near the whirlwind), so the march's absolute
// positions stay small. Reference: realm/tools/realfx_items.py (whirlwind_density, draw_whirlwind) and realfx.march.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform vec3 Centre;        // the cast point on the ground, in the pass's frame
uniform float Radius;       // r
uniform float Clock;        // ticks since the column rose (tc)
uniform vec2 Turn;          // cos, sin of w Clock (a turn in 8 ticks), reduced on the CPU
uniform float Fade;         // in over 3 ticks, out over the last 5

const float WW_H = 7.0;
const float RISE = 0.45;
const float TWIST = 0.5;
const vec3 DUST_PALE = vec3(0.45626346, 0.40086363, 0.30167657);
const vec3 DUST_GROUND = vec3(0.16428423, 0.09930010, 0.04329769);

float density(vec3 P) {
    vec3 rel = P - Centre;
    float h = rel.y;
    if (h <= -0.05) return 0.0;
    float rr = length(rel.xz);
    float R = Radius * (0.55 + 0.45 * clamp(h, 0.0, WW_H) / WW_H);
    float w = 0.18 * R + 0.1;
    // the turning, rising frame: rel turned by -(w t + 0.5 h)
    float ct = cos(TWIST * h);
    float st = sin(TWIST * h);
    float ca = Turn.x * ct - Turn.y * st;
    float sa = -(Turn.y * ct + Turn.x * st);
    vec3 q = vec3(rel.x * ca - rel.z * sa, h - RISE * Clock, rel.x * sa + rel.z * ca);
    float n = fbm3(q * 1.1);
    // phi = theta - w t - 0.5 h is the turned position's angle (integer frequencies only, so no seam)
    float phi = atan(q.z, q.x);
    float band = pow(0.5 + 0.5 * cos(3.0 * phi), 1.5);
    float streak = 0.5 + 0.5 * cos(13.0 * phi + 6.0 * (n - 0.5) + 2.0 * h);
    float s = (rr - R * (0.92 + 0.16 * n)) / w;
    float shell = exp(-s * s);
    float sk1 = max(h, 0.0) / 0.5;
    float sk2 = (rr - 0.75 * Radius) / (0.35 * Radius + 0.2);
    float skirt = exp(-sk1 * sk1) * exp(-sk2 * sk2);
    float top = 1.0 - smoothstep(WW_H - 2.0, WW_H, h + 0.8 * (n - 0.5));
    float d = shell * (0.12 + 0.88 * band) * (0.3 + 0.7 * streak) * (0.15 + 1.5 * pow(n, 1.6))
            + skirt * (0.2 + 1.3 * pow(n, 1.3));
    return Fade * d * top;
}

vec3 albedo(vec3 P, float rho) {
    return mix(DUST_PALE, DUST_GROUND, 0.65 * exp(-max(P.y - Centre.y, 0.0) / 1.4));
}

#define REALFX_SHADOW
#include "realfx_volume.glsl"

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec3 d = rayAt(px);
    vec2 tt = cylinderHit(d, Centre - CamPos, Radius * 1.5 + 0.3, -0.05, WW_H);
    fragColor = realfxMarch(gl_FragCoord.xy, d, tt.x, min(tt.y, sceneDist(px)));
}
