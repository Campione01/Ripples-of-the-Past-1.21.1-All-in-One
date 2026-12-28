#version 330 core
// What the trail of a racing sun has to know of a shader pack's finished picture (PFB-17, SunLook), a row for each height above the horizon.
// Left: the one colour the pack gives its own sun at the height it stands at, noted while that sun still goes round: the light close around
// the disc, for the disc itself is mostly mere white, and how bright that white is. Its glare, halo and bloom are not noted, for they
// belong to the pack's camera and not to its sun.
// Middle: how much more blue than red the open sky is now, wherever it is seen: with it CelestialSmear tells the sky from the clouds.
// Right, in the lowest row: how far the pack's sun stands in clouds now.
// A new look goes into the older ones by a share, and the colours are kept times their share.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ViewProj;
uniform mat4 InvViewProj;
uniform vec2 MaskSize;
uniform int MarkerA;
uniform int MarkerB;
uniform int Looks;       // whether the pack's sun is to be noted now
uniform vec3 SunAt;
uniform float Height;
uniform float Rows;

in vec2 texCoord;
out vec4 fragColor;

#define TAU 6.28318531
#define DIRECTIONS 12
#define CLOSE 0.022
#define SUN_SHARE 0.12
#define SKY_SHARE 0.30

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

bool isSky(vec3 d, out vec3 picture) {
    vec4 at = ViewProj * vec4(d, 1.0);
    if (d.y <= 0.0 || at.w <= 0.0) return false;
    vec2 uv = at.xy / at.w * 0.5 + 0.5;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThanEqual(uv, vec2(1.0)))) return false;
    picture = textureLod(Sampler1, uv, 0.0).rgb;
    return isMarked(texelFetch(Sampler0, ivec2(uv * MaskSize), 0).r);
}

float brightest(vec3 c) {
    return max(c.r, max(c.g, c.b));
}

// celestial_smear.fsh, blueNearSun
float blueNearSun(vec3 d) {
    return 1.0 - 0.92 * exp(-acos(clamp(dot(d, SunAt), -1.0, 1.0)) / 0.42);
}

vec4 sunColour() {
    float off = (texCoord.y - Height) * Rows / 1.5;
    if (Looks == 0 || abs(off) > 2.0) discard;
    vec3 middle;
    if (!isSky(SunAt, middle)) discard;
    float white = brightest(middle);
    vec3 a = normalize(cross(SunAt, abs(SunAt.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    vec3 b = cross(SunAt, a);
    vec3 sum = vec3(0.0);
    for (int i = 0; i < DIRECTIONS; i++) {
        float t = float(i) * TAU / float(DIRECTIONS);
        vec3 there;
        // a hill or a hand close by: not now
        if (!isSky(cos(CLOSE) * SunAt + sin(CLOSE) * (cos(t) * a + sin(t) * b), there)) discard;
        sum += there;
    }
    // behind a cloud it is no brighter than what is around it, and dark or grey
    if (white < 0.75 || white < brightest(sum) / float(DIRECTIONS) + 0.02 && white < 0.95) discard;
    vec3 colour = sum / max(brightest(sum), 1.0e-3);
    // the blue sky shows through the light close by; a sun is never bluer than white
    colour.gb = min(colour.gb, vec2(colour.r));
    colour /= max(brightest(colour), 1.0e-3);
    return vec4(colour * white, SUN_SHARE * exp(-off * off));
}

// The bluest there is at about a height is open sky; three places of all the picture's, for one may be a star or a scrap of anything.
// For three heights at once: the loop is what the pass takes its time for, however few its pixels are.
vec3 openSky(vec3 ups) {
    vec3 wide = 0.08 + 0.30 * ups;
    const float NONE = -1.0;
    vec3 first = vec3(NONE);
    vec3 second = vec3(NONE);
    vec3 third = vec3(NONE);
    for (int i = 0; i < 126; i++) {
        vec2 uv = (vec2(i % 14, i / 14) + 0.5) / vec2(14.0, 9.0);
        vec4 far = InvViewProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
        vec3 d = normalize(far.xyz / far.w);
        float depth = texelFetch(Sampler0, ivec2(uv * MaskSize), 0).r;
        vec3 c = textureLod(Sampler1, uv, 0.0).rgb;
        if (d.y > 0.0 && isMarked(depth)) {
            vec3 off = (d.y - ups) / wide;
            // the evening's haze is more red than blue, and what is higher up counts the less for it
            vec3 blue = max(c.b - c.r > 0.0 ? (c.b - c.r) / max(blueNearSun(d), 0.4) : c.b - c.r, -0.6) - 0.25 * min(off * off, 1.5);
            third = max(third, min(second, blue));
            second = max(second, min(first, blue));
            first = max(first, blue);
        }
    }
    // no sky in the picture: what was seen last stands
    if (third.x == NONE) discard;
    return (first + second + third) / 3.0;
}

// How far the pack's sun stands in clouds, by twenty places round it, each held against the open sky at about its height.
float sunBehindCloud() {
    vec3 a = normalize(cross(SunAt, abs(SunAt.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    vec3 b = cross(SunAt, a);
    vec3 heights = vec3(max(SunAt.y - 0.30, 0.02), max(SunAt.y, 0.05), min(max(SunAt.y, 0.05) + 0.30, 1.0));
    vec3 opens = openSky(heights);
    float cloud = 0.0;
    float found = 0.0;
    for (int i = 0; i < 20; i++) {
        float t = float(i) * TAU / 10.0;
        float r = i < 10 ? 0.20 : 0.32;
        vec3 d = cos(r) * SunAt + sin(r) * (cos(t) * a + sin(t) * b);
        vec3 there;
        if (isSky(d, there)) {
            float open = d.y < heights.y ? mix(opens.x, opens.y, clamp((d.y - heights.x) / (heights.y - heights.x), 0.0, 1.0))
                    : mix(opens.y, opens.z, clamp((d.y - heights.y) / max(heights.z - heights.y, 1.0e-3), 0.0, 1.0));
            open *= blueNearSun(d);
            cloud += smoothstep(0.30, 0.95, (open - there.b + there.r) / max(open, 0.12));
            found += 1.0;
        }
    }
    if (found == 0.0) discard;
    return smoothstep(0.15, 0.60, cloud / found);
}

void main() {
    if (texCoord.x < 1.0 / 3.0) {
        fragColor = sunColour();
    }
    else if (texCoord.x < 2.0 / 3.0) {
        fragColor = vec4(vec3(clamp(0.5 + 0.5 * openSky(vec3(sin(texCoord.y * TAU / 4.0))).x, 0.0, 1.0)), SKY_SHARE);
    }
    else {
        // one value for all the picture, in the lowest row
        if (texCoord.y * Rows > 1.0) discard;
        fragColor = vec4(vec3(sunBehindCloud()), SKY_SHARE);
    }
}
