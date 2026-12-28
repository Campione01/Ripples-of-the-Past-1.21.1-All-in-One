#version 330 core

// The golden curtain on the border round a running Return to Zero, over the finished picture: light added to what is left of the
// picture after the haze has taken its share of green and blue. See GerRtzCurtain.
#include "rtz_curtain_numbers.glsl"

uniform mat4 ViewProj;
uniform float Side;             // its length in blocks
uniform sampler2D Depth;        // the scene with its water and glass: raw window depth, 1 for the sky
uniform vec2 DepthFilled;       // the part of it an upscaler has filled
uniform float CameraY;
uniform float Seconds;
uniform float Light;
uniform vec3 Colour;
uniform vec3 Takes;
uniform vec2 Folds;             // the light between them and on them
uniform float FlatGains;
uniform float Day;              // 0 to 1
uniform float Shown;            // 0 to 1
uniform vec4 Foot[MOST_FOOT_NODES / 4];  // the ground along the border, from the camera

in vec3 fromCamera;
in float along;
flat in int side;

layout(location = 0, index = 0) out vec4 added;
layout(location = 0, index = 1) out vec4 left;  // the share of the picture that stays

const float SOFT_LEAST = 5.0;
const float SOFT_BY = 0.1;
const float SOFT_MOST = 10.0;
const float FRONT_BLOCKS = 0.75;
const float FRONT_PIXELS = 3.0;
const float FRONT_PIXELS_PER_ROW = 1.0 / 600.0;
const float SKY = 1.0e9;
const float LEAST = 0.002;
const float TURN = 6.2831853;
const vec2 INWARD[4] = vec2[4](vec2(0.0, 1.0), vec2(-1.0, 0.0), vec2(0.0, -1.0), vec2(1.0, 0.0));

float node(int i, int j, uint seed) {
    uint h = uint(i) * 0x9E3779B1u ^ uint(j) * 0x85EBCA77u ^ seed * 0xC2B2AE3Du;
    h = (h ^ (h >> 15u)) * 0x2C1B3C6Du;
    h = (h ^ (h >> 12u)) * 0x297A2D39u;
    return float((h ^ (h >> 15u)) >> 8u) / 16777216.0;
}

// How many of them go round the four sides.
float around(float wide) {
    return floor(4.0 * Side / wide + 0.5);
}

float noise(Noise n, float border, float y) {
    float cells = around(n.wide);
    float cell = mod((border + n.drift * Seconds) * cells / (4.0 * Side), cells);
    float up = (y - n.rise * Seconds) / n.high;
    int i = int(cell) % int(cells);
    int next = (i + 1) % int(cells);
    int j = int(floor(up));
    vec2 t = vec2(fract(cell), fract(up));
    t = t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    return mix(mix(node(i, j, n.seed), node(next, j, n.seed), t.x),
            mix(node(i, j + 1, n.seed), node(next, j + 1, n.seed), t.x), t.y);
}

float footNode(int i) {
    int nodes = int(around(FOOT_NODE_BLOCKS));
    int n = (i + nodes) % nodes;
    return Foot[n / 4][n % 4];
}

float footAt(float border) {
    float at = border / FOOT_NODE_BLOCKS;
    int nearest = int(floor(at + 0.5));
    float off = at - float(nearest);
    return footNode(nearest - 1) * 0.5 * (0.5 - off) * (0.5 - off) + footNode(nearest) * (0.75 - off * off)
            + footNode(nearest + 1) * 0.5 * (0.5 + off) * (0.5 + off);
}

// How far along this pixel's look the scene is at another pixel close by, or at its own.
float sceneAt(vec2 pixel, vec2 perBlock) {
    ivec2 last = textureSize(Depth, 0) - 1;
    float raw = texelFetch(Depth, clamp(ivec2(pixel * DepthFilled), ivec2(0), last), 0).r;
    if (raw >= 1.0) return SKY;
    float z = raw * 2.0 - 1.0;
    return (ViewProj[3][2] - z * ViewProj[3][3]) / (z * perBlock.y - perBlock.x);
}

