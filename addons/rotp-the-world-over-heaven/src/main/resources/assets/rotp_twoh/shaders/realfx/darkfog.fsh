#version 330 core
// The dark fog, realistic (CANON-FX.md 12.4.5), a VOLUME pass: black smoke hugging the ground over the field and its
// wake (the field now and up to 8 places it was). Each puff: horizontal 1 - smoothstep(0.45, 1, r / R) with r warped by
// a low noise, thick at the ground and gone 0.28 block above a billowing top (0.1 to 0.7 block); the density eroded by
// fbm into lumps; an eye of 0.35 to 1.3 blocks round the energy spot, whose violet light reaches into the smoke
// through a crude optical depth (the shared point light). Extinction 1.25 a block, no sun shadow. CamPos: the camera in
// the pass's frame (the field's anchor). Reference: realm/tools/realfx_items.py (fog_density, draw_dark_fog).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform vec4 Puff0;         // xyz: the field now, on the ground, in the pass's frame; w: 1
uniform vec4 Puff1;         // the wake, newest first: xyz where the field was, w its weight (0: none)
uniform vec4 Puff2;
uniform vec4 Puff3;
uniform vec4 Puff4;
uniform vec4 Puff5;
uniform vec4 Puff6;
uniform vec4 Puff7;
uniform vec4 Puff8;
uniform int Puffs;          // 1 to 9
uniform float Radius;       // R (wider while it fades)
uniform float Clock;        // the field's age in ticks
uniform float Fade;         // 1 while the server sends it; to 0 over 10 ticks after 3 silent ones
uniform vec3 BoxBase;       // the bounding cylinder: the centre of its base (pass's frame), radius, height
uniform float BoxR;
uniform float BoxH;

const vec3 ALBEDO = vec3(0.02589750, 0.01774451, 0.03575443);

// one puff's share; the nine are summed by name: an array indexed in a loop goes to slow local memory
float puff(vec4 q, vec3 P, float warp, float n2) {
    vec3 rel = P - q.xyz;
    if (q.w <= 0.0 || rel.y <= -0.05) return 0.0;
    float hor = 1.0 - smoothstep(0.45, 1.0, length(rel.xz) / Radius * warp);
    float top = 0.12 + 0.6 * n2 * hor;
    return q.w * hor * exp(-max(rel.y - top, 0.0) / 0.28);
}

float density(vec3 P) {
    float n2 = fbm1(P * 0.45 + vec3(Clock * 0.01, 0.0, 0.0) + 7.3);
    float warp = 1.0 + 0.6 * (n2 - 0.5);
    float tot = puff(Puff0, P, warp, n2);
    if (Puffs > 1) {
        tot += puff(Puff1, P, warp, n2) + puff(Puff2, P, warp, n2) + puff(Puff3, P, warp, n2) + puff(Puff4, P, warp, n2)
                + puff(Puff5, P, warp, n2) + puff(Puff6, P, warp, n2) + puff(Puff7, P, warp, n2) + puff(Puff8, P, warp, n2);
    }
    // outside every puff's footprint the density is exactly 0: no need for the fbm
    if (tot <= 0.0) return 0.0;
    float n = fbm3(P * vec3(0.9, 1.3, 0.9) + vec3(Clock * 0.012, -Clock * 0.035, -Clock * 0.008));
    float shape = min(tot, 1.2);
    float eye = smoothstep(0.35, 1.3, length(P.xz - Puff0.xz) + 0.25 * (n - 0.5));
    return Fade * shape * smoothstep(0.34, 0.66, n + 0.3 * shape) * 1.5 * (0.15 + 0.85 * eye);
}

vec3 albedo(vec3 P, float rho) {
    return ALBEDO;
}

#define REALFX_POINT_LIGHT
#include "realfx_volume.glsl"

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec3 d = rayAt(px);
    vec2 tt = cylinderHit(d, BoxBase - CamPos, BoxR, 0.0, BoxH);
    fragColor = realfxMarch(gl_FragCoord.xy, d, tt.x, min(tt.y, sceneDist(px)));
}
