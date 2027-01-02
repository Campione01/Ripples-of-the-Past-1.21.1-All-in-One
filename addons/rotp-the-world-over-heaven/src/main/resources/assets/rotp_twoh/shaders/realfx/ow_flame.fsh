#version 330 core
// The Stand's aura as the overwriting lets it stand and flare up on a body (AuraFlare). Mist and tongues are refaura.fsh's,
// formula by formula: on the aura's own plane, a rising violet mist and the flame tongues over it, black at their tips, as
// premultiplied colour into the VOLUME layer (Mode 0), their light into EMISSION (Mode 1). What is the flare's comes besides,
// with light at the breast; and it lies over the body in any case, where the aura does so only with Iris. In one's own view
// the plane is the picture itself.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

const int MAX_TONGUES = 56;
const float PX = 1.0 / 16.0;

uniform sampler2D DepthB;     // with the bodies in it, as the frame is
uniform int Mode;             // 0 volume, 1 emission
uniform bool OwnEyes;
uniform vec3 PlaneO;          // the plane's origin (the body's centre moved behind it), camera-relative
uniform vec3 Middle;          // the body's own centre, camera-relative
uniform float HalfWide;       // half the body's width
uniform float Feet;           // how high its feet are from its centre, below 0
uniform vec2 MistR;           // the mist's radii (x, y)
uniform float MistPhase;      // the aura's: where the mist's edge tongues start
uniform float Seed13;         // and the noise's third axis
uniform float Clock;          // the aura's, in ticks
uniform float K;              // the aura's own strength, 0 while it is not up
uniform float Breath;         // how much mist and light the flare adds, 0 to 1
uniform vec3 Breast;          // the light at the breast: height, radius, strength
uniform int Count;
uniform vec4 Tongue[MAX_TONGUES * 5]; // refaura.fsh's; the last number is 1 for the flare's own, 0 for the aura's
uniform vec3 DeepVeil;
uniform vec3 MidVeil;
uniform vec3 Ink;
uniform vec3 MidGlow;
uniform vec3 LiteGlow;

// refaura.fsh's, to be kept alike
const float MIST_NOISE = 2.2;
const float MIST_RISE = 0.05;
const float MIST_FLAME = 0.15;
const float MASS_FLAME = 0.22;
const float MASS_TONGUES = 7.0;
const float MASS_SPIN = 0.35;
const float MIST_ALPHA = 0.45;
const float MIST_GLOW = 0.3;
const float TONGUE_ALPHA = 0.7;
const float TONGUE_WIDEN = 1.4;
const float TONGUE_GLOW = 0.6;
const float HIDDEN_FROM = 0.25;
const float PI = 3.14159265358979;

// with Iris the composite shows at 60 % what lies over a body, and so the aura is seen; without it as much light as comes to
// the same there once it has saturated
const float OVER_A_BODY = 0.38;
// of the flare's light by night: the aura's own is the most there may be, and there is more of it here
const float NIGHT = 0.70;

out vec4 fragColor;

// the mist's edge (x its ellipse) at angle phi from straight up
float massEdge(float phi) {
    float side = phi >= 0.0 ? 1.0 : -1.0;
    float a = abs(phi);
    float tongue = 0.5 + 0.5 * sin(MASS_TONGUES * a - MASS_SPIN * Clock + MistPhase + side * 0.9);
    tongue = tongue * tongue * tongue;
    float up = 1.0 + 0.35 * max(cos(phi), 0.0);
    float down = 0.55 + 0.45 * min(1.0, (PI - a) / 0.9);
    return (1.0 + MASS_FLAME * tongue * up) * down;
}

vec2 spinePoint(int t, int i) {
    vec4 v = Tongue[t * 5 + i / 2];
    return (i & 1) == 0 ? v.xy : v.zw;
}

// how far p is from the straight line between tongue t's root and its tip: nothing of the tongue is farther off than its bound
float fromChord(int t, vec2 p) {
    vec2 a = Tongue[t * 5].xy;
    vec2 u = Tongue[t * 5 + 3].xy - a;
    float q = clamp(dot(p - a, u) / max(dot(u, u), 1.0e-12), 0.0, 1.0);
    return length(a + u * q - p);
}

