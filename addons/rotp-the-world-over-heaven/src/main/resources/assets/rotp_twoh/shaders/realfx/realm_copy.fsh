#version 330 core
// The reality copy's realistic light (REALM-FX.md 11.4, phase B3; realm55_copy.band_glow and scan_curtain, their
// "real" branches), a SURFACE pass (linear HDR, added; frame size): the blocks the server has just placed glow
// 0.75 e^(-below / 0.45) on the opaque scene within the copy radius (+0.5) and 1.6 blocks under the build front (the
// pipeline's bloom softens it, as the prototype's blur); a faint curtain on the radius from the ground's top to the
// front adds 0.02 + 0.12 h^2 at each of its two crossings nearer than the scene (h: the fraction of the way up).
#include "realfx_common.glsl"

uniform vec3 Centre;    // the copy's middle at the ground's top, camera-relative
uniform float Radius;   // the copy radius
uniform float Front;    // the build front's height above the ground's top
uniform float Fade;     // 1 while building, to 0 over 10 ticks after COMPLETE
uniform vec3 Band;      // linear tint of the band
uniform vec3 Curtain;   // linear tint of the curtain

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec4 s = surfaceAt(DepthA, px);
    vec3 c = vec3(0.0);
    float dist = 1.0e9;
    if (s.w > 0.0) {
        vec3 rel = s.xyz - Centre;
        dist = length(s.xyz);
        float below = Front - rel.y;
        if (length(rel.xz) < Radius + 0.5 && below > -0.02 && below < 1.6) {
            c += Band * (0.75 * exp(-max(below, 0.0) / 0.45));
        }
    }
    vec3 d = rayAt(px);
    vec2 oc = -Centre.xz;
    float a = max(dot(d.xz, d.xz), 1.0e-9);
    float b = 2.0 * dot(oc, d.xz);
    float cc = dot(oc, oc) - Radius * Radius;
    float disc = b * b - 4.0 * a * cc;
    if (disc > 0.0 && Front > 0.0) {
        float sq = sqrt(disc);
        for (int i = 0; i < 2; i++) {
            float t = (-b + (i == 0 ? -sq : sq)) / (2.0 * a);
            float hy = d.y * t - Centre.y;
            if (t > 0.0 && hy >= 0.0 && hy < Front && t < dist) {
                float h = clamp(hy / Front, 0.0, 0.999);
                c += Curtain * (0.02 + 0.12 * h * h);
            }
        }
    }
    if (dot(c, c) <= 0.0) discard;
    fragColor = vec4(c * Fade, 0.0);
}
