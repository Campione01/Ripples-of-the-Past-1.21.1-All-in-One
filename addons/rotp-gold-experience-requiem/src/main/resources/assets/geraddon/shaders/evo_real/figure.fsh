#version 330 core

// The figure's colour as its texture has it (not linear), which way it faces, and how hot it is: shell and Requiem as one solid
// picture. In the colour's alpha, while the Stand's own renderer draws Gold Experience: how much of this colour is to be painted
// over him (the cracks).

#include "evo_common.glsl"

uniform sampler2D Skin;
uniform sampler2D Cracks;
uniform float CrackHeat;
uniform float LiftTicks;
uniform float Drawn;
uniform vec4 Vein;

in vec2 texel;
in vec3 normal;
in vec3 at;
in vec3 own;
flat in int side;
flat in float reach;
flat in vec4 plate;

layout(location = 0) out vec4 outColour;
layout(location = 1) out vec4 outFacing;

const vec3 RAW = vec3(0.80, 0.62, 0.34);
const vec3 CLEFT = vec3(0.135, 0.055, 0.03);
const vec3 RIDGE = vec3(1.00, 0.93, 0.70);

bool crackAt(ivec2 t) {
    vec4 c = texelFetch(Cracks, clamp(t, ivec2(0), textureSize(Cracks, 0) - 1), 0);
    // the lines alone: neither the texture's dark rim nor the pale gold beside them where the old cracks widened
    return c.a > 0.5 && c.b > 0.1 && (c.b < 0.5 || c.b > 0.72);
}

// The cracks as they run in dry glaze: the texture's texels, taken four by four, say where one goes; it goes there in straight
// pieces from corner to corner. A corner lies where its four texels alone put it, so that nothing moves when a crack grows.
int four(ivec2 c) {
    int m = 0;
    for (int i = 0; i < 4; i++) {
        m |= crackAt(c * 2 + ivec2(i & 1, i >> 1)) ? 1 << i : 0;
    }
    return m;
}

int texels(int m) {
    return (m & 1) + (m >> 1 & 1) + (m >> 2 & 1) + (m >> 3 & 1);
}

vec2 corner(ivec2 c) {
    return vec2(c) * 2.0 + 1.0 + (vec2(hash(vec3(c, 31.0)), hash(vec3(c, 47.0))) - 0.5) * 1.3;
}

// half as wide as the cleft is at a corner, in texels
float width(ivec2 c) {
    float h = hash(vec3(c, 59.0));
    return 0.07 + 0.19 * h * h;
}

bool across(int left, int right) {
    return (left & 10) != 0 && (right & 5) != 0;
}

bool down(int upper, int lower) {
    return (upper & 12) != 0 && (lower & 3) != 0;
}

// Where a crack is broad its pieces would make a net: every second one is left out.
bool stays(int a, int b, ivec2 c, float way) {
    return texels(a) < 3 || texels(b) < 3 || hash(vec3(c, way)) > 0.5;
}

void piece(vec2 p, vec2 a, vec2 b, float atA, float atB, inout vec3 best) {
    vec2 ab = b - a;
    float t = clamp(dot(p - a, ab) / dot(ab, ab), 0.0, 1.0);
    vec2 q = a + ab * t;
    float d = distance(p, q);
    float border = d - mix(atA, atB, t);
    if (border < best.x) {
        best = vec3(border, d, q.y - p.y);
    }
}

// x: how far the border of the nearest cleft is, in texels, below 0 inside it; y: how far its middle is; z: over 0 above it
vec3 cracks(vec2 p) {
    ivec2 first = ivec2(floor(p * 0.5)) - 1;
    int on[9];
    for (int k = 0; k < 9; k++) {
        on[k] = four(first + ivec2(k % 3, k / 3));
    }
    vec3 best = vec3(9.0, 9.0, 0.0);
    for (int k = 0; k < 9; k++) {
        if (on[k] == 0) {
            continue;
        }
        ivec2 c = first + ivec2(k % 3, k / 3);
        vec2 a = corner(c);
        float wide = width(c);
        bool right = k % 3 < 2 && across(on[k], on[k + 1]);
        bool below = k < 6 && down(on[k], on[k + 3]);
        if (right && stays(on[k], on[k + 1], c, 71.0)) {
            piece(p, a, corner(c + ivec2(1, 0)), wide, width(c + ivec2(1, 0)), best);
        }
        if (below && stays(on[k], on[k + 3], c, 83.0)) {
            piece(p, a, corner(c + ivec2(0, 1)), wide, width(c + ivec2(0, 1)), best);
        }
        // two that touch by a corner are joined only when nothing else joins them
        if (k < 6 && k % 3 < 2 && (on[k] & 8) != 0 && (on[k + 4] & 1) != 0
                && !(right && down(on[k + 1], on[k + 4])) && !(below && across(on[k + 3], on[k + 4]))) {
            piece(p, a, corner(c + ivec2(1, 1)), wide, width(c + ivec2(1, 1)), best);
        }
        if (k < 6 && k % 3 > 0 && (on[k] & 4) != 0 && (on[k + 2] & 2) != 0
                && !(across(on[k - 1], on[k]) && down(on[k - 1], on[k + 2])) && !(below && across(on[k + 2], on[k + 3]))) {
            piece(p, a, corner(c + ivec2(-1, 1)), wide, width(c + ivec2(-1, 1)), best);
        }
        // here and there a twig that ends in nothing
        if (texels(on[k]) > 1 && hash(vec3(c, 61.0)) < 0.42) {
            float angle = hash(vec3(c, 67.0)) * 6.2831853;
            piece(p, a, a + vec2(cos(angle), sin(angle)) * (0.8 + 0.9 * hash(vec3(c, 73.0))), wide * 0.8, 0.0, best);
        }
    }
    return best;
}

