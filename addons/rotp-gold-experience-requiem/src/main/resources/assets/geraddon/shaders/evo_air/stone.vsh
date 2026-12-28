#version 330 core

// Splinters of the ground that come up slowly round their feet, turning, and sink again as it ends. Each is a round lump of
// twenty faces with pieces broken off it; where it lies, how it is broken and how it moves comes from its number alone.

#include "../../evo_real/include/evo_common.glsl"

uniform vec3 Middle;
uniform sampler2D Ground;
uniform vec3 GroundAt;
// ticks since the two left the ground, and how far everything has sunk back, 0 to 1
uniform float Since;
uniform float Sunk;
// how high they float at most, in blocks
uniform float Ceiling;

out vec3 at;
// the place in the stone itself, in blocks, which does not turn with it
out vec3 inStone;
flat out vec2 skin;
flat out float dark;

const float CLEAR = 5.0;
const int BREAKS = 5;
const float T = 1.6180340;
const vec3 CORNERS[12] = vec3[12](vec3(-1, T, 0), vec3(1, T, 0), vec3(-1, -T, 0), vec3(1, -T, 0), vec3(0, -1, T), vec3(0, 1, T),
        vec3(0, -1, -T), vec3(0, 1, -T), vec3(T, 0, -1), vec3(T, 0, 1), vec3(-T, 0, -1), vec3(-T, 0, 1));
// every face wound so that it is seen from outside
const int FACES[60] = int[60](0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
        3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1);

float rnd(float n, float k) {
    return fract(sin(n * 12.9898 + k * 78.233) * 43758.5453);
}

vec3 anyWay(float n, float k) {
    return normalize(vec3(rnd(n, k), rnd(n, k + 1.0), rnd(n, k + 2.0)) - 0.5 + 0.001);
}

mat3 about(vec3 axis, float angle) {
    float c = cos(angle);
    float s = sin(angle);
    vec3 t = axis * (1.0 - c);
    return mat3(t.x * axis.x + c, t.x * axis.y + s * axis.z, t.x * axis.z - s * axis.y,
            t.y * axis.x - s * axis.z, t.y * axis.y + c, t.y * axis.z + s * axis.x,
            t.z * axis.x + s * axis.y, t.z * axis.y - s * axis.x, t.z * axis.z + c);
}

void main() {
    float id = float(gl_InstanceID) + 1.0;
    int corner = FACES[gl_VertexID];
    // a few larger ones, evenly round the two, the rest small
    bool clear = id <= CLEAR;
    float angle = clear ? (id + rnd(id, 1.0) * 0.6) / CLEAR * 6.2831853 : rnd(id, 1.0) * 6.2831853;
    float out_ = clear ? mix(1.05, 1.65, rnd(id, 2.0)) : mix(0.35, 1.55, sqrt(rnd(id, 2.0)));
    vec2 place = Middle.xz + vec2(cos(angle), sin(angle)) * out_;
    float from = texture(Ground, (place - GroundAt.xy) / GroundAt.z).r;
    // small ones leave first and get higher; every one hangs in the end, and sways a little
    float big = clear ? 1.0 : pow(rnd(id, 3.0), 2.5);
    float size = clear ? mix(0.068, 0.090, rnd(id, 3.0)) : mix(0.018, 0.070, big);
    float leaves = rnd(id, 4.0) * 26.0 + big * 10.0;
    float gone = max(Since - leaves, 0.0);
    float top = mix(0.12, 1.0, rnd(id, 5.0)) * mix(Ceiling, Ceiling * 0.45, big);
    float up = top * (1.0 - exp(-gone * gone / (gone + 14.0) * 0.045));
    up = up * (1.0 - Sunk * Sunk) + 0.035 * sin(Tick * 0.06 + id * 1.7) * min(gone * 0.05, 1.0) * (1.0 - Sunk);
    float turn = gone * mix(0.012, 0.045, rnd(id, 6.0)) + rnd(id, 7.0) * 6.28;
    // no two corners are equally far out, and each break leaves a flat face
    vec3 own = normalize(CORNERS[corner]) * mix(0.82, 1.18, rnd(id, 11.0 + float(corner)));
    for (int i = 0; i < BREAKS; i++) {
        vec3 off = anyWay(id, 60.0 + 4.0 * float(i));
        own -= off * max(dot(own, off) - mix(0.38, 0.72, rnd(id, 90.0 + float(i))), 0.0);
    }
    vec3 sides = mix(vec3(0.95, 0.50, 0.80), vec3(1.75, 1.00, 1.35), vec3(rnd(id, 41.0), rnd(id, 42.0), rnd(id, 43.0)));
    float shows = step(0.001, gone) * smoothstep(1.0, 0.8, Sunk);
    inStone = own * sides * size;
    at = vec3(place.x, from + up + size * 0.4, place.y) + about(anyWay(id, 8.0), turn) * inStone * shows;
    skin = vec2(rnd(id, 51.0), rnd(id, 52.0));
    dark = mix(0.84, 1.05, rnd(id, 53.0));
    gl_Position = shows > 0.0 ? ViewProj * vec4(at, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
