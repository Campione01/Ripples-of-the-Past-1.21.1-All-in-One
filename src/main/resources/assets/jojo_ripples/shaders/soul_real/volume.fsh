#version 330 core

// The realistic soul clouds' volume layer, a fraction of the frame's size: each texel marches the drawn souls' clouds
// along the ray through the middle of its block of pixels and lays them over each other nearest first on that ray,
// stopped at the nearest of their surfaces, with the march's start and the light samples jittered by blue noise that
// moves on each frame.

#include "soul_common.glsl"
#include "soul_cloud.glsl"

uniform float VolScale;
uniform sampler2D Blue;
uniform vec2 Jitter;

layout(location = 0) out vec4 outLight;
layout(location = 1) out vec4 outAir;
layout(location = 2) out vec4 outStop;

void main() {
    vec2 texel = floor(gl_FragCoord.xy);
    Ray ray = rayAt((texel + 0.5) * VolScale);
    float stop = NO_SURFACE;
    vec2 first = floor(texel * VolScale);
    vec2 last = min(ceil((texel + 1.0) * VolScale), FrameSize) - 1.0;
    int n = int(ceil(VolScale)) + 1;
    for (int y = 0; y < n; y++) {
        for (int x = 0; x < n; x++) {
            vec2 pixel = first + vec2(float(x), float(y));
            if (pixel.x <= last.x && pixel.y <= last.y) {
                stop = min(stop, stopAt(pixel + 0.5, ray, surfacePoint(DepthA, pixel + 0.5)));
            }
        }
    }
    float blue = texelFetch(Blue, ivec2(texel) & 63, 0).r;
    float jitter = fract(blue + Jitter.x);
    float jitter2 = fract(blue + Jitter.y);
    Marched m[2];
    for (int i = 0; i < Souls; i++) {
        Shot s = shotOf(i);
        m[i] = march(s, turned(s, ray.o - s.axis), turned(s, ray.d), stop, jitter, jitter2);
    }
    // front to back along this ray: the slots go by the souls' distance, which two clouds on one ray need not keep
    if (Souls == 2 && m[1].at < m[0].at) {
        Marched nearer = m[1];
        m[1] = m[0];
        m[0] = nearer;
    }
    vec3 light = vec3(0.0);
    vec3 air = vec3(0.0);
    float alpha = 0.0;
    float front = NO_SURFACE;
    for (int i = 0; i < Souls; i++) {
        float keep = 1.0 - alpha;
        light += keep * m[i].light;
        air += keep * m[i].air;
        alpha = 1.0 - keep * (1.0 - m[i].alpha);
        front = min(front, m[i].front);
    }
    outLight = vec4(light, alpha);
    outAir = vec4(air, front);
    outStop = vec4(stop, 0.0, 0.0, 1.0);
}
