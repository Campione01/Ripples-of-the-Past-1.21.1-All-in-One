#version 330 core
// Distortion (CANON-FX.md 12.3), one instance each, drawn at the volume target's size. Kind 0, the ring (the smoke
// lane's realfx_ring, adopted): a lens in a plane at the front of a segment, with a faint vapour ring and the turbulent
// air of a cone along the segment behind it; each part off when its strength is 0 (a plain lens: no cone; shimmer along
// a segment: no lens, no vapour). Kind 1: heat shimmer over the screen rectangle of a box. The quad covers the bounding
// sphere of the segment and the ring, or the box's rectangle.
#include "realfx_common.glsl"

in vec4 aCentre;     // kind 0: the segment's start (the fist), relative; kind 1: the box's low corner; w: kind
in vec4 aAxis;       // kind 0: unit direction (the ring's normal), the segment's length (the ring is at its end);
                     // kind 1: the box's high corner, 0
in vec4 aShape;      // kind 0: the ring's radius, its width, the lens's strength, the vapour's opacity
                     // kind 1: strength (pixels at 800 high), 0, 0, 0
in vec4 aWindow;     // kind 0: the cone's window along the segment (rises from x to y, falls by w from z to its end)
in vec4 aDrift;      // kind 0: the cone noise's offset and scale (noise at world x scale + offset); kind 1: the offset
in vec4 aExtra;      // kind 0: the cone's spread at its start, spread added per block, its strength (pixels at 800
                     // high), the vapour noise's offset

flat out vec4 vCentre;
flat out vec4 vAxis;
flat out vec4 vShape;
flat out vec4 vWindow;
flat out vec4 vDrift;
flat out vec4 vExtra;
flat out vec4 vRect;     // kind 1: the rectangle in frame pixels

vec4 sphereQuad(vec3 c, float r, vec2 corner) {
    float d = length(c);
    if (d <= r * 1.02) return vec4(corner, 0.0, 1.0);
    float rr = r * d / sqrt(d * d - r * r);
    vec3 right = normalize(cross(c, vec3(0.0, 1.0, 0.0) + vec3(1.0e-4, 0.0, 0.0)));
    vec3 up = normalize(cross(right, c));
    return ViewProj * vec4(c + (right * corner.x + up * corner.y) * rr, 1.0);
}

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vCentre = aCentre;
    vAxis = aAxis;
    vShape = aShape;
    vWindow = aWindow;
    vDrift = aDrift;
    vExtra = aExtra;
    vRect = vec4(0.0);
    int kind = int(aCentre.w + 0.5);
    if (kind == 0) {
        float len = aAxis.w;
        float ring = aShape.z > 0.0 || aShape.w > 0.0 ? aShape.x + 3.0 * aShape.y : 0.0;
        float cone = aExtra.z > 0.0 ? 2.0 * (aExtra.x + aExtra.y * len) : 0.0;
        gl_Position = sphereQuad(aCentre.xyz + aAxis.xyz * len * 0.5, len * 0.5 + max(ring, cone), corner);
    } else {
        vec2 lo = vec2(1.0e9);
        vec2 hi = vec2(-1.0e9);
        for (int i = 0; i < 8; i++) {
            vec3 p = vec3((i & 1) == 0 ? aCentre.x : aAxis.x, (i & 2) == 0 ? aCentre.y : aAxis.y,
                    (i & 4) == 0 ? aCentre.z : aAxis.z);
            vec2 q = projectPx(p);
            if (q.x < -0.5) {
                lo = vec2(0.0);
                hi = FullSize;
                break;
            }
            lo = min(lo, q);
            hi = max(hi, q);
        }
        lo = floor(lo) - 2.0;
        hi = ceil(hi) + 2.0;
        vRect = vec4(lo, hi);
        vec2 p = mix(lo, hi, corner * 0.5 + 0.5);
        gl_Position = vec4(p / FullSize * 2.0 - 1.0, 0.0, 1.0);
    }
}