void main() {
    vec4 skin = texture(Skin, texel);
    vec2 onCracks = texel * vec2(textureSize(Cracks, 0));
    float pixel = max(length(dFdx(onCracks)), length(dFdy(onCracks)));
    if (skin.a < 0.1) {
        discard;
    }
    float since = plate.x;
    float lift = plate.y;
    vec3 colour = skin.rgb;
    float heat = 0.0;
    float left = 1.0;
    float painted = 0.0;
    if (side == 3) {
        // under the shell: seen from the moment light comes out under its plate; what reaches out of the shell grows after it
        float grain = hash(floor(own * 2.0) + 3.0);
        float opens = reach > 1.5 ? min(reach * 0.12, 1.0) + grain : -LiftTicks;
        if (since < opens) {
            discard;
        }
        heat = 0.42 * exp(-max(since, 0.0) / 2.5) * (since < 0.0 ? 0.3 + 0.7 * lift : 1.0);
        // his eyes are awake
        float eye = smoothstep(0.10, 0.22, min(colour.r, colour.b) - colour.g) * step(0.3, colour.r) * plate.w;
        colour = mix(colour, vec3(1.0, 0.16, 0.62), eye * 0.75);
        heat = mix(heat, OWN_LIGHT + 0.42, step(0.5, eye));
    }
    else {
        left = plate.z;
        if (left < 0.02) {
            discard;
        }
        float cool = exp(-max(since, 0.0) / 9.0);
        if (side == 0) {
            vec3 b = cracks(onCracks);
            float soft = clamp(pixel * 0.6, 0.03, 0.5);
            float away = length(at - Wound.xyz);
            float near = exp(-away * 2.3);
            // wider near the wound, and never so thin that it is lost between two points of the picture
            float border = b.x - 0.13 * near - pixel * 0.22;
            float cleft = smoothstep(soft, -soft, border);
            float lip = smoothstep(0.20 + soft * 0.5, 0.02, border) * (1.0 - cleft) * smoothstep(-0.05, 0.10, b.z);
            // the light stands in the deepest of it alone: near the wound all along, farther off only here and there
            float deep = smoothstep(max(0.10, pixel * 0.6) + soft * 0.3, 0.0, b.y);
            float here = smoothstep(0.66, 0.88, noise(vec3(onCracks * 0.17, 5.0)));
            float inner = near * smoothstep(0.12, 0.62, near);
            float run = (inner + 0.16 * here * (1.0 - near)) * (0.72 + 0.28 * sin(Tick * 0.33 - away * 8.0));
            // and a thin warm line on the borders of the innermost ones
            float warm = smoothstep(0.14 + soft, 0.0, abs(border)) * smoothstep(0.42, 0.72, near);
            colour = mix(colour, mix(colour, RIDGE, 0.45), lip);
            // the few broad ones, the stems of it all, are the darkest
            float stem = smoothstep(0.14, 0.22, b.y - b.x);
            colour = mix(colour, CLEFT * mix(1.15, 0.55, smoothstep(0.0, -0.16, border)) * (1.0 - 0.3 * stem), cleft * mix(0.96, 1.0, stem));
            heat += (deep * 1.9 * run + warm * 0.42) * CrackHeat * (since < 0.0 ? 1.0 : cool);
            painted = max(cleft * 0.96, lip * 0.45);
        }
        else {
            colour = mix(colour, RAW, side == 1 ? 0.7 : 0.45) * (side == 1 ? 0.72 : 1.0);
            heat += (side == 1 ? 0.12 : 0.55) * lift * cool;
        }
    }
    // the arrow's light goes up the raised arm under the skin, the shell's and then Requiem's own
    if (heat < OWN_LIGHT) {
        vec3 vein = at - Vein.xyz;
        heat += Vein.w * exp(-dot(vein, vein) / 0.030) * 0.60;
    }
    vec3 n = normalize(normal);
    // a wall is seen from both sides
    outFacing = vec4(dot(n, at) > 0.0 ? -n : n, heat * left);
    outColour = vec4(colour, Drawn > 0.5 ? 1.0 : painted);
}
