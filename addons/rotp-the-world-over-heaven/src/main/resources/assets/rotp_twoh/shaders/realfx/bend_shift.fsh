#version 330 core
// Where the colour that is at a place of the body now came from, back along bend_flows.fsh's three flows; and the trembling of
// the air right at the outline, and of the outline with it. Seen from the place, in blocks.
#include "bend_field.glsl"
#include "../../include/bend_noise.glsl"

uniform sampler2D Flows;
uniform sampler2D Rest;
uniform float Amount;               // of the whole way
uniform float Blur;                 // a share of it, to both sides: between the two the picture is smeared
uniform float DrawIn;               // at the point struck
uniform float Size;
uniform float Air;                  // how far beside the outline the air trembles, in blocks
uniform float Tremble;              // by how much at the most, in blocks
uniform float Seconds;
uniform int Seed;

layout(location = 0) out vec4 fragColor;     // for a little less of the way, for a little more
layout(location = 1) out vec4 air;           // the trembling; bend_flows.fsh's blocks from the outline, and how far ahead

const int STEPS = 10;

vec2 flowAt(vec2 p, int flow) {
    vec2 uv = clamp(p / TexelBlocks + Origin, vec2(0.5), Field - 0.5) / vec2(textureSize(Flows, 0));
    if (flow == 2) return textureLod(Rest, uv, 0.0).xy;
    vec4 both = textureLod(Flows, uv, 0.0);
    return flow == 0 ? both.xy : both.zw;
}

vec2 back(vec2 p, float amount) {
    float step_ = amount / float(STEPS);
    for (int flow = 2; flow >= 0; flow--) {
        for (int k = 0; k < STEPS; k++) {
            p -= flowAt(p - flowAt(p, flow) * step_ * 0.5, flow) * step_;
        }
    }
    return p;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    vec4 rest = texelFetch(Rest, texel, 0);
    vec2 p = blocksAt(texel);
    float r = length(p);

    float much = 2.0 * Tremble * Amount * (0.35 + 0.65 * exp(-pow(r / (0.6 * Size), 2.0)))
        * (1.0 - smoothed(0.4 * Air, Air, abs(rest.z)));
    vec2 wave = p / (0.11 * Size);
    air = much <= 0.0 ? vec4(0.0, 0.0, rest.zw)
        : vec4(noise(wave + vec2(2.0 * Seconds, 0.0), Seed + 20) * much, noise(wave - vec2(0.0, 2.0 * Seconds), Seed + 21) * much,
            rest.zw);

    if (rest.z < -2.0 * TexelBlocks) {
        fragColor = vec4(0.0);
        return;
    }
    vec2 from = p * (1.0 + DrawIn * Amount * smoothed(0.0, 0.02, rest.z) * exp(-pow(r / (0.22 * Size), 2.0)));
    fragColor = vec4(back(from, Amount * (1.0 - Blur)) - p, back(from, Amount * (1.0 + Blur)) - p);
}
