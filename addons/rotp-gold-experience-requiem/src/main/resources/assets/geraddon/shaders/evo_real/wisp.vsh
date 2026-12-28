#version 330 core

// Thin white smoke that curls up out of the cracks: strips that stand on a place of his skin and turn to the eye.

#include "evo_common.glsl"

const int SOURCES = 5;
const int EACH = 3;

uniform vec4 Source[SOURCES];
uniform vec3 EyeRight;
uniform float Smoke;

out vec2 strip;
out vec3 centre;
flat out float seed;
flat out float cover;
flat out float age;

float rnd(float n, float k) {
    return fract(sin(n * 12.9898 + k * 78.233) * 43758.5453);
}

void main() {
    int source = gl_InstanceID % SOURCES;
    float id = float(gl_InstanceID);
    float life = mix(34.0, 52.0, rnd(id, 1.0));
    float clock = Tick / life + rnd(id, 2.0);
    age = fract(clock);
    seed = id + floor(clock) * 53.0;
    cover = Smoke * Source[source].w * smoothstep(0.0, 0.18, age) * smoothstep(1.0, 0.45, age);
    strip = vec2(float(gl_VertexID & 1) * 2.0 - 1.0, float(gl_VertexID >> 1));
    float high = mix(0.30, 0.62, rnd(seed, 3.0)) * mix(0.45, 1.0, age);
    vec3 at = Source[source].xyz + vec3(rnd(seed, 4.0) - 0.5, 0.0, rnd(seed, 5.0) - 0.5) * 0.10;
    at += vec3(0.0, age * 0.16, 0.0);
    centre = at + vec3(0.0, strip.y * high, 0.0) + EyeRight * strip.x * 0.16;
    gl_Position = cover > 0.0 ? ViewProj * vec4(centre, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
