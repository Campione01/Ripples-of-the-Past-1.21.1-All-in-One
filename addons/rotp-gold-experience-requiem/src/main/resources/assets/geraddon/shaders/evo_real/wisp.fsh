#version 330 core

#include "evo_common.glsl"

uniform float Strength;
uniform sampler2D Lightmap;
uniform vec2 LightAt;

in vec2 strip;
in vec3 centre;
flat in float seed;
flat in float cover;
flat in float age;
out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy / FrameSize;
    vec4 f = figurePoint(uv);
    vec4 s = scenePoint(uv);
    float z = min(f.w == 0.0 ? FAR : length(f.xyz), s.w == 0.0 ? FAR : length(s.xyz));
    float v = strip.y;
    // it leaves the skin straight and thin, and curls and spreads as it climbs
    float way = (noise(vec3(v * 3.2 - Tick * 0.05, seed, 1.0)) - 0.5) * 1.5 * v + sin(v * 6.0 + seed) * 0.16 * v;
    float wide = mix(0.07, 0.30, v);
    float x = (strip.x - way) / wide;
    float curl = noise(vec3(strip.x * 5.0, v * 7.0 - Tick * 0.09, seed * 1.7));
    float body = exp(-x * x) * smoothstep(0.0, 0.08, v) * smoothstep(1.0, 0.35, v) * smoothstep(0.18, 0.62, curl + 0.25 * (1.0 - v));
    float a = body * cover * 0.85 * smoothstep(-0.22, -0.10, z - length(centre)) * through(pane(uv), length(centre)) * Strength;
    vec3 to = Wound.xyz - centre;
    vec3 colour = vec3(0.93, 0.96, 1.0) * (pow(texture(Lightmap, LightAt).rgb, vec3(2.2)) * 0.9 + 0.08) + IVORY * Wound.w * 0.12 / (dot(to, to) + 0.3);
    fragColor = vec4(pow(min(colour, 1.0), vec3(1.0 / 2.2)) * a, a);
}
