#version 330 core

// Fine pale dust that rises past the two from under their feet, slowly, each grain with a life of its own.

#include "../../evo_real/include/evo_common.glsl"

uniform vec3 Feet;
uniform vec3 EyeRight;
uniform vec3 EyeUp;
uniform float Grains;

out vec2 spot;
out vec3 light;
flat out vec3 centre;

const vec3 COLD = vec3(0.78, 0.92, 1.00);
const vec3 WARM = vec3(1.00, 0.84, 0.52);

float rnd(float n, float k) {
    return fract(sin(n * 12.9898 + k * 78.233) * 43758.5453);
}

void main() {
    float id = float(gl_InstanceID) + 0.5;
    float life = mix(55.0, 110.0, rnd(id, 1.0));
    float clock = Tick / life + rnd(id, 2.0);
    float seed = id + floor(clock) * 311.0;
    float age = fract(clock);
    float angle = rnd(seed, 3.0) * 6.2831853 + age * mix(-0.7, 0.7, rnd(seed, 4.0));
    float out_ = mix(0.15, 1.35, sqrt(rnd(seed, 5.0)));
    centre = Feet + vec3(cos(angle) * out_, mix(-0.9, 0.3, rnd(seed, 6.0)) + age * mix(0.7, 2.0, rnd(seed, 7.0)), sin(angle) * out_);
    centre += vec3(sin(Tick * 0.041 + id), 0.0, cos(Tick * 0.047 + id * 2.0)) * 0.05;
    float there = step(rnd(seed, 8.0), Grains) * smoothstep(0.0, 0.2, age) * smoothstep(1.0, 0.6, age);
    light = mix(COLD, WARM, step(0.55, rnd(seed, 9.0))) * there * mix(0.30, 0.95, rnd(seed, 10.0));
    float size = mix(0.0035, 0.009, pow(rnd(seed, 11.0), 2.0));
    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    spot = corner * 1.8;
    vec4 middle = ViewProj * vec4(centre, 1.0);
    // smaller than a pixel it is dimmer instead, or it would blink from one to the next
    float least = 0.9 * middle.w / FrameSize.y;
    light *= min(1.0, size * size / (least * least) * 1.6 + 0.2) * smoothstep(1.0, 2.8, middle.w);
    size = max(size, least);
    gl_Position = there > 0.0 ? ViewProj * vec4(centre + (EyeRight * corner.x + EyeUp * corner.y) * size * 1.8, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
