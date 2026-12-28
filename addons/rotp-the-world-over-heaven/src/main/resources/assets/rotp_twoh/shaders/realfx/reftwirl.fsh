#version 330 core
// The erase's twirl and the light warp of the other overwrites (ADDENDUM-55 sections 10 to 11.2; refvideo_proto
// twirl_source, EraseTwirl.source), one region per draw, over the finished frame (after a pack's final image): a pixel
// whose ray meets the plane through Centre (camera-relative, turned to the camera) inside the ellipse Radii takes its
// colour from the copy of the frame at the point the twirl maps it to; every other pixel is left alone (discarded).
// Smooth 0: the nearest pixel (classic); 1: four depth-limited bilinear taps along the turn (realistic). No colour is added.
// Only the target's envelope twists (TW-OWFX-2): the surface this frame's depth puts at the pixel, and at every pixel
// the twist takes from, must lie in the ellipsoid of the half axes Radii (x across, y up, in world axes) round Centre,
// the share easing to 0 over its outer EDGE; a pixel in front of it or behind it, on the sky, or a sample off the frame
// keeps the pixel's own colour. The cells of the pixel fronts over written blocks (Keep*, nearest pixel only) neither turn
// nor are taken: they stay whole while the block under them bends, the old one on their one side, the new one on the other.
#include "realfx_common.glsl"

uniform sampler2D Copy;       // the frame before this region was twisted
uniform sampler2D SceneDepth; // this frame's scene: raw window depth (R32F copy)
uniform vec3 Centre;
uniform vec2 Radii;
uniform float Strength;
uniform float MaxTwist;       // radians at the centre at full strength
uniform float Power;          // the twist falls as (1 - r)^Power
uniform float Pinch;          // the local pinch at full strength
uniform int Smooth;

const int KEEP_MOST = 24;             // RefTwirlPass.Keep.MOST
uniform int KeepCount;
uniform sampler2D KeepSheet;          // the cells of every front; an empty one has no alpha, and is white where the front has passed
uniform vec4 KeepFrom[KEEP_MOST];     // the box's lowest corner, camera-relative; w: its place on the sheet, right
uniform vec4 KeepSize[KEEP_MOST];     // its size in blocks; w: its place on the sheet, up
uniform vec3 KeepCells;               // cells of a block, cells of a face's place, how far the cells stand off the box

const float ON_THE_BOX = 0.02;        // so near to where the cells stand a surface is theirs, in blocks
const int TAPS = 4;
const float BLUR = 0.08;
const float EDGE = 0.25;      // the envelope's outer part over which the twist's share eases to 0

out vec4 fragColor;

// the plane point (blocks from the centre, right and up) the twirl takes the colour of (x, y) from
vec2 source(vec2 p, float dphi) {
    vec2 uv = p / Radii;
    float r = length(uv);
    float q = 1.0 - r;
    float w = pow(q, Power);
    float phi = Strength * MaxTwist * w + dphi * w;
    float k = 1.0 + Strength * Pinch * q * q * q;
    float c = cos(-phi);
    float s = sin(-phi);
    return vec2(c * uv.x - s * uv.y, s * uv.x + c * uv.y) * k * Radii;
}

vec2 sourcePx(vec2 p, float dphi) {
    vec2 sp = source(p, dphi);
    return projectPx(Centre + CamRight * sp.x + CamUp * sp.y);
}

// the share of the twist the surface at a frame pixel takes: 1 inside the target's envelope, easing to 0 at its edge;
// 0 for the sky and off the frame
float envelope(vec2 px) {
    if (any(lessThan(px, vec2(0.0))) || any(greaterThanEqual(px, FullSize))) return 0.0;
    vec4 s = surfaceAt(SceneDepth, px);
    if (s.w <= 0.0) return 0.0;
    float e = length((s.xyz - Centre) / vec3(Radii.x, Radii.y, Radii.x));
    return 1.0 - smoothstep(1.0 - EDGE, 1.0, e);
}

const int ELSEWHERE = 0;
const int BEFORE = 1;         // the old block, which the front has not reached
const int FRONT = 2;
const int PASSED = 3;         // the new block

