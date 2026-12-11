#version 330 core
// The Heaven Armament's mini tornado, realistic, second version (CANON-FX.md 13.2, ADDENDUM-50 section 4; the owner,
// 2026-11-26: a thin layer of pale cool white-grey air, no gold, no light of its own), a VOLUME pass (premultiplied
// linear colour, coverage); RealMiniTornadoMath holds the same numbers (the GameTests compare them). On the shell at
// R(h) = r (0.55 + 0.45 h / 3.5), 0.1 R + 0.06 thick, along each of four helical lines (Line0-3: angle now, radius
// and height factors; 1.5 rad of twist per block) a sharp front 0.06 block ahead and a tail of 0.45 block behind (the turning direction), broken by fbm turning with the funnel (a turn in 6 ticks, 0.8 rad per
// block) and rising 0.35 block a tick; a faint even shell; a thin skirt of grey dust; the top risen to Top, thinning
// over its last 0.8 block. Under each held body (Held0-3: feet in the pass's frame, lift; HeldW their half widths) a
// thin ring (tube 0.05) and a faint jet. Lit by the sun (near even scattering, PhaseG 0.1) and the sky; no shadow, no
// point light, no emission. The lines themselves are the shared line medium (RealFxBatch.lineGlow, rgb 0 + tint), not
// this pass. Cost (the user barraging stands at the funnel's edge, the whole frame marched): the march starts a block
// from the eye (the haze is thinned to nothing there); a step outside the analytic region the haze can be in (the cone
// annulus 0.74 R - 0.12 to 1.26 R + 0.12, two of the lines' widths each side, up to the risen top; the skirt below 0.6
// block; the held bodies' cushions) returns at once, and one whose noise-free bound is under 0.002 returns before the
// noise. The CPU takes fewer, longer steps when the eye is near the axis (RealMiniTornadoMath.marchSteps). Reference:
// the smoke lane's prototype mini_tornado_v2.py (density, albedo, draw_real) and realfx.march.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform vec3 Centre;        // the target's feet on the ground, in the pass's frame
uniform float Radius;       // r (the message's, 1.5)
uniform float Clock;        // ticks since it started
uniform vec2 Turn;          // cos, sin of w Clock (a turn in 6 ticks), reduced on the CPU
uniform float Fade;         // in over 3 ticks, out over the last 5
uniform float Top;          // how high it has risen (3.5 after 3 ticks)
uniform vec3 Line0;         // a line's angle at the ground now (its own + w Clock, reduced to [0, 2 pi) on the CPU),
uniform vec3 Line1;         //   its radius factor, its height factor
uniform vec3 Line2;
uniform vec3 Line3;
uniform vec4 Held0;         // a held body's feet (xyz, the pass's frame) and lift (w; under 0.05: none)
uniform vec4 Held1;
uniform vec4 Held2;
uniform vec4 Held3;
uniform vec4 HeldW;         // their half widths

const float MINI_H = 3.5;
const float RISE = 0.35;
const float NOISE_TWIST = 0.8;
const float LINE_TWIST = 1.5;
const float TAIL = 0.45;
const float FRONT = 0.06;
const vec3 AIR_ALB = vec3(0.42996287, 0.45524919, 0.47692455);
const vec3 GROUND_ALB = vec3(0.34935078, 0.34935078, 0.36186719);

float trail(vec3 line, float th, float h, float rr, float R) {
    if (h >= MINI_H * line.z) return 0.0;
    float d = th - (line.x + LINE_TWIST * h);
    d -= 2.0 * REALFX_PI * floor((d + REALFX_PI) / (2.0 * REALFX_PI));
    float arc = d * R * line.y;
    float a = max(arc, 0.0) / FRONT;
    float s = (rr - R * line.y) / (0.1 * R + 0.06);
    return exp(-a * a) * exp(-max(-arc, 0.0) / TAIL) * exp(-s * s);
}

bool nearCushion(vec4 held, float hw, vec3 P) {
    if (held.w < 0.05) return false;
    vec3 r2 = P - held.xyz;
    return dot(r2.xz, r2.xz) < pow(max(hw + 0.31, 2.0 * hw), 2.0) && r2.y > -held.w - 0.01 && r2.y < 0.15;
}

