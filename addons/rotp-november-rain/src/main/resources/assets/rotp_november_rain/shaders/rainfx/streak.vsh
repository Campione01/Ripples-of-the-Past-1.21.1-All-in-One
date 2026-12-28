#version 330 core
// One drop per instance: a thin quad along its fall over one exposure, turned about the vertical toward the camera.
#include "rain_common.glsl"
#include "rain_field.glsl"
#include "rain_hash.glsl"
#include "rain_zone.glsl"

// at least a pixel and a quarter wide (scaled with the frame past 1080 lines), never thinner than a heavy drop's blur
const float MIN_WIDTH = 0.008;
const float PIXELS_WIDE = 1.25;

out vec2 vLocal;
out vec3 vPos;
out vec3 vSide;
flat out vec2 vSideScreen;
flat out float vAlpha;

void main() {
    uint i = uint(gl_InstanceID);
    uint seed = uint(Seed);
    int cycle;
    float f;
    float period;
    dropClock(seed, i, Seconds, Fall, Speed, cycle, f, period);
    vec2 d;
    float top;
    float floorY;
    int kind;
    bool placed = placeDrop(Shape, seed, i, uint(cycle), Yaw, ZoneSize, d);
    if (!placed || !groundAt(d, top, floorY, kind)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vAlpha = 0.0;
        return;
    }
    float y = top - f * (top - floorY);
    float y1 = min(y + SPEED * Speed * EXPOSURE, top);
    // a slanted column (the rain thread) runs sideways as it rises; every other zone has Slant 0
    vec3 axis = vec3(Slant.x, 1.0, Slant.y);
    vec3 base = StandRel + vec3(d.x, 0.0, d.y) + axis * y;
    vec3 side = sideAxis(base);
    float dist = length(base);
    float pixel = dist * PixelAngle * max(1.0, FullSize.y / 1080.0);
    float width = max(MIN_WIDTH, pixel * PIXELS_WIDE);
    vec2 q = vec2((gl_VertexID & 1) == 0 ? -1.0 : 1.0, float(gl_VertexID >> 1));
    vec3 p = base + axis * ((y1 - y) * q.y) + side * (q.x * width * 0.5);
    vec2 a = projectPx(base);
    vec2 b = projectPx(base + side * 0.1);
    vec2 s = b - a;
    vSideScreen = length(s) > 1.0e-4 ? normalize(s) : vec2(1.0, 0.0);
    vLocal = q;
    vPos = p;
    vSide = side;
    vAlpha = 0.6 * Intensity * farFade(dist);
    gl_Position = ViewProj * vec4(p, 1.0);
}
