#version 330 core
// Five droplets per drop (instance = drop x 5 + droplet): a crown thrown up where the drop's last fall landed, for
// 0.12 s, on solid ground or water only.
#include "rain_common.glsl"
#include "rain_field.glsl"
#include "rain_hash.glsl"
#include "rain_zone.glsl"

const float LIFE = 0.12;
const float OUT_SPEED = 0.6;
const float UP_SPEED = 1.2;
const float GRAVITY = 9.8;
const float SIZE = 0.006;

out vec2 vLocal;
out vec3 vPos;
flat out float vAlpha;

void main() {
    uint i = uint(gl_InstanceID / 5);
    int j = gl_InstanceID % 5;
    uint seed = uint(Seed);
    int cycle;
    float f;
    float period;
    dropClock(seed, i, Seconds, Fall, Speed, cycle, f, period);
    float age = f * period;
    vec2 d;
    float top;
    float floorY;
    int kind;
    bool placed = placeDrop(Shape, seed, i, uint(cycle - 1), Yaw, ZoneSize, d);
    if (age >= LIFE || !placed || !groundAt(d, top, floorY, kind) || (kind != KIND_SOLID && kind != KIND_WATER)) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vAlpha = 0.0;
        return;
    }
    float angle = 6.283185307 * (float(j) + unit(rmix(rhash(seed, i, uint(cycle - 1)), 3u))) / 5.0;
    vec3 centre = StandRel + vec3(d.x + cos(angle) * OUT_SPEED * age, floorY + UP_SPEED * age - 0.5 * GRAVITY * age * age,
            d.y + sin(angle) * OUT_SPEED * age);
    float dist = length(centre);
    float size = max(SIZE, dist * PixelAngle);
    vec2 q = vec2((gl_VertexID & 1) == 0 ? -1.0 : 1.0, (gl_VertexID >> 1) == 0 ? -1.0 : 1.0);
    vec3 p = centre + (CamRight * q.x + CamUp * q.y) * size;
    vLocal = q;
    vPos = p;
    vAlpha = Intensity * (1.0 - age / LIFE) * (SIZE / size) * farFade(dist);
    gl_Position = ViewProj * vec4(p, 1.0);
}