// what of a written block the surface at a frame pixel is. A front's place holds its faces as PixelBlocks has them, from
// left to right down, up, north and over them south, west, east; a row runs along x, on the faces west and east along z, and
// the rows lie over one another along y, on the faces down and up along z
int part(vec2 px) {
    if (KeepCount == 0) return ELSEWHERE;
    vec4 s = surfaceAt(SceneDepth, px);
    if (s.w <= 0.0) return ELSEWHERE;
    for (int i = 0; i < KeepCount; i++) {
        vec3 size = KeepSize[i].xyz;
        vec3 at = s.xyz - KeepFrom[i].xyz;
        vec3 low = -at - KeepCells.z;          // how far beyond where the cells stand, for the lower face of each axis
        vec3 high = at - size - KeepCells.z;
        vec3 beyond = max(low, high);
        float most = max(beyond.x, max(beyond.y, beyond.z));
        if (abs(most) > ON_THE_BOX) continue;
        int axis = beyond.y == most ? 1 : beyond.z == most ? 2 : 0;
        int face = (axis == 1 ? 0 : axis == 2 ? 2 : 4) + (high[axis] > low[axis] ? 1 : 0);
        int row = axis == 0 ? 2 : 0;
        int rows = axis == 1 ? 2 : 1;
        vec2 cells = clamp(floor(vec2(size[row], size[rows]) * KeepCells.x + 0.5), 1.0, KeepCells.y);
        vec2 cell = clamp(floor(vec2(at[row] / size[row], at[rows] / size[rows]) * cells), vec2(0.0), cells - 1.0);
        ivec2 texel = ivec2(KeepFrom[i].w, KeepSize[i].w) + ivec2(face % 3, face / 3) * int(KeepCells.y) + ivec2(cell);
        vec4 colour = texelFetch(KeepSheet, texel, 0);
        return colour.a > 0.5 ? FRONT : colour.r > 0.5 ? PASSED : BEFORE;
    }
    return ELSEWHERE;
}

// the old block bends in itself, and so does the new one: neither comes up on the other's side of the front
bool kept(vec2 px, vec2 from) {
    int here = part(px);
    int there = part(from);
    return here == FRONT || there == FRONT || here != ELSEWHERE && there != ELSEWHERE && here != there;
}

vec4 warpTexel(vec4 own, ivec2 at, float mappedShare) {
    // Preserve clamp-to-edge for an in-frame sample and check the depth of the actual texel fetched.
    at = clamp(at, ivec2(0), ivec2(FullSize) - 1);
    float share = min(mappedShare, envelope(vec2(at) + 0.5));
    if (share <= 0.0) return own;
    return mix(own, texelFetch(Copy, at, 0), share);
}

vec4 warpBilinear(vec4 own, vec2 sp) {
    float mappedShare = envelope(sp);
    if (mappedShare <= 0.0) return own;
    // Bilinear filtering is centred on texels. Rejected texels keep their weight and use the output pixel's colour.
    vec2 texel = sp - 0.5;
    ivec2 at = ivec2(floor(texel));
    vec2 weight = fract(texel);
    vec4 lower = mix(warpTexel(own, at, mappedShare), warpTexel(own, at + ivec2(1, 0), mappedShare), weight.x);
    vec4 upper = mix(warpTexel(own, at + ivec2(0, 1), mappedShare), warpTexel(own, at + ivec2(1, 1), mappedShare), weight.x);
    return mix(lower, upper, weight.y);
}

void main() {
    vec2 px = gl_FragCoord.xy;
    vec3 d = rayAt(px);
    float dn = dot(d, Fwd);
    if (dn <= 1.0e-6) discard;
    vec3 rel = d * (dot(Centre, Fwd) / dn) - Centre;
    vec2 p = vec2(dot(rel, CamRight), dot(rel, CamUp));
    if (length(p / Radii) >= 1.0) discard;
    float inside = envelope(px);
    if (inside <= 0.0) discard;
    vec4 own = texelFetch(Copy, ivec2(px), 0);
    if (Smooth == 0) {
        ivec2 at = ivec2(floor(sourcePx(p, 0.0)));
        if (kept(px, vec2(at) + 0.5)) discard;
        vec4 taken = texelFetch(Copy, clamp(at, ivec2(0), ivec2(FullSize) - 1), 0);
        fragColor = mix(own, taken, inside * envelope(vec2(at) + 0.5));
    } else {
        vec4 sum = vec4(0.0);
        for (int j = 0; j < TAPS; j++) {
            float dphi = (float(j) - 0.5 * float(TAPS - 1)) * BLUR * Strength;
            vec2 sp = sourcePx(p, dphi);
            sum += warpBilinear(own, sp);
        }
        fragColor = mix(own, sum / float(TAPS), inside);
    }
}
