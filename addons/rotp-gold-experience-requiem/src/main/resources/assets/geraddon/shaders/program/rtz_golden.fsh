#version 150
// An ordinary Return to Zero over the finished picture (GerRtzGoldenPostEffect).
// Under a shader pack its gold: a pack does not go by the game's fog, which carries it otherwise. The sky and what is far take
// the colour at the brightness they have, and what is near stays as the pack drew it.
// With and without a pack its beginning (GerRtzGoldenBand): a front of light that runs out from the user's feet. It is a soft
// lamp over the ground: each surface is lit from where the front is at that moment, so the foot of a pillar takes it first,
// then the wall behind, and what is turned away stays dark. A tail goes out behind it, a thin haze lies on the ground, and far
// out it is the haze that stands there afterwards.

// How strong the front's light is, and its haze (0: none, 1: nothing is seen through its middle).
const float BAND_STRENGTH = 1.15;
const float HAZE_STRENGTH = 0.60;
// How far the streaks in the haze part it, 0 to 1.
const float STREAKS = 0.90;

uniform sampler2D DiffuseSampler;
uniform sampler2D WorldDepth;
uniform mat4 InvViewProj;
// The filled part of the depth in pixels: an upscaler draws the world into a corner of it.
uniform vec2 DepthSize;
uniform vec3 Gold;
// Where the game's own golden fog is full.
uniform float FarBlocks;
uniform float Tone;
// The user's feet from the eye, in blocks.
uniform vec3 Feet;
uniform float BandRadius;
uniform float BandLight;
// In ticks since the show began.
uniform float BandAge;
// 1 under a shader pack, where the haze has the brightness of what it covers; the game's fog has its colour by night too.
uniform float OwnBrightness;
// 0 at midnight, 1 at noon.
uniform float Day;

in vec2 texCoord;
out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float TONE_MOST = 0.78;
const vec3 FRONT_LIGHT = vec3(1.0, 0.66, 0.27);
const vec3 TAIL_LIGHT = vec3(1.0, 0.52, 0.15);
const vec3 HAZE_LIGHT = vec3(1.0, 0.78, 0.42);
const float TAIL_SHARE = 0.55;
const float HAZE_HIGH = 0.95;
// No perfect circle: by this share of its radius, inwards and outwards.
const float UNEVEN = 0.05;
// What the game leaves of a surface's colour at midnight; the light falls on the colour itself.
const vec3 MIDNIGHT = vec3(0.15, 0.19, 0.32);
const int LOOKS = 20;

float depthAt(ivec2 pixel) {
    return texelFetch(WorldDepth, clamp(pixel, ivec2(0), ivec2(DepthSize) - 1), 0).r;
}

// From the eye, in the world's directions, in blocks.
vec3 placeOf(vec2 pixel, float depth) {
    vec4 place = InvViewProj * vec4(vec3(pixel / DepthSize, depth) * 2.0 - 1.0, 1.0);
    return place.xyz / place.w;
}

// The gold that is as light as the colour. What does not fit into it makes it paler, not greener.
vec3 inGold(vec3 color) {
    float light = dot(color, LUMA);
    light += 0.22 * light * (1.0 - light);
    vec3 full = Gold / dot(Gold, LUMA) * light;
    float over = max(max(full.r, max(full.g, full.b)), 1.0);
    return clamp(mix(full / over, vec3(1.0, 0.91, 0.66), clamp((over - 1.0) * 1.6, 0.0, 1.0)), 0.0, 1.0);
}

// A dusk that is golden by itself hardly takes any, and what is white with light less.
float takes(vec3 color) {
    float most = max(color.r, max(color.g, color.b));
    float warm = smoothstep(0.05, 0.42, (color.r - color.b) / max(most, 0.02));
    float white = smoothstep(0.93, 1.0, min(color.r, min(color.g, color.b)));
    return (1.0 - 0.88 * warm) * (1.0 - 0.35 * white);
}

float cell(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(cell(i), cell(i + vec2(1.0, 0.0)), f.x), mix(cell(i + vec2(0.0, 1.0)), cell(i + vec2(1.0, 1.0)), f.x), f.y);
}

float frontWide() {
    return 0.8 + 0.32 * BandRadius;
}

