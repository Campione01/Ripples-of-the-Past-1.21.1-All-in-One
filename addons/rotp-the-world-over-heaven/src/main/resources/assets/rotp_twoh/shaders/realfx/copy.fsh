#version 330 core
// Copies (CANON-FX.md 12.3). Mode 0: the frame's colour, texel for texel (the composite reads this copy and writes the
// frame). Mode 1: the shader pack's focus for its depth of field, the distance at the centre of the view in depth copy B,
// eased toward with the pack's half-life (Blend) from the value before (Src), or the pack's fixed focus.
#include "realfx_common.glsl"

uniform int Mode;
uniform sampler2D Src;
uniform sampler2D DepthB;
uniform float Blend;
uniform float FixedFocus;

out vec4 fragColor;

void main() {
    if (Mode == 0) {
        fragColor = vec4(texelFetch(Src, ivec2(gl_FragCoord.xy), 0).rgb, 1.0);
        return;
    }
    vec4 s = surfaceAt(DepthB, FullSize * 0.5);
    float d = s.w > 0.0 ? length(s.xyz) : 1.0e4;
    float target = FixedFocus > 0.0 ? FixedFocus : d;
    float before = texelFetch(Src, ivec2(0), 0).r;
    fragColor = vec4(before <= 0.0 ? target : mix(before, target, Blend), 0.0, 0.0, 1.0);
}
