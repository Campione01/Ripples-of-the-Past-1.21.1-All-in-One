#version 330 core

// Fine gold dust that rises in the light: every grain has a life of its own from its number alone, comes off his body or
// the ground beside him, drifts up in slow turns and is gone.

#include "evo_common.glsl"

uniform vec3 Heart;
uniform vec3 EyeRight;
uniform vec3 EyeUp;
uniform float Grains;

out vec2 spot;
out vec3 light;
out vec3 centre;

float rnd(float n, float k) {
    return fract(sin(n * 12.9898 + k * 78.233) * 43758.5453);
}

void main() {
    float id = float(gl_InstanceID);
    float life = mix(70.0, 130.0, rnd(id, 1.0));
    float clock = Tick / life + rnd(id, 2.0);
    float turnNo = floor(clock);
    float age = fract(clock);
    float seed = id + turnNo * 391.0;
    float angle = rnd(seed, 3.0) * 6.2831853;
    float out_ = mix(0.18, 0.95, pow(rnd(seed, 4.0), 1.6));
    float y = mix(-1.25, 0.75, rnd(seed, 5.0)) + age * mix(0.5, 1.5, rnd(seed, 6.0));
    angle += age * mix(-1.4, 1.4, rnd(seed, 7.0));
    out_ += age * mix(0.0, 0.35, rnd(seed, 8.0));
    vec3 sway = vec3(sin(Tick * 0.05 + id), 0.6 * sin(Tick * 0.037 + id * 2.0), cos(Tick * 0.043 + id * 3.0)) * 0.05;
    centre = Heart + vec3(cos(angle) * out_, y, sin(angle) * out_) + sway;
    vec3 to = Wound.xyz - centre;
    float r2 = dot(to, to);
    float there = step(rnd(seed, 9.0), Grains) * smoothstep(0.0, 0.15, age) * smoothstep(1.0, 0.7, age);
    light = mix(DEEP, GOLD, 0.35 + rnd(seed, 10.0) * 0.65) * there * (0.10 + 0.55 * Wound.w / (r2 + 0.4)) * mix(0.35, 1.0, rnd(seed, 11.0));
    float size = mix(0.0025, 0.006, pow(rnd(seed, 12.0), 2.0));
    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0 - 1.0;
    spot = corner * 1.8;
    vec4 middle = ViewProj * vec4(centre, 1.0);
    // never much under a pixel, or it would blink from one to the next: smaller ones are dimmer instead
    float least = 0.75 * middle.w / FrameSize.y * 1.2;
    light *= min(1.0, (size * size) / (least * least) * 1.6 + 0.2);
    size = max(size, least);
    gl_Position = there > 0.0 ? ViewProj * vec4(centre + (EyeRight * corner.x + EyeUp * corner.y) * size * 1.8, 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
