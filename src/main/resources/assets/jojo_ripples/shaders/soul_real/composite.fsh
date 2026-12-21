#version 330 core

// The realistic soul clouds over the frame: the volume layer brought up to the frame's size by depth (each low texel
// trusted as far as its surface matches the pixel's; Kopf et al., SIGGRAPH 2007), the filaments, the bloom, the souls'
// light on the ground near their axis; the light toned, the frame behind it hidden by the clouds' coverage and a little
// by the light, the two screened together in linear light. The frame's alpha is left as it was; pixels with nothing are
// left alone.

#include "soul_common.glsl"
#include "soul_cloud.glsl"
#include "soul_lines.glsl"
#include "soul_tone.glsl"

uniform sampler2D Scene;
uniform sampler2D VolLight;
uniform sampler2D VolAir;
uniform sampler2D VolStop;
uniform vec2 VolSize;
uniform float VolScale;
uniform sampler2D Bloom0;
uniform sampler2D Bloom1;
uniform sampler2D Bloom2;
uniform vec2 BloomSpan0;
uniform vec2 BloomSpan1;
uniform vec2 BloomSpan2;
// the frame's corner in the framebuffer it is drawn into
uniform vec2 Origin;

out vec4 fragColor;

const float VEIL = 0.35;
const vec3 BLOOM_WEIGHTS = vec3(0.30, 0.18, 0.08);
const vec3 GROUND_COLOUR = vec3(1.0, 0.76, 0.24);
const float GROUND_RADIUS = 6.5;
const float GROUND_R0 = 2.2;

void main() {
    vec2 pixel = gl_FragCoord.xy - Origin;
    Ray ray = rayAt(pixel);
    vec4 surface = surfacePoint(DepthA, pixel);
    float stop = stopAt(pixel, ray, surface);
    if (stop <= 0.0) {
        // the hand, under a shader pack
        discard;
    }
    vec2 lp = pixel / VolScale - 0.5;
    ivec2 l0 = ivec2(floor(lp));
    vec2 f = lp - vec2(l0);
    ivec2 last = ivec2(VolSize) - 1;
    float zf = min(stop, NO_SURFACE);
    vec4 light = vec4(0.0);
    vec4 air = vec4(0.0);
    float weights = 0.0;
    for (int k = 0; k < 4; k++) {
        ivec2 o = ivec2(k & 1, k >> 1);
        ivec2 q = clamp(l0 + o, ivec2(0), last);
        float zl = min(texelFetch(VolStop, q, 0).r, NO_SURFACE);
        float w = (o.x == 1 ? f.x : 1.0 - f.x) * (o.y == 1 ? f.y : 1.0 - f.y)
                * exp(-abs(zf - zl) / (0.05 * zf + 0.1)) + 1.0e-6;
        light += w * texelFetch(VolLight, q, 0);
        air += w * texelFetch(VolAir, q, 0);
        weights += w;
    }
    light /= weights;
    air /= weights;
    float cover = clamp(light.a, 0.0, 1.0);
    vec3 lines = vec3(0.0);
    vec3 ground = vec3(0.0);
    for (int i = 0; i < Souls; i++) {
        Shot s = shotOf(i);
        lines += filaments(s, turned(s, ray.o - s.axis), turned(s, ray.d), air.a, cover, stop, PixelAngle);
        if (s.ground > 0.0 && surface.w > 0.0) {
            vec3 lv = s.groundAt - surface.xyz;
            float dl = length(lv);
            float facing = clamp((lv.y / max(dl, 1.0e-6) + 0.25) / 1.25, 0.0, 1.0);
            ground += GROUND_COLOUR * (s.ground / (1.0 + (dl / GROUND_R0) * (dl / GROUND_R0))
                    * (1.0 - smoothstep(GROUND_RADIUS * 0.6, GROUND_RADIUS, dl)) * facing);
        }
    }
    vec3 bloom = BLOOM_WEIGHTS.x * texture(Bloom0, pixel / BloomSpan0).rgb
            + BLOOM_WEIGHTS.y * texture(Bloom1, pixel / BloomSpan1).rgb
            + BLOOM_WEIGHTS.z * texture(Bloom2, pixel / BloomSpan2).rgb;
    vec3 shown = tone(light.rgb + air.rgb + lines + bloom);
    if (cover < 1.0 / 1024.0 && maxOf(shown) < 1.0 / 2048.0 && maxOf(ground) < 1.0e-4) {
        discard;
    }
    vec3 scene = pow(texelFetch(Scene, ivec2(pixel), 0).rgb, vec3(2.2));
    scene += clamp(scene / (dot(scene, REC709) + 0.08) * 0.42, 0.0, 1.0) * ground;
    float shine = clamp(dot(air.rgb + lines + bloom, REC709), 0.0, 1.0);
    vec3 back = scene * (1.0 - cover) * (1.0 - VEIL * shine);
    vec3 result = pow(clamp(screen(back, shown), 0.0, 1.0), vec3(1.0 / 2.2));
    if (any(isnan(result)) || any(isinf(result))) {
        discard;
    }
    fragColor = vec4(result, 1.0);
}
