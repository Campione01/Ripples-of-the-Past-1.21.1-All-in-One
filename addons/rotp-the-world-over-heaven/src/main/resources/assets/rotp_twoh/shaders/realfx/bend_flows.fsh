#version 330 core
// The three flows a marked body's colours are carried along (MarkShow): a slow turn round the point struck, and two marblings
// after each other, the curl of a noise each; one alone would wind into stripes. They come to rest towards the outline and
// only run along it there, so that nothing beside the body is ever taken and no circle cuts through it.
#include "bend_field.glsl"
#include "../../include/bend_noise.glsl"

uniform sampler2D Found;            // bend_outline.fsh
uniform sampler2D GroupDepth;
uniform vec2 DepthRange;
uniform float Size;                 // MarkShow.bodySize
uniform float Margin;               // of the margins at the outline, 1 for a player's body and any larger one
uniform float Turn;                 // at the point struck, in radians
uniform float Fold;                 // how far a marbling carries a colour at the most, in sizes
uniform float Wave;                 // from fold to fold, in sizes
uniform float Far;                  // how much of it is left far from the point struck
uniform float Front;                // how far all of it has come, in blocks
uniform float Drift;                // of the noise, in waves
uniform int Seed;

layout(location = 0) out vec4 fragColor;     // the turn, the first marbling: blocks for the whole way
layout(location = 1) out vec4 rest;          // the second; blocks from the outline, below 0 beside the body; how far ahead it is

const float SECOND_WAVE = 0.62;
const float SECOND_FOLD = 0.6;
const float SECOND_OFF = 7.3;
const int SECOND_SEED = 7;
const float CURL_OF_NOISE = 1.6;    // the curl of a gradient noise is at most about this much of its height to its length
const float BLOCKS_UNKNOWN = 1.0;   // farther from the outline than anything asks for

// The curl of the noise at p, blocks for the whole way.
vec2 marbling(vec2 p, float wave, float fold, float drift, float off, int seed) {
    float e = 0.5 * TexelBlocks;
    vec2 shift = vec2(drift, off);
    float height = fold * wave / CURL_OF_NOISE / (2.0 * e);
    float up = noise((p + vec2(0.0, e)) / wave + shift, seed) - noise((p - vec2(0.0, e)) / wave + shift, seed);
    float right = noise((p + vec2(e, 0.0)) / wave + shift, seed) - noise((p - vec2(e, 0.0)) / wave + shift, seed);
    return vec2(up, -right) * height;
}

// Blocks from the outline, below 0 beside the body; the outline lies between two texels.
float depthAt(ivec2 texel) {
    texel = clamp(texel, ivec2(0), lastTexel());
    vec4 found = texelFetch(Found, texel, 0);
    if (found.zw == vec2(texel)) {
        return found.x < 0.0 ? BLOCKS_UNKNOWN : (distance(found.xy, vec2(texel)) - 0.5) * TexelBlocks;
    }
    return found.z < 0.0 ? -BLOCKS_UNKNOWN : (0.5 - distance(found.zw, vec2(texel))) * TexelBlocks;
}

// Away from the nearest place of the outline.
vec2 inwards(ivec2 t) {
    vec2 slope = vec2(0.0);
    for (int k = -1; k <= 1; k++) {
        float weight = k == 0 ? 2.0 : 1.0;
        slope.x += weight * (depthAt(t + ivec2(1, k)) - depthAt(t + ivec2(-1, k)));
        slope.y += weight * (depthAt(t + ivec2(k, 1)) - depthAt(t + ivec2(k, -1)));
    }
    float steep = length(slope);
    return steep > 1.0e-6 ? slope / steep : vec2(0.0);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    float depth = depthAt(texel);
    vec4 found = texelFetch(Found, texel, 0);
    float body = found.z < 0.0 ? 1.0 : texelFetch(GroupDepth, pixelAt(ivec2(found.zw)), 0).r;
    float ahead = DepthRange.x / ((1.0 - body) + body * DepthRange.y);
    // a little past the outline too: the body's own edge lies between a texel within it and one beside it
    if (depth < -2.0 * TexelBlocks) {
        fragColor = vec4(0.0);
        rest = vec4(0.0, 0.0, depth, ahead);
        return;
    }
    vec2 p = blocksAt(texel);
    float r = length(p);
    float near = Far + (1.0 - Far) * exp(-pow(r / (0.48 * Size), 2.0));
    float turn = Turn * exp(-pow(r / (0.28 * Size), 2.0));
    float wave = Wave * Size;
    vec2 flows[3] = vec2[3](vec2(-p.y, p.x) * turn,
        marbling(p, wave, Fold * Size, Drift, 0.0, Seed) * near,
        marbling(p, SECOND_WAVE * wave, SECOND_FOLD * Fold * Size, -Drift, SECOND_OFF, Seed + SECOND_SEED) * near);
    float much = (0.30 + 0.70 * smoothed(0.0, 0.10 * Margin, depth)) * smoothed(0.0, 0.6 * Size, Front - r);
    float held = 1.0 - smoothed(0.015 * Margin, 0.13 * Margin, depth);
    vec2 inner = inwards(texel);
    for (int k = 0; k < 3; k++) {
        flows[k] = (flows[k] - inner * dot(flows[k], inner) * held) * much;
    }
    fragColor = vec4(flows[0], flows[1]);
    rest = vec4(flows[2], depth, ahead);
}
