// Where an effect's universe is painted over a shader pack's finished picture, and what is left of the wall beside it.
// Before the import a program has: uniform sampler2D Sampler0 (the mask), uniform vec2 MaskSize, uniform int UseMask (0: no mask,
// all of it is void) and bool isMarked(float depth).

// The finished picture before the paint (CosmosPicture).
uniform sampler2D Sampler1;

// Of a mask pixel beside the void: the wall is looked for this far outwards, the body this far inwards.
const float WALL_AWAY = 2.0;
const float BODY_AWAY = 1.5;
// Nearer to each other the two cannot be told apart.
const float LEAST_APART = 0.05;

float marked(ivec2 pixel) {
    return isMarked(texelFetch(Sampler0, clamp(pixel, ivec2(0), ivec2(MaskSize) - 1), 0).r) ? 1.0 : 0.0;
}

// How much of this display pixel is the void, up to the edge of what stands before it: a pixel left out there shows the wall the pack
// drew for the shell as a light line round every body.
float voidCoverage(vec2 uv) {
    if (UseMask == 0) return 1.0;
    vec2 p = uv * MaskSize - 0.5;
    ivec2 c = ivec2(floor(p));
    vec2 f = p - floor(p);
    return mix(mix(marked(c), marked(c + ivec2(1, 0)), f.x), mix(marked(c + ivec2(0, 1)), marked(c + ivec2(1, 1)), f.x), f.y);
}

// A pack smooths its picture over several frames, and the edge a body moves into still holds some of the wall that was there. For a
// pixel beside the void: its colour without the wall, and 1; or 0 where there is none in it. The wall's colour is read outside, the
// body's inside. What lies between the two is taken for a mixture and unmixed; what lies aside of them, a blade, hair, glass, has a
// colour of its own and keeps it.
vec4 withoutTheWall(vec2 uv, float coverage) {
    if (UseMask == 0 || coverage >= 1.0) return vec4(0.0);
    ivec2 at = ivec2(floor(uv * MaskSize));
    vec2 outwards = vec2(0.0);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            outwards += marked(at + ivec2(x, y)) * vec2(x, y);
        }
    }
    if (dot(outwards, outwards) < 0.5) return vec4(0.0);
    vec2 away = normalize(outwards) / MaskSize;
    vec2 outside = uv + WALL_AWAY * away;
    vec2 inside = uv - BODY_AWAY * away;
    if (marked(ivec2(floor(outside * MaskSize))) < 0.5 || marked(ivec2(floor(inside * MaskSize))) > 0.5) return vec4(0.0);
    vec3 here = textureLod(Sampler1, uv, 0.0).rgb;
    vec3 body = textureLod(Sampler1, inside, 0.0).rgb;
    vec3 toWall = textureLod(Sampler1, outside, 0.0).rgb - body;
    float apart = length(toWall);
    if (apart < LEAST_APART) return vec4(0.0);
    float share = clamp(dot(here - body, toWall) / (apart * apart), 0.0, 1.0);
    float aside = length(here - body - share * toWall);
    share *= 1.0 - smoothstep(0.25, 0.5, aside / max(share * apart, 1.0e-4));
    return share < 0.02 ? vec4(0.0) : vec4(here - share * toWall, 1.0);
}
