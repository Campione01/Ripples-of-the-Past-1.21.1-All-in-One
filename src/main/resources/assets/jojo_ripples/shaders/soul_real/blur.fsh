#version 330 core

// The bloom's levels: a Gaussian along one axis (sigma in texels, the edge texels repeated), or half the size with each
// texel the mean of the four under it (the source filtered linearly).

uniform sampler2D Src;
uniform vec2 SrcSize;
uniform int Mode;
uniform vec2 Direction;
uniform float Sigma;

out vec4 fragColor;

void main() {
    ivec2 c = ivec2(gl_FragCoord.xy);
    if (Mode == 1) {
        fragColor = vec4(texture(Src, (vec2(c) * 2.0 + 1.0) / SrcSize).rgb, 1.0);
        return;
    }
    int r = int(ceil(Sigma * 3.0));
    float s = max(Sigma, 0.5);
    ivec2 last = ivec2(SrcSize) - 1;
    ivec2 axis = ivec2(Direction);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int j = -r; j <= r; j++) {
        float w = exp(-0.5 * (float(j) / s) * (float(j) / s));
        sum += w * texelFetch(Src, clamp(c + axis * j, ivec2(0), last), 0).rgb;
        weights += w;
    }
    fragColor = vec4(sum / weights, 1.0);
}
