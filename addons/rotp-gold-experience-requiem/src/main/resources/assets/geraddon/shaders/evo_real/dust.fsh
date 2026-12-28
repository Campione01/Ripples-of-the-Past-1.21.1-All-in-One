#version 330 core

#include "evo_common.glsl"

uniform float Strength;

in vec2 spot;
in vec3 light;
in vec3 centre;
out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy / FrameSize;
    vec4 f = figurePoint(uv);
    vec4 s = scenePoint(uv);
    float z = min(f.w == 0.0 ? FAR : length(f.xyz), s.w == 0.0 ? FAR : length(s.xyz));
    float soft = smoothstep(-0.01, 0.05, z - length(centre)) * through(pane(uv), length(centre));
    vec3 shown = tone(light * exp(-dot(spot, spot) * 1.6) * soft * Strength);
    fragColor = vec4(pow(shown, vec3(1.0 / 2.2)), 1.0);
}
