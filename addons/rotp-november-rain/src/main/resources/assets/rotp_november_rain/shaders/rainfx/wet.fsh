#version 330 core
// The wet look inside the zones: what the rain reaches under each Stand (down to the first surface, in its cell's
// weight, a soft edge at the zone's rim) darkens, saturates and takes a rippled reflection; a translucent surface or the
// hand in front is left alone, except water at a cell's floor, which only ripples.
#include "rain_common.glsl"
#include "rain_field.glsl"
#include "rain_hash.glsl"
#include "wet_look.glsl"
#include "rain_noise.glsl"

const int MAX_ZONES = 8;
const float EDGE = 0.35;

uniform int ZoneCount;
uniform vec4 ZoneA[MAX_ZONES];   // the Stand's feet (camera-relative), body yaw (degrees)
uniform vec4 ZoneB[MAX_ZONES];   // the Stand within its block (x, z), body sink, wetness
uniform vec4 ZoneC[MAX_ZONES];   // ripple rate (intensity), zone size, body size, the field's first cell
uniform int Steps;               // reflection march steps

out vec4 fragColor;

// the surface's normal from the depth copy: on each axis the nearer neighbour, so silhouettes do not smear
vec3 normalAt(vec2 px, vec3 p) {
    vec4 r = surfaceAt(DepthA, px + vec2(1.0, 0.0));
    vec4 l = surfaceAt(DepthA, px - vec2(1.0, 0.0));
    vec4 u = surfaceAt(DepthA, px + vec2(0.0, 1.0));
    vec4 b = surfaceAt(DepthA, px - vec2(0.0, 1.0));
    vec3 dx = r.w > 0.0 && (l.w == 0.0 || length(r.xyz - p) < length(p - l.xyz)) ? r.xyz - p : p - l.xyz;
    vec3 dy = u.w > 0.0 && (b.w == 0.0 || length(u.xyz - p) < length(p - b.xyz)) ? u.xyz - p : p - b.xyz;
    vec3 n = cross(dx, dy);
    if (dot(n, n) < 1.0e-12) return vec3(0.0, 1.0, 0.0);
    n = normalize(n);
    return dot(n, p) > 0.0 ? -n : n;
}

// what the surface reflects: a march through the depth, else the frame's own sky along the ray, else the sky's light
vec3 reflected(vec3 p, vec3 r) {
    float stride = 0.4;
    vec3 q = p + r * 0.05;
    for (int s = 0; s < Steps; s++) {
        q += r * stride;
        stride *= 1.4;
        vec2 spx = projectPx(q);
        if (spx.x < 0.0 || spx.y < 0.0 || spx.x >= FullSize.x || spx.y >= FullSize.y) break;
        float qd = length(q);
        float scene = rayDist(q / qd, occluderRaw(spx));
        if (qd > scene + 0.05) {
            if (qd - scene < stride * 1.5) return toLinear(textureLod(Copy, spx / FullSize, 0.0).rgb);
            break;
        }
    }
    vec2 far = projectPx(p + r * 64.0);
    if (far.x >= 0.0 && far.y >= 0.0 && far.x < FullSize.x && far.y < FullSize.y && rawDepthAt(DepthA, far) >= 1.0) {
        return toLinear(textureLod(Copy, far / FullSize, 0.0).rgb);
    }
    return Ambient * 2.5;
}

void main() {
    vec2 px = gl_FragCoord.xy;
    vec4 sa = surfaceAt(DepthA, px);
    if (sa.w == 0.0) discard;
    vec3 p = sa.xyz;
    vec3 n = normalAt(px, p);
    bool front = false;
    if (HasB != 0) {
        vec4 sb = surfaceAt(DepthB, px);
        if (sb.w > 0.0 && length(sb.xyz) < length(p) - 0.02) {
            front = true;
            p = sb.xyz;
            n = vec3(0.0, 1.0, 0.0);
        }
    }
    vec2 world = NoiseCam.xz + p.xz;
    float wet = 0.0;
    float gloss = 0.0;
    float rate = 0.0;
    for (int k = 0; k < ZoneCount; k++) {
        vec3 rel = p - ZoneA[k].xyz;
        float r = length(rel.xz);
        float radius = RADIUS * ZoneC[k].y;
        if (r > radius) continue;
        vec4 cell = cellAt(k, int(ZoneC[k].w), ZoneB[k].xy, rel.xz);
        if (cell.z <= 0.0) continue;
        float top = min(cell.x, undersideAt(ZoneA[k].w, rel.xz, ZoneB[k].z, ZoneC[k].z));
        if (rel.y < cell.y - 0.05 || rel.y > top) continue;
        float edge = clamp((radius - r) / EDGE, 0.0, 1.0);
        float zoneWet = ZoneB[k].w * cell.z * edge;
        if (front) {
            // a translucent surface in front: only water lying at the cell's floor ripples
            if (int(cell.w + 0.5) != KIND_WATER || abs(rel.y - cell.y) > 0.1) continue;
            gloss = max(gloss, clamp(1.6 * zoneWet - 0.04, 0.0, 1.0));
        } else {
            float w = wetAmount(zoneWet, n.y, patchFactor(patchNoise(world)));
            wet = max(wet, w);
            gloss = max(gloss, w);
        }
        rate = max(rate, ZoneC[k].x);
    }
    if (wet <= 0.001 && gloss <= 0.001) discard;
    vec3 lin = toLinear(texelFetch(Copy, ivec2(px), 0).rgb);
    lin *= darkenFactor(wet);
    float luma = dot(lin, vec3(0.2126, 0.7152, 0.0722));
    lin = max(mix(vec3(luma), lin, 1.0 + SAT_WET * wet), vec3(0.0));
    if (n.y > 0.7) {
        vec2 tilt = ripples(world, Seconds, rate);
        float splash = rate * exp2(-length(p) * 0.05);
        vec3 n2 = normalize(n + vec3(tilt.x, 0.0, tilt.y) * 0.8 * splash);
        vec3 view = normalize(p);
        float amount = clamp(fresnel(0.02, dot(n2, -view)) * gloss * GLOSS, 0.0, 1.0);
        lin = mix(lin, reflected(p, reflect(view, n2)), amount);
    }
    fragColor = vec4(toDisplay(lin), 1.0);
}