// (s along the spine 0..1, distance) of the closest point of tongue t's spine
vec2 closest(int t, vec2 p) {
    float bestS = 0.0;
    float bestD = 1.0e9;
    for (int i = 0; i < 6; i++) {
        vec2 a = spinePoint(t, i);
        vec2 u = spinePoint(t, i + 1) - a;
        float q = clamp(dot(p - a, u) / max(dot(u, u), 1.0e-12), 0.0, 1.0);
        float d = length(a + u * q - p);
        if (d < bestD) {
            bestD = d;
            bestS = (float(i) + q) / 6.0;
        }
    }
    return vec2(bestS, bestD);
}

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec2 p;
    float auras = 1.0;  // how much is seen here of what is the aura's own, and of what is the flare's
    float flares = 1.0;
    if (OwnEyes) {
        p = (px - 0.5 * FullSize) / (0.5 * FullSize.y);
    } else {
        vec3 d = rayAt(px);
        float along = dot(d, Fwd);
        float tt = dot(PlaneO, Fwd) / (abs(along) < 1.0e-9 ? 1.0e-9 : along);
        if (tt <= 0.0) discard;
        auras = 1.0 - smoothstep(0.0, HIDDEN_FROM, tt * along - sceneViewZ(px));
        // the body wears the flare; what stands before the body hides it
        vec4 there = surfaceAt(DepthB, px);
        float nearer = there.w > 0.0 ? dot(Middle, Fwd) - dot(there.xyz, Fwd) : -1.0e9;
        flares = 1.0 - smoothstep(HalfWide + 0.40, HalfWide + 0.65, nearer);
        // on the body alone: on the ground before the flame's plane it would cut the flame off in a straight line
        vec3 on = there.xyz - Middle;
        bool worn = there.w > 0.0 && max(abs(on.x), abs(on.z)) < HalfWide + 0.34 && on.y > Feet + 0.02;
        if (worn) flares *= mix(OVER_A_BODY, 1.0, auras);
        if (max(auras, flares) <= 0.0) discard;
        vec3 rel = d * tt - PlaneO;
        p = vec2(dot(rel, CamRight), dot(rel, CamUp));
    }
    float day = clamp((dot(SunColor + Ambient, REALFX_LUMA) - 0.10) / 1.40, 0.0, 1.0);
    float light = mix(NIGHT, 1.0, day);

    vec3 col = vec3(0.0);
    float alpha = 0.0;
    vec3 glow = vec3(0.0);
    if (!OwnEyes) {
        float e = 1.0 + (massEdge(atan(p.x, p.y)) - 1.0) * (MIST_FLAME / MASS_FLAME);
        float q = length(p / MistR) / e;
        float nm = fbm2(vec3(p.x * MIST_NOISE, p.y * MIST_NOISE - Clock * MIST_RISE, Seed13));
        float flare = Breath * flares;
        float much = max(K * auras, flare);
        if (Mode == 0) {
            float am = MIST_ALPHA * (1.0 - smoothstep(0.6, 1.0, q)) * (0.35 + 0.65 * nm) * much;
            col = am * DeepVeil;
            alpha = am;
        } else {
            // torn and drawn out upwards, or it would be a ball
            vec2 b = vec2(p.x + 0.35 * (nm - 0.5), (p.y - Breast.x) * (p.y > Breast.x ? 0.55 : 1.0)) / (Breast.y * (0.55 + 0.9 * nm));
            glow = MIST_GLOW * (1.0 - smoothstep(0.3, 0.9, q)) * max(K * auras, light * flare) * MidGlow
                    + Breast.z * light * flares * exp(-dot(b, b)) * mix(MidGlow, LiteGlow, 0.8);
        }
    }
    for (int t = 0; t < MAX_TONGUES; t++) {
        if (t >= Count) break;
        vec4 tail = Tongue[t * 5 + 3];
        vec4 more = Tongue[t * 5 + 4];
        if (fromChord(t, p) > more.z) continue;
        float life = more.x * (more.w > 0.5 ? flares : auras);
        float g = tail.w;
        vec2 sd = closest(t, p);
        float s = sd.x;
        float hw = max(0.5 * tail.z * PX * (1.0 - 0.6 * s) * TONGUE_WIDEN, 1.0e-4);
        if (Mode == 0) {
            float nz = fbm2(vec3(s * 3.0 - Clock * 0.12, sd.y * 8.0, more.y + Seed13));
            float a = TONGUE_ALPHA * life * sqrt(g) * (1.0 - smoothstep(0.1, 1.15, sd.y / hw))
                    * (1.0 - smoothstep(0.45, 1.0, s)) * (0.55 + 0.45 * nz);
            float m = smoothstep(0.1, 0.6, s);
            vec3 c = MidVeil * (1.0 - m) + (DeepVeil * 0.6 + Ink * 0.4) * m;
            col = a * c + (1.0 - a) * col;
            alpha = a + (1.0 - a) * alpha;
        } else {
            float r = sd.y / (0.4 * hw);
            float tip = clamp(1.0 - s, 0.0, 1.0);
            glow += TONGUE_GLOW * (more.w > 0.5 ? light : 1.0) * life * exp(-r * r) * tip * tip * LiteGlow;
        }
    }
    if (Mode == 0 ? alpha < 0.0005 : glow.b < 0.0005) discard;
    fragColor = Mode == 0 ? vec4(col, alpha) : vec4(glow, 0.0);
}
