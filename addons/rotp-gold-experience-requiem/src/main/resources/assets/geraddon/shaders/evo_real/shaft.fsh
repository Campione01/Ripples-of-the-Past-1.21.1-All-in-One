#version 330 core

// Light drawn out into the haze away from the wound: each point gathers what glows on its way back to the wound. Run twice,
// the second time over the short steps of the first. What stands before the light leaves its shadow in it by itself.

uniform sampler2D Source;
uniform vec2 From;
uniform float Share;
uniform float Fall;
uniform float Aspect;

in vec2 uv;
out vec4 fragColor;

const int STEPS = 14;

float dither(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

void main() {
    vec2 way = (From - uv) * Share;
    float jitter = dither(gl_FragCoord.xy);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float s = (float(i) + jitter) / float(STEPS);
        float w = exp(-s * Fall);
        sum += texture(Source, uv + way * s).rgb * w;
        weights += w;
    }
    fragColor = vec4(sum / weights, 1.0);
}
