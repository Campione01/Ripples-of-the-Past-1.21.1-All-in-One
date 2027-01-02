#version 330 core
// The reference-video aura's realistic version (ADDENDUM-55 sections 1, 9; refvideo_proto.real_aura_pass_v2), one body
// per pass: on a plane turned to the camera BEHIND blocks behind the body's centre, a rising violet mist (first) and the
// flame tongues over it (oldest first) as premultiplied colour into the VOLUME layer (Mode 0), or their glows into
// EMISSION (Mode 1). Hidden, softly, where the opaque scene is nearer than the plane.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"

const int MAX_TONGUES = 42;
const float PX = 1.0 / 16.0;

uniform int Mode;             // 0 volume, 1 emission
uniform vec3 PlaneO;          // the plane's origin (the body's centre moved BEHIND away), camera-relative
uniform vec2 MistR;           // the mist's radii (x, y)
uniform float MistPhase;      // (seed % 97) * 0.37: where its edge tongues start
uniform float Seed13;         // (seed % 997) * 0.13: the noise's third axis
uniform float Clock;          // ticks
uniform float K;              // strength: the setting times the cast envelope
uniform int Count;            // live tongues
uniform vec4 Tongue[MAX_TONGUES * 5]; // per tongue: (p0 p1) (p2 p3) (p4 p5) (p6, w0 in texels, g) (life, slot * 0.71, bound, 0)
uniform vec3 DeepVeil;        // hexlin(DEEP) * 0.4
uniform vec3 MidVeil;         // hexlin(MID) * 0.35
uniform vec3 Ink;             // hexlin(INK)
uniform vec3 MidGlow;         // lin(MID)
uniform vec3 LiteGlow;        // lin(LITE)

const float MIST_MAX = 0.8;
const vec2 MIST_EDGE = vec2(0.6, 1.0);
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
const float PI = 3.14159265358979;
// So many blocks before the plane the scene hides it wholly, and up to there little by little: the ground before the plane
// would cut the flame off in a straight line. Less than the plane lies behind the body's middle (RefAura.BEHIND), so only
// limbs that reach back come into it. As the core's aura has it.
const float HIDDEN_FROM = 0.25;

out vec4 fragColor;

// the mist's edge (x its ellipse) at angle phi from straight up: tongues that travel up both sides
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
    vec3 d = rayAt(px);
    vec3 n = -Fwd;
    float dn = dot(d, n);
    float tt = dot(PlaneO, n) / (abs(dn) < 1.0e-9 ? 1.0e-9 : dn);
    if (tt <= 0.0) discard;
    float shown = 1.0 - smoothstep(0.0, HIDDEN_FROM, tt * dot(d, Fwd) - sceneViewZ(px));
    if (shown <= 0.0) discard;
    vec3 rel = d * tt - PlaneO;
    vec2 p = vec2(dot(rel, CamRight), dot(rel, CamUp));

    float rho = length(p / MistR);
    float e = 1.0 + (massEdge(atan(p.x, p.y)) - 1.0) * (MIST_FLAME / MASS_FLAME);
    float q = rho / e;
    vec3 col = vec3(0.0);
    float alpha = 0.0;
    vec3 glow = vec3(0.0);
    if (Mode == 0) {
        float nm = fbm2(vec3(p.x * MIST_NOISE, p.y * MIST_NOISE - Clock * MIST_RISE, Seed13));
        float am = MIST_ALPHA / MIST_MAX * MIST_MAX * (1.0 - smoothstep(MIST_EDGE.x, MIST_EDGE.y, q)) * (0.35 + 0.65 * nm) * K;
        col = am * DeepVeil;
        alpha = am;
    } else {
        glow = MIST_GLOW * K * (1.0 - smoothstep(0.3, 0.9, q)) * MidGlow;
    }
    for (int t = 0; t < MAX_TONGUES; t++) {
        if (t >= Count) break;
        vec4 tail = Tongue[t * 5 + 3];
        vec4 more = Tongue[t * 5 + 4];
        if (fromChord(t, p) > more.z) continue;
        float life = more.x;
        float g = tail.w;
        vec2 sd = closest(t, p);
        float s = sd.x;
        float hw = max(0.5 * tail.z * PX * (1.0 - 0.6 * s) * TONGUE_WIDEN, 1.0e-4);
        if (Mode == 0) {
            float nz = fbm2(vec3(s * 3.0 - Clock * 0.12, sd.y * 8.0, more.y + Seed13));
            float a = TONGUE_ALPHA * K * life * sqrt(g) * (1.0 - smoothstep(0.1, 1.15, sd.y / hw))
                    * (1.0 - smoothstep(0.45, 1.0, s)) * (0.55 + 0.45 * nz);
            float m = smoothstep(0.1, 0.6, s);
            vec3 c = MidVeil * (1.0 - m) + (DeepVeil * 0.6 + Ink * 0.4) * m;
            col = a * c + (1.0 - a) * col;
            alpha = a + (1.0 - a) * alpha;
        } else {
            float r = sd.y / (0.4 * hw);
            float tip = clamp(1.0 - s, 0.0, 1.0);
            glow += TONGUE_GLOW * K * life * exp(-r * r) * tip * tip * LiteGlow;
        }
    }
    fragColor = shown * (Mode == 0 ? vec4(col, alpha) : vec4(glow, 0.0));
}