// Outwards on the ground from the feet, and how far before the front the place lies: below 0 it has passed.
vec3 fromFront(vec3 fromFeet) {
    float away = length(fromFeet.xz);
    vec2 outwards = fromFeet.xz / max(away, 1.0e-3);
    float bent = noise(outwards * 2.1 + vec2(9.3, 4.1)) - 0.5 + 0.45 * (noise(outwards * 6.3 + vec2(2.7, 8.2)) - 0.5);
    return vec3(outwards, away - BandRadius * (1.0 + 2.0 * UNEVEN * bent));
}

vec3 pixelPlace(ivec2 pixel) {
    return placeOf(vec2(pixel) + 0.5, depthAt(pixel));
}

// Of the two neighbours on each axis the one nearer in place is taken: across an edge the other belongs to something else,
// and the edge would be drawn as a line.
vec3 normalAt(ivec2 pixel, vec3 place) {
    vec3 right = pixelPlace(pixel + ivec2(1, 0)) - place;
    vec3 left = place - pixelPlace(pixel - ivec2(1, 0));
    vec3 above = pixelPlace(pixel + ivec2(0, 1)) - place;
    vec3 below = place - pixelPlace(pixel - ivec2(0, 1));
    vec3 normal = cross(dot(right, right) < dot(left, left) ? right : left, dot(above, above) < dot(below, below) ? above : below);
    normal /= max(length(normal), 1.0e-9);
    return dot(normal, place) > 0.0 ? -normal : normal;
}

// The light on a surface of this colour, before it is held to what a screen can show.
vec3 lightOn(vec3 color, vec3 place, vec3 fromFeet, ivec2 pixel) {
    vec3 front = fromFront(fromFeet);
    float ahead = front.z;
    float wide = frontWide();
    float high = 0.6 + 0.07 * BandRadius;
    // The lamp is over the ground where the front is; below the feet it reaches two blocks down unweakened.
    float off = fromFeet.y > high ? fromFeet.y - high : min(fromFeet.y + 2.0, 0.0);
    float side = (ahead > 0.0 ? 1.35 * ahead : ahead) / wide;
    float up = off / (0.8 + 0.06 * BandRadius);
    float falls = pow(1.0 + side * side + up * up, -1.5);
    float back = min(ahead, 0.0);
    float stays = (1.0 - exp(back / wide)) * exp(back / (0.45 * BandRadius + 1.2)) * exp(-abs(fromFeet.y) / (0.9 + 0.04 * BandRadius));
    if (falls + stays < 0.004) {
        return vec3(0.0);
    }
    vec3 normal = normalAt(pixel, place);
    vec3 lamp = vec3(-front.x * ahead, high - fromFeet.y, -front.y * ahead);
    float faces = clamp(dot(normal, lamp) / max(length(lamp), 1.0e-3) * 0.8 + 0.2, 0.0, 1.0);
    float ground = max(normal.y, 0.0);
    // Right under it the ground is lit from every side of the front, not from one point.
    faces = max(faces, ground * exp(-(ahead / wide) * (ahead / wide)));
    float patches = 0.45 + 0.75 * noise(fromFeet.xz * 0.33 + vec2(3.3, 1.9)) + 0.35 * noise(fromFeet.xz * 1.1 + vec2(8.3, 5.9));
    vec3 own = clamp(color / mix(MIDNIGHT, vec3(1.0), Day), 0.0, 1.0);
    // Strong warm light takes the green out of grass.
    own = mix(own, vec3(dot(own, LUMA)), 0.60);
    return own * patches * (FRONT_LIGHT * falls * faces + TAIL_LIGHT * TAIL_SHARE * stays * (0.35 + 0.65 * ground));
}

