#version 330 core
// The realistic rifts (CANON-FX.md 12.4.7; realfx_items.rift_open_px, draw_rift_real, rift_ground_light), drawn from the
// atlas's distance field (RealRiftSdf): an opening is where the field exceeds (1 - open) x the sprite's largest value,
// its outline smooth and antialiased over one screen pixel.
// Mode 0, the opening (into the frame: in the world with the depth test and no shader pack, or after a pack's final
//   image where depth copy B shows it in front): the realm's background through it (heaven_static, the same squeezed
//   view as the classic), the walls of a ground crack 0.12 block down, a blotch's sheen screened over the ground.
// Mode 1, the rim's light (into the free light, behind nothing nearer in depth copy A): pale violet, gold where a slow
//   noise says so.
// Mode 2, the light a crack spills on the ground round it (surface light), Mode 3 the shimmer of the air over it
//   (distortion, x right and y up; its noise measured from the crack's corner, not from the world's origin).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform sampler2D Sampler1;   // sky_cube.png
uniform sampler2D Sampler2;   // galaxy.png
uniform sampler2D Sampler3;   // galaxy_wash.png
uniform float HeavenTime;     // the realm's clock, seconds
uniform float FloorY;
#define Time HeavenTime
#include "../../include/heaven_static.glsl"
#undef Time

uniform sampler2D RiftSdf;    // 512 x 512, R32F, texels (positive inside)
uniform sampler2D DepthB;
uniform int Mode;
uniform int UseDepth;
uniform vec3 CameraRel;
uniform float YSqueeze;

in vec2 vUv;
in vec3 vRel;
flat in vec4 vC0;
flat in vec3 vU;
flat in vec3 vV;
flat in vec4 vCell;
flat in vec4 vState;

out vec4 fragColor;

const vec3 RIM_LIN = vec3(0.592438, 0.394083, 0.875138);   // hexlin(0xC9A7F0)
const vec3 GOLD_LIN = vec3(0.907547, 0.592438, 0.108711);  // hexlin(0xF4C95D)
const vec3 WALL_LIN = vec3(0.003862, 0.001694, 0.002446);  // to_lin(0.08, 0.055, 0.065)
const float WALL_DEPTH = 0.12;
const float SHEEN_GAIN = 2.2;

float sdfSample(ivec2 q, ivec2 size) {
    if (q.x < 0 || q.y < 0 || q.x >= size.x || q.y >= size.y) return -1000.0;
    return texelFetch(RiftSdf, ivec2(vCell.xy * 2.0) + q, 0).r;
}

// bilinear between the samples; x counts them from the first one's centre
float sdfBetween(vec2 x, ivec2 size) {
    vec2 f0 = floor(x);
    vec2 f = x - f0;
    ivec2 i0 = ivec2(f0);
    float a = mix(sdfSample(i0, size), sdfSample(i0 + ivec2(1, 0), size), f.x);
    float b = mix(sdfSample(i0 + ivec2(0, 1), size), sdfSample(i0 + ivec2(1, 1), size), f.x);
    return mix(a, b, f.y);
}

// the field at the sprite's uv, bilinear between its samples with everything off the sprite far outside (-1000), as
// realfx_items.sdf_at: near the sprite's border the field falls away, so its box never shows
float sdfAt(vec2 uv) {
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) return -1000.0;
    ivec2 size = ivec2(vCell.zw * 2.0 + 0.5);
    return sdfBetween(uv * vec2(size) - 0.5, size);
}

// the same field going on past the sprite's outermost samples, for what a crack casts round it: the value at the nearest
// of them less the way from there in texels (two samples each), so its light runs out instead of ending at the box
float sdfAround(vec2 uv) {
    ivec2 size = ivec2(vCell.zw * 2.0 + 0.5);
    vec2 x = uv * vec2(size) - 0.5;
    vec2 nearest = clamp(x, vec2(0.0), vec2(size) - 1.0);
    return sdfBetween(nearest, size) - length(x - nearest) * 0.5;
}

// nothing in depth copy B within one render pixel nearer than the opening (the classic overlay's rule)
bool inFront(vec2 px, vec3 dir, float dist) {
    float tolerance = 0.05 + 0.005 * dist;
    for (int j = -1; j <= 1; j++) {
        for (int i = -1; i <= 1; i++) {
            float d = rayDist(dir, rawDepthAt(DepthB, px + vec2(float(i), float(j)) / DepthScale));
            if (dist > d + tolerance) return false;
        }
    }
    return true;
}

