#version 330 core

// What glows and is seen, at a quarter of the frame's size: the cracks, the gaps, what has just been laid bare, and the
// wound itself as far as neither fist nor arm nor anything else stands before it.

#include "evo_common.glsl"

uniform sampler2D Facing;
uniform float Core;
uniform float BlockHigh;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec2 step_ = 1.0 / FrameSize;
    vec3 sum = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        vec2 q = uv + (vec2(k & 1, k >> 1) * 2.0 - 1.0) * step_;
        float raw = texture(FigureDepth, q).r;
        if (raw < 1.0) {
            vec4 s = scenePoint(q);
            if (s.w == 0.0 || length(figurePoint(q).xyz) < length(s.xyz) + 0.02) {
                float heat = texture(Facing, q).a;
                sum += glow(heat >= OWN_LIGHT ? 0.0 : heat) * 0.25;
            }
        }
    }
    vec3 w = seenAt(Wound.xyz);
    if (w.z > 0.1 && Core > 0.0) {
        float open = 0.0;
        for (int k = 0; k < 9; k++) {
            vec2 q = w.xy + (vec2(k % 3, k / 3) - 1.0) * vec2(FrameSize.y / FrameSize.x, 1.0) * BlockHigh * 0.05;
            vec4 f = figurePoint(q);
            vec4 s = scenePoint(q);
            float before = min(f.w == 0.0 ? FAR : length(f.xyz), s.w == 0.0 ? FAR : length(s.xyz));
            float cover = length(Wound.xyz) - before;
            // some of it gets through a hand laid over it
            open += (cover < 0.07 ? 1.0 : cover < 0.45 ? 0.3 : 0.0) / 9.0;
        }
        float away = length((uv - w.xy) * vec2(FrameSize.x / FrameSize.y, 1.0)) / BlockHigh;
        open *= through(pane(w.xy), length(Wound.xyz));
        sum += IVORY * Core * open * (exp(-away * away * 420.0) * 3.0 + exp(-away * 16.0) * 0.35);
    }
    fragColor = vec4(sum, 1.0);
}
