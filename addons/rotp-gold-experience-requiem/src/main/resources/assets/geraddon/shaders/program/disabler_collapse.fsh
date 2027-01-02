#version 150
// The Disabler's ball (GerDisablerPostEffect; what it does when is in GerDisablerShow). After disabler_collapse.fsh of Gold
// Experience Requiem 1.2.3 (Inza, GPL-3.0): the ball by the camera's own rays and the unwarped depth, its black flowing lines
// and its double edge. Ours: the golden ring it begins as, the clear silver grey with soft light on edges in place of white
// outlines, the shells off its middle, the rest of gold.
// Lengths in blocks, places from the eye in the world's directions.

uniform sampler2D DiffuseSampler;
uniform sampler2D WorldDepth;
uniform mat4 InvViewProj;
uniform vec2 OutSize;
// The filled part of the depth in pixels: an upscaler draws the world into a corner of it.
uniform vec2 DepthSize;
uniform vec3 Middle;
// The middle's undivided place on the screen: x, y, w.
uniform vec3 OnScreen;
// How much one pixel covers as far away as the middle is.
uniform float PixelBlocks;
uniform float StandHeight;
uniform float FeetBelow;
uniform float Radius;
uniform float Dark;
uniform float Gold;
uniform float GoldWidth;
uniform float Rest;
uniform float ElapsedTicks;
// 1: the eye is in the ball.
uniform float Inside;
uniform float Visibility;

in vec2 texCoord;
out vec4 fragColor;

const vec3 BLACK = vec3(0.010, 0.008, 0.008);
const vec3 PAPER = vec3(1.000, 0.936, 0.790);
const vec3 GOLD = vec3(1.000, 0.620, 0.170);
const vec3 WARM = vec3(1.055, 1.000, 0.922);
const vec3 SOOT = vec3(0.022, 0.021, 0.022);
const vec3 SILVER = vec3(0.90, 0.90, 0.89);
const vec3 LUMA = vec3(0.25, 0.66, 0.09);
const float SKY_BLOCKS = 4000.0;
const int LOOKS = 8;
const float LOOK_SHARE[LOOKS] = float[LOOKS](0.24, 0.20, 0.16, 0.13, 0.10, 0.08, 0.05, 0.04);

vec3 sampleScene(vec2 uv) {
    vec2 border = 0.5 / OutSize;
    return texture(DiffuseSampler, clamp(uv, border, 1.0 - border)).rgb;
}

float depthAt(ivec2 pixel) {
    return texelFetch(WorldDepth, clamp(pixel, ivec2(0), ivec2(DepthSize) - 1), 0).r;
}

vec3 placeOf(vec2 uv, float depth) {
    vec4 place = InvViewProj * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    // Depth 1 can lie at infinity.
    return place.xyz / max(place.w, 1.0e-7);
}

vec3 placeAt(ivec2 pixel) {
    return placeOf((vec2(pixel) + 0.5) / DepthSize, depthAt(pixel));
}

float distanceAt(vec2 uv) {
    ivec2 pixel = ivec2(uv * DepthSize);
    return min(length(placeAt(pixel)), 400.0);
}

float brush(float sdf, float width, float aa) {
    return 1.0 - smoothstep(max(0.0, width - aa), width + aa, abs(sdf));
}

// A plane cuts the visible half of the ball. The strokes are curved, taper before their ends and tilt as time goes on.
float slash(vec3 n, vec2 axis, float bend, float bias, float phase, float width, float aa) {
    vec2 across = vec2(-axis.y, axis.x);
    float along = dot(n.xy, axis);
    float s = dot(n.xy, across) + bend * (n.z - 0.55) + bias;
    s += 0.036 * sin(4.5 * along - phase) + 0.015 * sin(7.3 * along + phase * 0.61);
    float sweep = 0.38 * sin(phase);
    float taper = 1.0 - smoothstep(0.0, 0.90, abs(along - sweep));
    float stroke = brush(s, 0.76 * width * taper, aa);
    float fibre = brush(s - width * 1.85, width * 0.19, aa);
    return taper * max(stroke, 0.69 * fibre);
}