float inFront(vec2 pixel, vec2 perBlock, float away) {
    float gap = away - sceneAt(pixel, perBlock);
    return gap > 0.0 && gap < FRONT_BLOCKS ? smoothstep(0.0, FRONT_BLOCKS, gap) : 1.0;
}

void main() {
    float border = float(side) * Side + along;
    float height = fromCamera.y - footAt(border);
    float away = length(fromCamera);
    float share = Shown * smoothstep(0.0, clamp(FOOT_LEAST + FOOT_BY * away, FOOT_LEAST, FOOT_MOST), height);
    if (share < LEAST) discard;

    vec3 look = fromCamera / away;
    vec2 perBlock = vec2(dot(vec3(ViewProj[0][2], ViewProj[1][2], ViewProj[2][2]), look),
            dot(vec3(ViewProj[0][3], ViewProj[1][3], ViewProj[2][3]), look));
    float behind = sceneAt(gl_FragCoord.xy, perBlock) - away;
    if (behind <= 0.0) discard;

    float level = length(fromCamera.xz);
    share *= smoothstep(0.0, clamp(SOFT_LEAST + SOFT_BY * away, SOFT_LEAST, SOFT_MOST), behind)
            * smoothstep(NEAR_NONE, NEAR_ALL, level) / (1.0 + pow(max(level - FAR_FROM, 0.0) / FAR_OVER, FAR_POWER));

    vec2 beside = INWARD[(side + (along < Side * 0.5 ? 3 : 1)) % 4];
    float turn = 0.5 * (1.0 - smoothstep(0.0, CORNER_ROUNDS, min(along, Side - along)));
    float straight = abs(dot(look.xz, normalize(mix(INWARD[side], beside, turn))));
    share *= mix(FLAT_LEAST, 1.0, smoothstep(0.0, FLAT_ALL, straight)) * (1.0 + FlatGains * (1.0 - smoothstep(GAIN_ALL, GAIN_FROM, straight)));

    float y = fromCamera.y + CameraY;
    float spread = away / max(straight, 1.0e-3);
    float broad = mix(noise(BROAD, border, y), 0.5, smoothstep(BROAD_ALL, BROAD_NONE, spread));
    float thins = min(LOW + HIGHER_BY * level, HIGH) * (0.75 + 0.5 * broad);
    share *= exp(-pow(max(height - THINS_FROM, 0.0) / thins, UP_POWER));
    if (share < LEAST) discard;

    float turns = TURN * ((border + WAVE_DRIFT * Seconds) * around(WAVE_BLOCKS) / (4.0 * Side) + WAVE_BEND * noise(SWAY, border, y));
    float wave = 0.42 * sin(turns) + 0.16 * sin(2.0 * turns + 1.1);
    float seen = (1.0 - smoothstep(FOLDS_ALL, FOLDS_NONE, spread)) * smoothstep(FOLDS_FLAT_NONE, FOLDS_FLAT_ALL, straight);
    float fold = clamp(0.5 + seen * (wave * (0.35 + 0.65 * smoothstep(0.2, 0.8, broad)) + 0.5 * (broad - 0.5)), 0.0, 1.0);
    share *= mix(Folds.x, Folds.y, fold);

    // What stands just before it would be cut out of it in a line.
    float reach = max(FRONT_PIXELS, floor(float(textureSize(Depth, 0).y) * FRONT_PIXELS_PER_ROW + 0.5));
    share *= 0.25 * (inFront(gl_FragCoord.xy + vec2(reach, 0.0), perBlock, away)
            + inFront(gl_FragCoord.xy - vec2(reach, 0.0), perBlock, away)
            + inFront(gl_FragCoord.xy + vec2(0.0, reach), perBlock, away)
            + inFront(gl_FragCoord.xy - vec2(0.0, reach), perBlock, away));

    // The picture has 256 steps a channel: without a grain the slow folds would show each of them as a line.
    float grain = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715)))) - 0.5;
    float most = min(share, 1.0);
    added = vec4(max(mix(Colour, vec3(1.0), PALE_BY * most * most) * Light * share + grain / 255.0, 0.0), 0.0);
    left = vec4(1.0 - Takes * mix(most * (2.0 - most), share, Day), 1.0);
}
