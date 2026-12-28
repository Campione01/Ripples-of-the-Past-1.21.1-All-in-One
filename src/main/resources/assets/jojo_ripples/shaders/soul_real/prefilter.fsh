#version 330 core

// The bloom's source at a quarter of the frame's size: what passes the threshold of the clouds' light, the air's and
// the filaments', taken at the middle of each 2x2 of the texel's 4x4 pixels and averaged.

#include "soul_common.glsl"
#include "soul_cloud.glsl"
#include "soul_lines.glsl"
#include "soul_tone.glsl"

uniform sampler2D VolLight;
uniform sampler2D VolAir;
// the frame pixels the volume layer covers: its size times its scale
uniform vec2 VolSpan;

out vec4 fragColor;

void main() {
    vec2 base = floor(gl_FragCoord.xy) * 4.0;
    vec3 sum = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        vec2 pixel = base + vec2((k & 1) != 0 ? 3.0 : 1.0, (k & 2) != 0 ? 3.0 : 1.0);
        if (pixel.x >= FrameSize.x || pixel.y >= FrameSize.y) {
            continue;
        }
        vec4 l = texture(VolLight, pixel / VolSpan);
        vec4 e = texture(VolAir, pixel / VolSpan);
        Ray ray = rayAt(pixel);
        float stop = distanceTo(surfacePoint(DepthA, pixel), ray);
        vec3 lines = vec3(0.0);
        for (int i = 0; i < Souls; i++) {
            Shot s = shotOf(i);
            lines += filaments(s, turned(s, ray.o - s.axis), turned(s, ray.d), e.a, clamp(l.a, 0.0, 1.0), stop,
                    PixelAngle * 2.0);
        }
        sum += prefilter(l.rgb + e.rgb + lines);
    }
    fragColor = vec4(sum * 0.25, 1.0);
}