void main() {
    vec2 px = Mode == 3 ? fullPx(gl_FragCoord.xy) : gl_FragCoord.xy;
    int kind = int(vC0.w + 0.5);
    float sx = length(vU);
    float sz = length(vV);
    float tpb = vCell.z / sx;
    float thr = vState.z * (1.0 - vState.x);
    if (Mode >= 2) {
        vec4 surf = surfaceAt(DepthA, px);
        if (surf.w <= 0.0) discard;
        vec3 rel = surf.xyz - vC0.xyz;
        vec3 mid = vC0.xyz + (vU + vV) * 0.5;
        vec3 fromMid = surf.xyz - mid;
        if (abs(fromMid.y) >= 0.06 || abs(fromMid.x) >= sx * 0.5 + 0.8 || abs(fromMid.z) >= sx * 0.5 + 0.8) discard;
        vec2 uv = vec2(dot(rel, vU) / (sx * sx), dot(rel, vV) / (sz * sz));
        float s = sdfAround(uv);
        float outside = max(thr - s, 0.0) / tpb;
        float win = 1.0 - smoothstep(0.16, 0.26, outside);
        float beyond = s < thr ? 1.0 : 0.0;
        if (Mode == 2) {
            float glow = exp(-outside / 0.08) * beyond * 0.6 * vState.x * win;
            if (glow <= 1.0e-5) discard;
            fragColor = vec4(RIM_LIN / max(RIM_LIN.r, max(RIM_LIN.g, RIM_LIN.b)) * glow, 0.0);
        } else {
            float shimmer = exp(-outside / 0.12) * beyond * vState.x * win;
            if (shimmer <= 1.0e-4) discard;
            vec3 q = rel * 3.0 + vec3(vState.w * 7.31, Time * 0.08, vState.w * 3.17);
            float amp = 1.6 * (FullSize.y / 800.0);
            fragColor = vec4(vec2(fbm3(q) - 0.5, -(fbm3(q + 23.1) - 0.5)) * 2.0 * amp * shimmer, 0.0, 0.0);
        }
        return;
    }
    float s = sdfAt(vUv);
    float dist = length(vRel);
    vec3 dir = vRel / max(dist, 1.0e-6);
    float z = max(dot(vRel, Fwd), 0.05);
    float cov = clamp((s - thr) / max(z * PixelAngle * tpb, 1.0e-3) + 0.5, 0.0, 1.0);
    if (Mode == 1) {
        if (dist > sceneDist(px) + 0.05 + 0.005 * dist) discard;
        float idx = vState.w;
        float gold = smoothstep(0.58, 0.70, fbm3(vec3(vUv.x * vCell.z / 6.0 + idx * 3.1, vUv.y * vCell.w / 6.0, idx * 0.7)));
        vec3 rim = mix(RIM_LIN / max(RIM_LIN.r, max(RIM_LIN.g, RIM_LIN.b)),
                GOLD_LIN / max(GOLD_LIN.r, max(GOLD_LIN.g, GOLD_LIN.b)), gold);
        float e = s - thr;
        float band = exp(-(e / 0.45) * (e / 0.45)) * 1.9 + exp(-max(e, 0.0) / 0.8) * (e > 0.0 ? 1.0 : 0.0) * 0.10;
        if (kind == 2) band *= 0.12;
        float k = band * clamp(cov + 0.35 * (s > thr - 1.0 ? 1.0 : 0.0), 0.0, 1.0);
        if (k <= 1.0e-5) discard;
        fragColor = vec4(rim * k, 0.0);
        return;
    }
    if (cov <= 0.004) discard;
    if (UseDepth != 0 && !inFront(px, dir, dist)) discard;
    vec3 squeezed = normalize(vec3(dir.x, dir.y * YSqueeze, dir.z));
    vec3 col = clamp(heavenStatic(squeezed, CameraRel, 0.0, 0.0), 0.0, 1.0);
    if (kind == 2) {
        // screened over the ground (ONE, ONE_MINUS_SRC_COLOR): it can only brighten
        fragColor = vec4(clamp(col * SHEEN_GAIN, 0.0, 1.0) * cov * vState.y, 1.0);
        return;
    }
    if (kind == 0) {
        // the walls: the view ray a little under the ground, in the sprite's own axes
        vec2 l = vec2(dot(dir, vU) / sx, dot(dir, vV) / sz);
        float down = max(-dir.y, 0.05);
        float s2 = sdfAt(vUv + l / down * WALL_DEPTH / vec2(sx, sz));
        float wall = ss(thr + 0.6, thr - 0.6, s2);
        float lit = exp(-max(s - thr, 0.0) / 1.5);
        vec3 wallCol = toDisplay(WALL_LIN + toLin(RIM_LIN) * (0.10 * lit));
        col = mix(col, wallCol, wall);
    }
    fragColor = vec4(col, cov);
}
