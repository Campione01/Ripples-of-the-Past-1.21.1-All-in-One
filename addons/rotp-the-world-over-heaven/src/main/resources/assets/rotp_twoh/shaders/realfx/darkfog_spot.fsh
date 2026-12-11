#version 330 core
// The dark fog's energy spot (CANON-FX.md 12.4.5, the wiki's purple point on the ground), a SURFACE pass (linear HDR,
// added; frame size): on the opaque scene within 0.9 block of the centre and 0.2 of its height, a violet core (3.2 over
// 0.24 block, 0.7 over 0.5) and a white-hot point (0.07), times the pulse. Under the volumes, so the smoke hides it
// except through the fog's eye. Reference: realm/tools/realfx_items.py draw_dark_fog (the S layer).
#include "realfx_common.glsl"

uniform vec3 Centre;        // the field now, on the ground, camera-relative
uniform float Pulse;        // 1 for 3 ticks of every 10, else 0.7
uniform float Fade;

const vec3 SPOT = vec3(0.33445781, 0.07176145, 1.0);
const vec3 HOT = vec3(1.0, 0.85, 1.0);

out vec4 fragColor;

void main() {
    vec4 s = surfaceAt(DepthA, fullPx(gl_FragCoord.xy));
    vec3 rel = s.xyz - Centre;
    float r = length(rel.xz);
    if (s.w <= 0.0 || abs(rel.y) >= 0.2 || r >= 0.9) discard;
    float a = r / 0.24;
    float b = r / 0.5;
    float c = r / 0.07;
    fragColor = vec4(((3.2 * exp(-a * a) + 0.7 * exp(-b * b)) * SPOT + 1.2 * exp(-c * c) * HOT) * (Pulse * Fade), 0.0);
}
