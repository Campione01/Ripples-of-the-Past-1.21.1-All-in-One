#version 330 core

// The flame round the two, in its window: it leaves their one outline on every side and flows upwards, thins out, tears and
// lets go of single drops. Colours are as shown, not linear, and multiplied by the alpha, which is how thick the flame is.

#include "../../evo_real/include/evo_common.glsl"
#include "window.glsl"

// their outline, softened by a few hundredths of a block, and widely
uniform sampler2D Near;
uniform sampler2D Wide;
// how far the world's up lies in the plane: 1 seen from the side, little from straight above
uniform float Rise;
// how high the flame reaches over what it burns on, in blocks
uniform float Reach;
// 0 while it is golden still, 1 when it is white and blue
uniform float Cold;

in vec2 uv;
out vec4 fragColor;

const vec3 WHITE = vec3(0.96, 0.99, 1.00);
const vec3 BLUE = vec3(0.42, 0.71, 1.00);
const vec3 PALE_GOLD = vec3(1.00, 0.87, 0.62);
const vec3 AMBER = vec3(1.00, 0.74, 0.34);
const int STEPS = 14;

float two(vec3 p) {
    return noise(p) * 0.64 + noise(p * 2.13 + 7.7) * 0.36;
}

// how thick the thread is that runs through here: 1 on it, thin
float thread(vec3 p) {
    float n = noise(p) * 0.74 + noise(p * vec3(2.1, 1.9, 1.0) + 3.1) * 0.26;
    return 1.0 - abs(2.0 * n - 1.0);
}

// what burns: 1 on the two, less and less down to nothing a third of a block beside them
float burning(vec2 at) {
    return max(smoothstep(0.012, 0.47, texture(Wide, at).r), texture(Near, at).r);
}

// single flecks that have come off it and go up a little faster than it does
float flecks(vec2 q, float bend, float t) {
    vec2 g = vec2(q.x * 6.0 + bend * 2.0, q.y * 4.6 - t * 0.33);
    vec3 cell = vec3(floor(g), 5.0);
    vec2 off = fract(g) - 0.5 - (vec2(hash(cell + 11.0), hash(cell + 23.0)) - 0.5) * 0.5;
    // torn like the flame they come from, and of all sizes
    float ragged = length(off * vec2(1.0, 0.6)) + (noise(vec3(g * 5.0, cell.x + 3.0)) - 0.5) * 0.16;
    float size = 0.07 + 0.11 * hash(cell + 37.0);
    return step(0.86, hash(cell)) * smoothstep(size, size * 0.6, ragged);
}

void main() {
    vec2 q = blocks(uv);
    float t = Tick;
    // the air's slow eddies carry everything with them
    vec2 e = vec2(q.x * 1.5, q.y * 1.0 - t * 0.052);
    float bend = two(vec3(e, t * 0.011)) - 0.5;
    float curl = noise(vec3(e * 2.9 + 5.0, t * 0.03)) - 0.5;
    // all that burns below, along a path that sways the more the longer it is: little under their soles, much over them
    float here = burning(window(q - vec2((bend * 1.25 + curl * 0.5) * 0.06, 0.0)));
    float v = 0.0;
    float weights = 0.0;
    float up = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float s = (float(i) + 0.5) / float(STEPS);
        float h = Reach * s * (0.45 + 0.55 * s);
        vec2 from = q - vec2((bend * 1.25 + curl * 0.5) * (h + 0.06), h * Rise);
        float w = 1.0 - s * 0.8;
        float burns = burning(window(from));
        v += burns * w;
        up += burns * w * s;
        weights += w;
    }
    up = v > 0.0 ? up / v : 0.0;
    v = clamp(v / weights * 1.05 + here * 0.18, 0.0, 1.0);
    up = smoothstep(0.42, 0.80, up);
    // tongues: the flame ends where what is left of it is less than this
    float tongues = two(vec3(q.x * 3.1 + bend * 2.2, q.y * 1.15 - t * 0.078, 3.7));
    float fine = two(vec3(q.x * 7.5 + bend * 3.5 + curl, q.y * 2.6 - t * 0.155, 9.1));
    float shreds = noise(vec3(q.x * 17.0 + bend * 5.0 + curl * 2.0, q.y * 7.5 - t * 0.27, 4.4));
    float ends = clamp(tongues * 1.05 + (fine - 0.5) * 0.66 + (shreds - 0.5) * 0.30 - 0.14, 0.03, 0.95);
    // it tears outwards; right beside their limbs there is no hole in it
    float wide = texture(Wide, uv).r;
    ends = min(ends, mix(0.95, 0.38, smoothstep(0.14, 0.32, wide)));
    float body = smoothstep(ends, ends + 0.11, v);
    // inside it is full of pale blue, thicker here and thinner there, not a rim round nothing
    float cloudy = smoothstep(0.25, 0.75, two(vec3(q.x * 2.3 + bend * 1.8, q.y * 1.5 - t * 0.055, 15.0)));
    // silk: bright threads that run upwards in it
    float silk = pow(thread(vec3(q.x * 4.6 + bend * 3.4, q.y * 0.85 - t * 0.070, 1.3 + t * 0.006)), 5.0);
    float finer = pow(thread(vec3(q.x * 10.0 + bend * 4.5 + curl, q.y * 1.7 - t * 0.125, 6.0)), 4.0);
    float strands = silk * 0.8 + finer * 0.5;
    // white where it leaves the body, blue in the hollows and further out, a breath of gold where it ends
    float beside = smoothstep(0.05, 0.44, wide) * smoothstep(0.93, 0.62, wide);
    float margin = 1.0 - smoothstep(0.0, 0.30, v - ends);
    float core = beside * (1.0 - up * 0.6);
    // the points of its tongues have a clear white heart; its sides have none, or it would be a line drawn round them
    float stroke = smoothstep(0.0, 0.08, v - ends) * smoothstep(0.30, 0.10, v - ends) * smoothstep(0.30, 0.62, fine)
            * smoothstep(0.62, 0.20, wide) * smoothstep(0.12, 0.60, up);
    // towards its torn edge it is white, in flakes and not as a line drawn round it
    float torn = body * smoothstep(0.42, 0.06, v - ends) * smoothstep(0.30, 0.66, shreds * 0.45 + fine * 0.55);
    float white = clamp(core * 0.62 + strands * 0.60 + stroke * 0.9 + torn * 0.55, 0.0, 1.0);
    float gold = clamp(margin * margin * 0.45 + smoothstep(0.35, 0.95, up) * 0.45, 0.0, 1.0) * (1.0 - white * 0.55);
    vec3 colour = mix(mix(BLUE, WHITE, white), PALE_GOLD, gold * 0.90);
    // it catches from the light that was there before, and is golden until it has grown
    vec3 warm = mix(mix(AMBER, IVORY, white), GOLD, gold * 0.5);
    float thick = body * clamp(0.30 + 0.26 * cloudy + 0.26 * core + 0.55 * strands + 0.42 * torn + 0.36 * stroke, 0.0, 1.0);
    float spark = flecks(q, bend, t) * smoothstep(0.02, 0.10, v) * smoothstep(0.42, 0.24, v) * (1.0 - body);
    thick = max(thick, spark * 0.9);
    colour = mix(mix(warm, colour, Cold), mix(IVORY, WHITE, Cold), spark);
    fragColor = vec4(colour * thick, thick);
}