float inkSlashes(vec3 n, float t, float aa) {
    float sway = sin(t * 0.78);
    vec2 a = normalize(vec2(1.0, 0.57 + 0.23 * sway));
    vec2 b = normalize(vec2(0.68 - 0.17 * sway, -1.0));
    float f = slash(n, a, 0.66, -0.57 + 0.20 * sway, t, 0.014, aa);
    f = max(f, slash(n, a, -0.85, 0.48 + 0.16 * cos(t), t + 2.5, 0.021, aa));
    f = max(f, slash(n, b, -0.75, -0.38 + 0.18 * cos(t), 0.72 * t, 0.012, aa));
    f = max(f, slash(n, b, 0.91, 0.62 + 0.12 * sway, t + 1.1, 0.026, aa));
    vec2 c = normalize(vec2(1.0, -0.33 + 0.34 * cos(0.49 * t)));
    f = max(f, slash(n, c, -0.51, 0.13 + 0.28 * sway, 0.86 * t, 0.010, aa));
    f = max(f, slash(n, c, 0.48, -0.68 - 0.12 * sway, 1.50 * t, 0.012, aa));
    return f;
}

vec3 silver(vec3 color) {
    return mix(SOOT, SILVER, pow(smoothstep(0.03, 0.78, dot(color, LUMA)), 0.92)) * WARM;
}

// Of the two neighbours on each axis the one nearer in place is taken: across an edge the other belongs to something else.
vec3 normalAt(ivec2 pixel, vec3 place) {
    vec3 right = placeAt(pixel + ivec2(1, 0)) - place;
    vec3 left = place - placeAt(pixel - ivec2(1, 0));
    vec3 above = placeAt(pixel + ivec2(0, 1)) - place;
    vec3 below = place - placeAt(pixel - ivec2(0, 1));
    vec3 normal = cross(dot(right, right) < dot(left, left) ? right : left, dot(above, above) < dot(below, below) ? above : below);
    normal /= max(length(normal), 1.0e-9);
    return dot(normal, place) > 0.0 ? -normal : normal;
}

// The ball's own light on who stands in it: on what faces its middle, and at the edges on that side, going out into the
// body. An edge that is turned away has none, so no outline can close.
float lightOn(vec3 place, vec2 outward) {
    float here = min(length(place), 400.0);
    float size = StandHeight / 2.1;
    float reach = max(2.0, 0.085 * size / PixelBlocks);
    float edge = 0.0;
    for (int i = 0; i < LOOKS; ++i) {
        vec2 off = outward * max(1.0, reach * float(i + 1) / float(LOOKS)) / OutSize;
        // A floor that runs off into the distance is no edge: its own slope is taken away.
        float drop = distanceAt(texCoord - off) - here - max(here - distanceAt(texCoord + off), 0.0);
        edge += LOOK_SHARE[i] * smoothstep(0.12, 0.45, drop);
    }
    vec3 to = Middle - place;
    float far = length(to);
    float faces = max(dot(normalAt(ivec2(texCoord * DepthSize), place), to / max(far, 1.0e-4)), 0.0);
    far /= size;
    return 0.71 * edge * exp(-far * far / 1.56) + 0.30 * faces * exp(-far * far / 0.90);
}

// A shell in the ball, off its middle: clear within, darker toward its rim.
vec3 shell(vec3 color, vec2 p, float radius, float along, float miss, float end, float deep, float aa) {
    float far = length(p) / radius;
    float front = max(0.0, along - sqrt(max(0.0, radius * radius - miss * miss)));
    float rim = pow(smoothstep(0.62, 1.0, far), 2.2) * (1.0 - smoothstep(1.0 - aa / radius, 1.0 + aa / radius, far));
    return front < end ? mix(color, BLACK, deep * rim) : color;
}

