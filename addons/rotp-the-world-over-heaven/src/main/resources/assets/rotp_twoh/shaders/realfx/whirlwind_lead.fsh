#version 330 core
// The whirlwind's lead-in, realistic (CANON-FX.md 12.4.2: the classic's 10 ticks, so the target sees it coming), a
// VOLUME pass: a ring of dust swirling low on the ground at the target, 0.6 r growing to r, kicked up for 2 ticks of
// every 5. Lit as the funnel (Henyey-Greenstein 0.3, a two-sample shadow toward the sun). CamPos: the camera in the
// pass's frame, as whirlwind.fsh. Reference: realm/tools/realfx_items.py (lead_ring_density, draw_whirlwind).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform vec3 Centre;        // the target's feet on the ground, in the pass's frame
uniform float Clock;        // ticks since the cast
uniform vec2 Turn;          // cos, sin of 0.35 Clock, reduced on the CPU
uniform float RingR;        // 0.6 r growing to r
uniform float Pulse;        // 1 for 2 ticks of every 5, else 0.35

const vec3 RING_ALBEDO = vec3(0.18071266, 0.10923011, 0.04762746);

float density(vec3 P) {
    vec3 rel = P - Centre;
    float h = rel.y;
    if (h <= -0.05) return 0.0;
    float rw = (length(rel.xz) - RingR) / 0.22;
    float hh = max(h, 0.0) / (0.18 + 0.15 * Pulse);
    float ring = exp(-rw * rw) * exp(-hh * hh);
    float gain = 0.5 + 0.8 * Pulse;
    // the noise term is at most 1.6: under this the march skips the sample anyway
    if (ring * 1.6 * gain <= 1.0e-5) return 0.0;
    // (cos, sin)(theta - 0.35 t) times the distance: rel.xz turned back by 0.35 t
    vec2 xz = vec2(rel.x * Turn.x + rel.z * Turn.y, rel.z * Turn.x - rel.x * Turn.y);
    float n = fbm3(vec3(xz.x * 1.3, h * 1.5 - Clock * 0.05, xz.y * 1.3));
    return ring * (0.2 + 1.4 * pow(n, 1.3)) * gain;
}

vec3 albedo(vec3 P, float rho) {
    return RING_ALBEDO;
}

#define REALFX_SHADOW
#include "realfx_volume.glsl"

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec3 d = rayAt(px);
    vec2 tt = cylinderHit(d, Centre - CamPos, RingR + 0.6, -0.05, 0.9);
    fragColor = realfxMarch(gl_FragCoord.xy, d, tt.x, min(tt.y, sceneDist(px)));
}
