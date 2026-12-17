#version 330 core

// The time blend of the volume layer: this frame's march mixed with the last result where the same point of the cloud
// (or of what lies behind it) was on screen, the last result first held inside this frame's neighbourhood so that
// nothing that has moved away trails behind (Karis, SIGGRAPH 2014). The cloud's front is this frame's.

#include "soul_common.glsl"

uniform sampler2D CurLight;
uniform sampler2D CurAir;
uniform sampler2D CurStop;
uniform sampler2D HistLight;
uniform sampler2D HistAir;
uniform mat4 PrevViewProj;
uniform vec3 CamDelta;
uniform float HistoryWeight;
uniform float VolScale;
uniform vec2 VolSize;

layout(location = 0) out vec4 outLight;
layout(location = 1) out vec4 outAir;

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    vec4 l = texelFetch(CurLight, c, 0);
    vec4 e = texelFetch(CurAir, c, 0);
    outLight = l;
    outAir = e;
    if (HistoryWeight <= 0.0) {
        return;
    }
    vec4 lo = l;
    vec4 hi = l;
    vec3 airLo = e.rgb;
    vec3 airHi = e.rgb;
    ivec2 last = ivec2(VolSize) - 1;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 q = clamp(c + ivec2(x, y), ivec2(0), last);
            vec4 nl = texelFetch(CurLight, q, 0);
            vec3 na = texelFetch(CurAir, q, 0).rgb;
            lo = min(lo, nl);
            hi = max(hi, nl);
            airLo = min(airLo, na);
            airHi = max(airHi, na);
        }
    }
    Ray ray = rayAt((vec2(c) + 0.5) * VolScale);
    float z = l.a > 0.02 && e.a < NO_SURFACE ? e.a : texelFetch(CurStop, c, 0).r;
    vec4 clip = PrevViewProj * vec4(ray.o + ray.d * min(z, NO_SURFACE) + CamDelta, 1.0);
    if (clip.w <= 1.0e-4) {
        return;
    }
    vec2 uv = (clip.xy / clip.w * 0.5 + 0.5) * FrameSize / (VolSize * VolScale);
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
        return;
    }
    vec4 hl = clamp(texture(HistLight, uv), lo, hi);
    vec3 ha = clamp(texture(HistAir, uv).rgb, airLo, airHi);
    outLight = mix(l, hl, HistoryWeight);
    outAir = vec4(mix(e.rgb, ha, HistoryWeight), e.a);
}
