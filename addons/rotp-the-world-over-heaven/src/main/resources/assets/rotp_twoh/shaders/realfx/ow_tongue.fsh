#version 330 core
// A single tongue as the Stand's aura's are (refaura.fsh), lavender at the root and black at the tip, and a small dark haze
// beside it where asked. Premultiplied into the VOLUME layer (Mode 0), its light into EMISSION (Mode 1). Mode 2 draws no
// tongue: where the haze would be it takes back what the layer holds (blend LIT: a half leaves it as it is).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform int Mode;
uniform vec3 DeepVeil;
uniform vec3 MidVeil;
uniform vec3 Ink;
uniform vec3 MidGlow;
uniform vec3 LiteGlow;

const float TONGUE_ALPHA = 0.7;
const float TONGUE_GLOW = 0.6;
const float HAZE_ALPHA = 0.62;
const float SOFT = 0.12;
const float TAKEN_BACK = 0.88;
// of its light by night: the same light would be a lamp there
const float NIGHT = 0.45;

flat in vec2 vRoot;
flat in vec2 vMid;
flat in vec2 vTip;
flat in vec2 vHaze;
flat in vec4 vShape;
flat in float vPixel;
flat in float vZ;
flat in float vClock;

out vec4 fragColor;

// where along a to b the closest point lies, and how far it is
vec2 on(vec2 a, vec2 b, vec2 p) {
    vec2 u = b - a;
    float q = clamp(dot(p - a, u) / max(dot(u, u), 1.0e-9), 0.0, 1.0);
    return vec2(q, length(a + u * q - p));
}

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    // the light on the body itself is taken back too: so far (the half width) it may reach before the point that was struck
    float reach = Mode == 2 ? vShape.x : 0.0;
    float seen = clamp((sceneViewZ(px) - vZ + reach) / SOFT + 1.0, 0.0, 1.0);
    if (seen <= 0.0) discard;
    if (Mode == 2) {
        vec2 away = (px * vPixel - vHaze) / vShape.w;
        float ragged = fbm2(vec3(away * 2.2, vShape.z + 0.05 * vClock)) - 0.5;
        float back = TAKEN_BACK * vShape.y * seen * (1.0 - smoothstep(0.40, 1.0, length(away) + 0.6 * ragged));
        if (back < 0.004) discard;
        fragColor = vec4(vec3(0.5 * (1.0 - back)), 1.0);
        return;
    }
    vec2 p = px * vPixel;
    float first = length(vMid - vRoot);
    float second = length(vTip - vMid);
    float whole = max(first + second, 1.0e-4);
    vec2 one = on(vRoot, vMid, p);
    vec2 two = on(vMid, vTip, p);
    vec2 sd = one.y <= two.y ? vec2(one.x * first / whole, one.y) : vec2((first + two.x * second) / whole, two.y);
    float s = sd.x;
    float hw = max(vShape.x * (1.0 - 0.6 * s), 0.7 * vPixel);
    float much = vShape.y * seen;
    if (Mode == 0) {
        float nz = fbm2(vec3(s * whole * 4.0 - vClock * 0.12, sd.y * 9.0, vShape.z));
        float a = TONGUE_ALPHA * much * (1.0 - smoothstep(0.1, 1.15, sd.y / hw + 0.5 * (nz - 0.5)))
                * (1.0 - smoothstep(0.45, 1.0, s)) * (0.55 + 0.45 * nz);
        vec3 col = a * mix(MidVeil, DeepVeil * 0.6 + Ink * 0.4, smoothstep(0.1, 0.6, s));
        if (vShape.w > 0.0) {
            // it lies along the thing it surrounds and frays upwards: a ball would be a thing of its own
            vec2 h = (p - vHaze) / vShape.w;
            vec2 axis = vRoot - vHaze;
            axis = length(axis) > 1.0e-3 ? normalize(axis) : vec2(1.0, 0.0);
            float nh = fbm3(vec3(h.x * 1.5, h.y * 1.0 - vClock * 0.03, vShape.z + 3.7));
            vec2 lies = vec2(dot(h, axis), dot(h, vec2(-axis.y, axis.x)));
            float b = HAZE_ALPHA * much * (1.0 - smoothstep(0.10, 1.0, length(lies * vec2(1.0, h.y > 0.0 ? 1.7 : 3.0)) + 1.9 * (nh - 0.5)))
                    * (1.0 - smoothstep(0.75, 1.15, length(h)));
            col = b * (DeepVeil * 0.5 + Ink * 0.5) + (1.0 - b) * col;
            a = b + (1.0 - b) * a;
        }
        if (a < 0.002) discard;
        fragColor = vec4(col, a);
    } else {
        float r = sd.y / (0.55 * hw);
        float tip = 1.0 - s;
        vec3 glow = TONGUE_GLOW * much * exp(-r * r) * tip * tip * tip * LiteGlow;
        float q = length(p - vRoot) / (1.1 * vShape.x);
        glow += 0.20 * much * exp(-q * q) * mix(MidGlow, LiteGlow, 0.7);
        float day = clamp((dot(SunColor + Ambient, REALFX_LUMA) - 0.10) / 1.40, 0.0, 1.0);
        glow *= mix(NIGHT, 1.0, day);
        if (glow.b < 0.0005) discard;
        fragColor = vec4(glow, 0.0);
    }
}
