#version 330 core

// A splinter of stone with a breath of the ground it came from: its faces that look at the flame are pale and a little cold,
// the others lie in their own shadow.

#include "../../evo_real/include/evo_common.glsl"

uniform sampler2D Lightmap;
uniform vec2 LightAt;
uniform vec3 Sky0;
uniform vec3 Sky1;
// the ground's texture: the part of it that is the block's own, and its tint
uniform sampler2D Skin;
uniform vec4 SkinAt;
uniform vec3 Tint;
uniform vec3 Flame;
uniform float Light;
// 0 while the flame is golden still, 1 when it is white and blue
uniform float Cold;
uniform float Strength;

in vec3 at;
in vec3 inStone;
flat in vec2 skin;
flat in float dark;
out vec4 fragColor;

const vec3 STONE = vec3(0.84, 0.84, 0.84);

void main() {
    vec2 uv = gl_FragCoord.xy / FrameSize;
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float z = min(figure.w == 0.0 ? FAR : length(figure.xyz), scene.w == 0.0 ? FAR : length(scene.xyz));
    vec3 n = normalize(cross(dFdx(at), dFdy(at)));
    // what looks away is the far side of the same splinter
    if (z < length(at) || !gl_FrontFacing) {
        discard;
    }
    n = dot(n, at) > 0.0 ? -n : n;
    float sky = min(1.0, (max(dot(Sky0, n), 0.0) + max(dot(Sky1, n), 0.0)) * 0.6 + 0.4);
    // the ground below throws some of the day back up at them
    sky = mix(sky, 1.0, 0.25);
    // the finest level by itself: the jump of fract would pick a coarse one, with the neighbours on the atlas in it
    vec2 grain = skin + (inStone.xz + inStone.y * vec2(0.7, 0.4)) * 2.0;
    vec3 paint = textureLod(Skin, mix(SkinAt.xy, SkinAt.zw, fract(grain)), 0.0).rgb * Tint;
    // a breath of the ground's colour, but broken stone, pale and grey
    paint = mix(vec3(dot(paint, REC709)), paint, 0.28);
    paint = mix(paint, STONE, 0.70) * dark;
    // its own grain: rough, with small dark pits
    float rough = noise(inStone * 62.0 + skin.x * 40.0) * 0.6 + noise(inStone * 150.0 + skin.y * 40.0) * 0.4;
    paint *= 0.74 + 0.52 * rough - 0.20 * (1.0 - smoothstep(0.24, 0.40, rough));
    vec3 to = Flame - at;
    float turned = smoothstep(-0.10, 0.95, dot(n, normalize(to))) * Light;
    float lit = turned * 1.15 / (dot(to, to) * 0.35 + 0.9);
    vec3 shown = paint * (texture(Lightmap, LightAt).rgb * sky * mix(1.0 - 0.28 * Light, 1.0, turned)
            + mix(vec3(1.0, 0.80, 0.50), vec3(0.72, 0.88, 1.0), Cold) * lit);
    fragColor = vec4(min(shown, 1.0), 1.0) * through(pane(uv), length(at)) * Strength;
}