vec3 fromOutside(vec3 scene) {
    vec3 ray = normalize(placeOf(texCoord, 0.5));
    float along = dot(ray, Middle);
    float miss = length(cross(ray, Middle));
    if (along <= 0.0 || miss > max(Radius + 4.0 * GoldWidth, 2.0 * StandHeight)) {
        return scene;
    }
    // The depth is read where the pixel is, not where its colour is bent to: else outlines smear onto a wall in front.
    ivec2 pixel = ivec2(texCoord * DepthSize);
    bool sky = depthAt(pixel) >= 1.0;
    vec3 place = placeAt(pixel);
    float end = (sky ? SKY_BLOCKS : length(place)) + 0.015;
    vec2 delta = ((2.0 * texCoord - 1.0) * OnScreen.z - OnScreen.xy) * OutSize;
    vec2 outward = delta / max(length(delta), 1.0e-5);
    float aa = 0.82 * PixelBlocks;
    float d = miss - Radius;
    float seen = max(0.0, along - sqrt(max(0.0, Radius * Radius - miss * miss))) < end ? 1.0 : 0.0;
    vec3 fromMiddle = place - Middle;
    vec3 color = scene;

    if (!sky && Gold > 0.0) {
        float far = length(fromMiddle) / (1.2 * StandHeight);
        color += (0.25 + color) * GOLD * 0.30 * Gold * exp(-far * far);
    }

    if (Dark > 0.0 && seen > 0.0) {
        float within = 1.0 - smoothstep(-aa, aa, d);
        float u = min(miss / Radius, 1.0);
        if (within > 0.0) {
            vec2 bend = outward * (-0.055 * Radius * smoothstep(0.72, 0.97, u) * within * Dark / PixelBlocks);
            vec3 core = silver(sampleScene(texCoord + bend / OutSize));
            if (!sky && length(fromMiddle) < Radius) {
                core += PAPER * 0.85 * lightOn(place, outward);
            }
            core *= 1.0 - 0.80 * pow(smoothstep(0.55, 1.0, u), 1.7);
            vec2 p = outward * miss;
            core = shell(core, p - vec2(0.085, 0.045) * Radius, 0.82 * Radius, along, miss, end, 0.34, aa);
            core = shell(core, p - vec2(-0.120, 0.030) * Radius, 0.60 * Radius, along, miss, end, 0.52, aa);
            vec3 n = vec3(outward * u, sqrt(max(0.0, 1.0 - u * u)));
            float details = smoothstep(12.0, 58.0, Radius / PixelBlocks);
            float lines = inkSlashes(n, ElapsedTicks, aa / Radius) * details * smoothstep(0.30, 0.58, u);
            core = mix(core, BLACK * 0.30, 0.95 * lines);
            color = mix(color, core, within * Dark);
        }
        // One thick line and a finer one within it, whole to the end. They take the golden one's place.
        float side = dot(outward, vec2(-0.64, 0.77));
        float line = max(0.95 * PixelBlocks, 0.010 * Radius);
        float edge = max(brush(d, line * (1.22 + 0.38 * side), aa), 0.75 * brush(d + 4.3 * line, 0.45 * line, aa));
        color = mix(color, BLACK, edge * min(1.0, 1.5 * Dark) * (1.0 - Gold) * (1.0 - Gold));
    }

    if (Gold > 0.0) {
        float over = max(0.0, along - sqrt(max(0.0, Radius * Radius - miss * miss)));
        if (over < end) {
            float glow = exp(-max(d, 0.0) / (0.42 * GoldWidth)) * smoothstep(-0.05 * Radius, 0.0, d);
            color = min(color + (GOLD * 1.25 + PAPER * 0.25) * Gold * glow, 1.0);
            float line = max(1.3 * PixelBlocks, 0.016 * Radius);
            color = mix(color, PAPER, Gold * brush(d - line, line, aa));
        }
    }

    if (Rest > 0.0) {
        float size = StandHeight / 2.1;
        float high = fromMiddle.y + FeetBelow;
        bool body = !sky && length(fromMiddle.xz) < 0.95 * size && high > 0.03 && high < 1.15 * StandHeight;
        vec2 p = outward * miss / (vec2(0.40, 0.52) * StandHeight);
        float haze = exp(-dot(p, p)) * smoothstep(-0.7, 0.1, end - along);
        color += mix(GOLD, PAPER, 0.35) * Rest * (body ? 0.17 + 0.60 * lightOn(place, outward) : 0.09 * haze);
    }
    return color;
}

vec3 fromInside(vec3 scene) {
    vec2 p = (texCoord - 0.5) * OutSize / OutSize.y;
    vec2 corner = 2.0 * texCoord - 1.0;
    float border = smoothstep(0.62, 1.30, length(corner));
    vec3 core = silver(scene) * (0.60 - 0.42 * border * (1.0 - Gold));
    vec2 q = p / 0.93;
    vec3 n = vec3(q, sqrt(max(0.0, 1.0 - dot(q, q))));
    float lines = inkSlashes(n, ElapsedTicks, 0.82 / (0.93 * OutSize.y)) * smoothstep(0.30, 0.66, length(p));
    core = mix(core, BLACK, 0.87 * lines);
    vec3 color = mix(scene, core, Dark);
    // Over the full light of day less of it is as golden: more would only be white.
    return color + mix(GOLD, PAPER, 0.25) * (mix(0.34, 0.80, Dark) * Gold + 0.16 * Rest) * pow(border, 1.8);
}

void main() {
    vec3 scene = sampleScene(texCoord);
    vec3 color = scene;
    if (Visibility > 0.0) {
        color = Inside > 0.5 ? fromInside(scene) : fromOutside(scene);
    }
    // Opaque: the blit after this pass lays it on by its alpha.
    fragColor = vec4(mix(scene, clamp(color, 0.0, 1.0), clamp(Visibility, 0.0, 1.0)), 1.0);
}