// How much of the front's haze lies before what stands at the end of the ray: 0 to 1.
float hazeBefore(vec3 ray, float end) {
    float wide = frontWide();
    float high = HAZE_HIGH + 0.022 * BandRadius;
    float outer = BandRadius * (1.0 + UNEVEN) + 1.2 * wide;
    vec3 eye = -Feet;
    float a = max(dot(ray.xz, ray.xz), 1.0e-5);
    float b = dot(eye.xz, ray.xz);
    float root = b * b - a * (dot(eye.xz, eye.xz) - outer * outer);
    if (root <= 0.0) {
        return 0.0;
    }
    root = sqrt(root);
    float from = max((-b - root) / a, 0.0);
    float to = min((-b + root) / a, end);
    if (abs(ray.y) > 1.0e-4) {
        vec2 levels = (vec2(4.5, -9.0) * high - eye.y) / ray.y;
        from = max(from, min(levels.x, levels.y));
        to = min(to, max(levels.x, levels.y));
    }
    if (to <= from) {
        return 0.0;
    }
    float stride = (to - from) / float(LOOKS);
    // The looks begin a little apart from pixel to pixel: no rings.
    float start = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    float sum = 0.0;
    for (int i = 0; i < LOOKS; i++) {
        float away = from + (float(i) + start) * stride;
        vec3 at = eye + ray * away;
        vec3 front = fromFront(at);
        float before = front.z / (0.55 * wide);
        float back = min(front.z, 0.0) / (0.8 * wide);
        float glow = front.z > 0.0
            ? exp(-before * before)
            : 0.45 * exp(front.z / (0.42 * BandRadius + 0.8)) + 0.55 * exp(-back * back);
        glow *= exp(at.y > 0.0 ? -at.y / high : at.y / (3.0 * high));
        if (glow < 0.004) {
            continue;
        }
        // Along the way outwards the streaks hardly change; they stream out with the front.
        float along = length(at.xz);
        float fine = 0.65 * noise(front.xy * 10.0 + vec2(0.21, -0.17) * along + 0.6 * at.y + 40.0 - 0.10 * BandAge)
            + 0.35 * noise(front.xy * 27.0 + vec2(-0.38, 0.33) * along + 1.3 * at.y + 90.0 - 0.16 * BandAge);
        sum += glow * (1.0 - STREAKS + 2.0 * STREAKS * fine);
    }
    return 1.0 - exp(-sum * stride / (1.1 * wide));
}

// What does not fit gets paler instead of being cut channel by channel.
vec3 held(vec3 color) {
    float most = max(max(color.r, max(color.g, color.b)), 1.0e-4);
    float fits = most <= 0.75 ? most : 0.75 + 0.25 * (1.0 - exp(-(most - 0.75) / 0.25));
    return mix(color * (fits / most), vec3(1.0, 0.94, 0.80) * fits, clamp((most - 1.0) * 0.35, 0.0, 0.5));
}

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    vec2 pixel = texCoord * DepthSize;
    float depth = depthAt(ivec2(pixel));
    bool sky = depth >= 1.0;
    vec3 place = placeOf(pixel, depth);
    vec3 ray = normalize(place);

    // Over the horizon as the golden fog stands there without a pack: full up to 8 degrees, a fifth of it at 20.
    float height = degrees(asin(clamp(ray.y, -1.0, 1.0)));
    float share = sky ? exp(-0.135 * max(height - 8.0, 0.0)) : clamp(length(place) / FarBlocks, 0.0, 1.0);
    color = mix(color, inGold(color), TONE_MOST * Tone * share * takes(color));

    if (BandLight > 0.0) {
        float near = BandLight * (1.0 - smoothstep(16.0, 60.0, BandRadius));
        vec3 lit = color;
        if (!sky && near > 0.0) {
            lit += BAND_STRENGTH * near * mix(0.55, 1.0, Day) * lightOn(color, place, place - Feet, ivec2(pixel));
        }
        float haze = hazeBefore(ray, sky ? 1.0e4 : length(place));
        // A part of it is light added, the rest veils what lies behind, as a real haze does.
        float veil = HAZE_STRENGTH * haze * near;
        lit = mix(lit, HAZE_LIGHT * mix(0.45, 0.95, Day), 0.75 * veil) + HAZE_LIGHT * (0.22 * veil * mix(0.6, 1.0, Day));
        // The picture's own bright places stay as they are: only what has come to them is held.
        color = clamp(color + held(lit) - held(color), 0.0, 1.0);
        color = mix(color, mix(Gold * mix(0.8, 1.0, Day), inGold(color), OwnBrightness), 0.45 * haze * (BandLight - near));
    }

    fragColor = vec4(color, 1.0);
}