float cushion(vec4 held, float hw, vec3 P, float n) {
    if (held.w < 0.05) return 0.0;
    vec3 r2 = P - held.xyz;
    float q2 = length(r2.xz);
    float a = (q2 - (hw + 0.16)) / 0.05;
    float b = (r2.y + 0.03) / 0.05;
    float ring = exp(-a * a) * exp(-b * b);
    float below = (r2.y < 0.0 && r2.y > -held.w) ? 1.0 : 0.0;
    float c = q2 / (hw * 0.8);
    float jet = exp(-c * c) * below;
    return (0.8 * ring * (0.5 + n) + 0.18 * jet * (0.3 + n)) * min(1.0, held.w / 0.4);
}

float density(vec3 P) {
    vec3 rel = P - Centre;
    float h = rel.y;
    if (h <= -0.05) return 0.0;
    float eye = length(P - CamPos);
    if (eye <= 1.0) return 0.0;
    float rr = length(rel.xz);
    float R = Radius * (0.55 + 0.45 * clamp(h, 0.0, MINI_H) / MINI_H);
    bool c0 = nearCushion(Held0, HeldW.x, P);
    bool c1 = nearCushion(Held1, HeldW.y, P);
    bool c2 = nearCushion(Held2, HeldW.z, P);
    bool c3 = nearCushion(Held3, HeldW.w, P);
    bool held = c0 || c1 || c2 || c3;
    if (!held && h >= 0.6 && (rr < 0.74 * R - 0.12 || rr > 1.26 * R + 0.12 || h >= Top + 0.2)) return 0.0;
    float th = atan(rel.z, rel.x);
    float tr = max(max(trail(Line0, th, h, rr, R), trail(Line1, th, h, rr, R)),
                   max(trail(Line2, th, h, rr, R), trail(Line3, th, h, rr, R)));
    float s = (rr - R) / (0.12 * R + 0.08);
    float shell = exp(-s * s);
    float sk1 = max(h, 0.0) / 0.3;
    float sk2 = (rr - 0.75 * Radius) / (0.3 * Radius + 0.15);
    float skirt = exp(-sk1 * sk1) * exp(-sk2 * sk2);
    float fade = Fade * smoothstep(1.0, 2.8, eye);   // thin near the eye: the user barraging 2 blocks away sees through
    // the most the noise could make of it: under this a step shows nothing, so no noise lookups
    if (!held && fade * (0.5 * tr + 0.075 * shell + 0.28 * skirt) < 2.0e-3) return 0.0;
    float ct = cos(NOISE_TWIST * h);
    float st = sin(NOISE_TWIST * h);
    float ca = Turn.x * ct - Turn.y * st;
    float sa = -(Turn.y * ct + Turn.x * st);
    vec3 q = vec3(rel.x * ca - rel.z * sa, h - RISE * Clock, rel.x * sa + rel.z * ca);
    float n = fbm3(q * 2.0);
    float cut = 1.0 - smoothstep(Top - 0.8, Top, h + 0.4 * (n - 0.5));
    float d = (0.4 * tr * (0.45 + 0.8 * n) + 0.05 * shell * (0.5 + n)) * cut + 0.35 * skirt * (0.1 + 0.7 * pow(n, 1.3));
    if (c0) d += cushion(Held0, HeldW.x, P, n);
    if (c1) d += cushion(Held1, HeldW.y, P, n);
    if (c2) d += cushion(Held2, HeldW.z, P, n);
    if (c3) d += cushion(Held3, HeldW.w, P, n);
    return fade * d;
}

vec3 albedo(vec3 P, float rho) {
    float h = max(P.y - Centre.y, 0.0);
    return mix(AIR_ALB, GROUND_ALB, 0.5 * exp(-h / 0.35));
}

#include "realfx_volume.glsl"

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec3 d = rayAt(px);
    vec2 tt = cylinderHit(d, Centre - CamPos, Radius * 1.25 + 0.25, -0.05, MINI_H + 0.1);
    fragColor = realfxMarch(gl_FragCoord.xy, d, max(tt.x, 1.0), min(tt.y, sceneDist(px)));
}
