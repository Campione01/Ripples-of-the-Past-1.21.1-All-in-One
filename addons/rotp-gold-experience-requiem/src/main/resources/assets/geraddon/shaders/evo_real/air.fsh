#version 330 core

// At half the frame's size: the haze about him, thin and folded, lit from the wound; and in alpha how much of the wound's
// light reaches the surface seen there past his own body.

#include "evo_common.glsl"

uniform float Haze;
uniform vec3 Heart;
// the middle of the face, and how far everything keeps away from it
uniform vec4 Face;

in vec2 uv;
out vec4 fragColor;

const float REACH = 2.3;
const int STEPS = 12;
const int SHADOW_STEPS = 14;

float haze(vec3 p) {
    vec3 q = p - Heart;
    // a column that stands on the ground under him and opens upward
    float across = length(q.xz) / mix(0.75, 1.35, smoothstep(-1.2, 1.6, q.y));
    float body = exp(-across * across * 1.8) * smoothstep(-1.7, -0.9, q.y) * smoothstep(1.0, 0.35, length(q) / REACH);
    if (body < 0.01) {
        return 0.0;
    }
    vec3 drift = vec3(0.0, -Tick * 0.017, 0.0);
    float turn = q.y * 0.9 + Tick * 0.006;
    q.xz = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * q.xz;
    float big = noise(q * 1.9 + drift);
    float small = noise(q * 4.6 + drift * 2.1 + 9.0);
    vec3 off = p - Face.xyz;
    return body * smoothstep(0.42, 0.95, big * 0.72 + small * 0.38) * (1.0 - Face.w * exp(-dot(off, off) * 7.0));
}

float shadow(vec3 p, vec3 n, float jitter) {
    vec3 from = p + n * 0.05;
    vec3 way = Wound.xyz - from;
    float len = length(way);
    float shade = 0.0;
    for (int i = 0; i < SHADOW_STEPS; i++) {
        float s = (float(i) + jitter) / float(SHADOW_STEPS);
        vec3 q = from + way * s;
        // the fist about the light itself is not what throws the shadow
        if (len * (1.0 - s) < 0.2) {
            break;
        }
        vec3 seen = seenAt(q);
        vec4 f = figurePoint(seen.xy);
        if (f.w > 0.0) {
            float behind = length(q) - length(f.xyz);
            shade += smoothstep(0.02, 0.06, behind) * smoothstep(0.5, 0.35, behind);
        }
    }
    return exp(-shade * 0.75);
}

void main() {
    Ray ray = rayAt(uv);
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float zf = figure.w == 0.0 ? FAR : length(figure.xyz);
    float zs = scene.w == 0.0 ? FAR : length(scene.xyz);
    float stop = min(zf, zs);
    float jitter = dither(gl_FragCoord.xy);
    vec3 light = vec3(0.0);
    float b = dot(Heart, ray.d);
    float c = dot(Heart, Heart) - REACH * REACH;
    float h = b * b - c;
    if (Haze > 0.0 && h > 0.0) {
        h = sqrt(h);
        float near = max(b - h, 0.0);
        float far = min(b + h, stop);
        float each = (far - near) / float(STEPS);
        for (int i = 0; i < STEPS && each > 0.0; i++) {
            vec3 p = ray.d * (near + each * (float(i) + jitter));
            float d = haze(p);
            if (d > 0.0) {
                vec3 to = Wound.xyz - p;
                float r2 = dot(to, to);
                light += d * each * (mix(GOLD, IVORY, exp(-r2 * 2.0)) * Wound.w * 0.34 / (r2 + 0.16) + GOLD * 0.03);
            }
        }
        light *= Haze;
    }
    float lit = 1.0;
    if (stop < FAR && Wound.w > 0.0) {
        vec3 p = zf < zs ? figure.xyz : scene.xyz;
        lit = length(Wound.xyz - p) < 9.0 ? shadow(p, -ray.d, jitter) : 1.0;
    }
    fragColor = vec4(light, lit);
}
