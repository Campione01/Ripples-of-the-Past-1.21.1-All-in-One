#version 330 core
// A scorch on the scene's surfaces into the distortion layer's third channel, at the volume target's size (CANON-FX.md
// 12.3; realfx_items.bolt_ground): darkening, its edge made ragged by the surface's noise.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"

flat in vec4 vCentre;
flat in vec4 vKind;
flat in vec4 vG1;
flat in vec4 vG2;
flat in vec4 vG3;

layout(location = 0) out vec4 outDistort;
layout(location = 1) out vec4 outVolume;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec4 s = surfaceAt(DepthA, px);
    if (s.w <= 0.0) discard;
    vec3 rel = s.xyz - vCentre.xyz;
    if (abs(rel.y) >= vKind.y) discard;
    float r = length(rel.xz);
    if (r >= vCentre.w) discard;
    // the noise is measured from the scorch's centre (no precision lost far from the world's origin)
    float n = fbm3(vec3(rel.x * vG2.w, 0.0, rel.z * vG2.w) + vKind.z);
    float rr = r + vG2.z * (n - 0.5);
    float k = (1.0 - smoothstep(vG3.x, vG3.y, rr)) * vKind.w;
    if (k <= 1.0e-4) discard;
    outDistort = vec4(0.0, 0.0, k, 0.0);
    outVolume = vec4(0.0);
}
