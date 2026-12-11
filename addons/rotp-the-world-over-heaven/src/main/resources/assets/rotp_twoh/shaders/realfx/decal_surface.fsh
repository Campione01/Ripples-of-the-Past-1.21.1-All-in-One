#version 330 core
// Light given off by the scene's surfaces into the surface layer (CANON-FX.md 12.3): kind 0 a glow of three Gaussians
// round the centre (the dark fog's energy spot), kind 1 embers where the surface's noise is over a threshold inside a
// radius (a bolt's scorch). Only on surfaces within the height tolerance of the centre; the surface layer goes under the
// volumes, so smoke covers it.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"

flat in vec4 vCentre;
flat in vec4 vKind;
flat in vec4 vG1;
flat in vec4 vG2;
flat in vec4 vG3;

out vec4 fragColor;

void main() {
    vec2 px = gl_FragCoord.xy;
    vec4 s = surfaceAt(DepthA, px);
    if (s.w <= 0.0) discard;
    vec3 rel = s.xyz - vCentre.xyz;
    if (abs(rel.y) >= vKind.y) discard;
    float r = length(rel.xz);
    if (r >= vCentre.w) discard;
    vec3 e;
    if (vKind.x < 0.5) {
        e = vG1.rgb * exp(-(r / vG1.w) * (r / vG1.w)) + vG2.rgb * exp(-(r / vG2.w) * (r / vG2.w))
                + vG3.rgb * exp(-(r / vG3.w) * (r / vG3.w));
    } else {
        // the noise is measured from the mark's centre (no precision lost far from the world's origin)
        float n = fbm3(vec3(rel.x * vG2.w, 0.0, rel.z * vG2.w) + vKind.z);
        float rr = r + vG2.z * (n - 0.5);
        if (n <= vG2.x || rr >= vG2.y) discard;
        e = vG1.rgb * (n - vG2.x) / (1.0 - vG2.x);
    }
    e *= vKind.w;
    if (max(e.r, max(e.g, e.b)) <= 1.0e-5) discard;
    fragColor = vec4(e, 0.0);
}
