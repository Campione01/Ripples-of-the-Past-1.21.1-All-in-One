#version 330 core
// The environment rules' realistic pass (ADDENDUM-52 section 3; env_mock.relight, haze and real_motes' pressed dust)
// over the finished frame (a pack's final image too), before the realistic batch draws the drops, flakes and motes over
// it. Up to four rules. Across a wall the scene is lit as the far side: each scene pixel's light-map colour (sky 15) by
// which side of the wall it is on (smoothed over 1.5 blocks) over the camera's, clamped, on the display values: darker
// as a multiply, brighter along the luminance curve 1 - (1 - L)^r with the hue kept (a pack has tone-mapped the frame).
// Block light cannot be told apart in screen space: a torch across the wall changes with the sky light. From inside, the
// sky's last 12 degrees over the horizon lean toward the world's fog colour. Then, in linear light, each rule's medium
// filling its cylinder (sigma at the ground falling off exp(-y / H), its optical depth in closed form, the sky's rays to
// 600 blocks) and strong gravity's pressed dust (a slab over the ground within 14 blocks), each behind the ones before.
#include "realfx_common.glsl"
#include "realfx_light.glsl"

uniform sampler2D Frame;        // the frame's copy (display values)
uniform int HasDepth;           // 0: no depth copy this frame (everything counts as the sky)
uniform int ZoneCount;          // 0..4
uniform vec4 ZoneGeo[4];        // the wall's centre x, z (camera-relative), radius (1e6: no wall), the ground under it (camera-relative y)
uniform vec4 ZoneIn[4];         // the rule's own light-map colour (sky 15), 1 when the scene across its wall is relit
uniform vec4 ZoneOut[4];        // the world's, the horizon band's weight (the camera inside)
uniform vec4 ZoneHaze[4];       // its medium's sigma at the ground and scale height, the pressed dust's tau per block and height
uniform vec4 ZoneColour[4];     // the medium's colour (linear)
uniform vec3 CamLight;          // the camera's light-map colour (sky 15)
uniform vec3 BandColour;        // the world's fog colour (display values)
uniform vec3 DustColour;        // the ground's dust under the camera's light (linear)
uniform vec2 RelightRange;      // the ratio's clamp

out vec4 fragColor;

const float SKY_DIST = 600.0;

vec3 scaleLight(vec3 c, vec3 ratio) {
    float r = dot(ratio, REALFX_LUMA);
    if (r > 1.0) {
        float l = clamp(dot(c, REALFX_LUMA), 1.0e-4, 1.0);
        float k = (1.0 - pow(1.0 - l, r)) / l;
        return clamp(c * k * ratio / max(r, 1.0e-6), 0.0, 1.0);
    }
    return clamp(c * ratio, 0.0, 1.0);
}

// where the ray is inside the rule's upright cylinder (bedrock to zenith), clipped to [0, tmax]; x >= y: nowhere
vec2 inside(vec3 d, vec4 geo, float tmax) {
    vec2 o = -geo.xy;
    float a = max(dot(d.xz, d.xz), 1.0e-12);
    float b = 2.0 * dot(o, d.xz);
    float c = dot(o, o) - geo.z * geo.z;
    float disc = b * b - 4.0 * a * c;
    if (disc <= 0.0) return vec2(1.0, 0.0);
    float sq = sqrt(disc);
    return vec2(max((-b - sq) / (2.0 * a), 0.0), min((-b + sq) / (2.0 * a), tmax));
}

// optical depth of sigma e^(-(y - base) / h) along y = t dy over [t0, t1] (below the base counts as the base)
float tauExp(float dy, float t0, float t1, float sigma, float h, float base) {
    float y0 = max(t0 * dy, base);
    float y1 = max(t1 * dy, base);
    float e0 = exp(-(y0 - base) / h);
    float e1 = exp(-(y1 - base) / h);
    return abs(dy) < 1.0e-4 ? sigma * e0 * (t1 - t0) : sigma * h * (e0 - e1) / dy;
}

void main() {
    vec2 px = floor(gl_FragCoord.xy) + 0.5;
    vec3 d = rayAt(px);
    float scene = HasDepth == 1 ? sceneDist(px) : 1.0e9;
    bool solid = scene < 1.0e8;
    float dist = solid ? scene : SKY_DIST;
    vec3 p = d * dist;
    vec3 c = texelFetch(Frame, ivec2(gl_FragCoord.xy), 0).rgb;
    for (int i = 0; i < 4; i++) {
        if (i >= ZoneCount) break;
        vec4 geo = ZoneGeo[i];
        if (solid && ZoneIn[i].w > 0.5) {
            float side = smoothstep(-0.75, 0.75, geo.z - length(p.xz - geo.xy));
            vec3 lm = mix(ZoneOut[i].rgb, ZoneIn[i].rgb, side);
            c = scaleLight(c, clamp(lm / max(CamLight, vec3(1.0e-3)), RelightRange.x, RelightRange.y));
        }
        if (!solid && ZoneOut[i].w > 0.0 && d.y > -0.02) {
            float band = (1.0 - smoothstep(0.03, 0.21, d.y)) * ZoneOut[i].w;
            c = c * (1.0 - band) + BandColour * band;
        }
    }
    vec3 lin = toLin(c);
    vec3 col = vec3(0.0);
    float cover = 0.0;
    for (int i = 0; i < 4; i++) {
        if (i >= ZoneCount) break;
        vec4 geo = ZoneGeo[i];
        vec4 haze = ZoneHaze[i];
        if (haze.x > 0.0) {
            vec2 seg = inside(d, geo, dist);
            if (seg.y > seg.x) {
                float a = 1.0 - exp(-tauExp(d.y, seg.x, seg.y, haze.x, haze.y, geo.w));
                col += ZoneColour[i].rgb * a * (1.0 - cover);
                cover += a * (1.0 - cover);
            }
        }
        if (haze.z > 0.0 && d.y < -1.0e-4) {
            float tIn = (geo.w + haze.w) / d.y;
            float seg = clamp(dist - tIn, 0.0, 3.0);
            float inz = smoothstep(0.0, 1.0, geo.z - length(p.xz - geo.xy)) * (1.0 - smoothstep(10.0, 14.0, dist));
            float a = 1.0 - exp(-haze.z * seg * inz);
            col += DustColour * a * (1.0 - cover);
            cover += a * (1.0 - cover);
        }
    }
    fragColor = vec4(toDisplay(lin * (1.0 - cover) + col), 1.0);
}
