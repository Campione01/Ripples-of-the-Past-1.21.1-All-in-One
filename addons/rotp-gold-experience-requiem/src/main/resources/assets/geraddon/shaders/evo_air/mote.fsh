#version 330 core

#include "../../evo_real/include/evo_common.glsl"

uniform float Strength;

in vec2 spot;
in vec3 light;
flat in vec3 centre;
out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy / FrameSize;
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float z = min(figure.w == 0.0 ? FAR : length(figure.xyz), scene.w == 0.0 ? FAR : length(scene.xyz));
    vec3 shown = light * exp(-dot(spot, spot) * 1.6) * smoothstep(-0.01, 0.06, z - length(centre)) * through(pane(uv), length(centre)) * Strength;
    fragColor = vec4(shown, 1.0);
}
