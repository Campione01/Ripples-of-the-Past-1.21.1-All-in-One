#version 330 core
// The merged climb's ring of light (ADDENDUM-62 B.3): the sun's and the moon's runs, kept by the eye as arcs along their
// path, closing into one ring as the climb nears its end; a bright core of many fine parallel runs in a warm glow and a
// thin haze, fading towards the horizon through more air. Added as light over the sky; under a shader pack only where
// its mask says the sky shows.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 InvViewProj;
uniform float PixelAngle;
uniform vec2 MaskSize;
uniform int UseMask;
uniform int UseBackdrop;
uniform int MarkerA;
uniform int MarkerB;
uniform vec3 PathE1;
uniform vec3 PathE2;
uniform float SunAngle;
uniform float RingDegrees;
uniform float Whole;
uniform float Strength;
uniform float Seconds;

in vec2 texCoord;
out vec4 fragColor;

#define saturate(x) clamp(x, 0.0, 1.0)
#define PI 3.14159265
#define TAU 6.28318531

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

// How much of this display pixel is sky: the mask eroded by one pixel, so that an edge the upscaler moved never lights
// a hill or a creature.
float coverage(vec2 uv) {
    if (UseMask == 0) return 1.0;
    ivec2 last = ivec2(MaskSize) - 1;
    vec2 p = uv * MaskSize - 0.5;
    ivec2 c = ivec2(floor(p));
    vec2 f = p - floor(p);
    float m[16];
    for (int j = 0; j < 4; j++) {
        for (int i = 0; i < 4; i++) {
            m[i + j * 4] = isMarked(texelFetch(Sampler0, clamp(c + ivec2(i - 1, j - 1), ivec2(0), last), 0).r) ? 1.0 : 0.0;
        }
    }
    float e00 = min(min(min(m[0], m[1]), min(m[2], m[4])), min(min(m[5], m[6]), min(min(m[8], m[9]), m[10])));
    float e10 = min(min(min(m[1], m[2]), min(m[3], m[5])), min(min(m[6], m[7]), min(min(m[9], m[10]), m[11])));
    float e01 = min(min(min(m[4], m[5]), min(m[6], m[8])), min(min(m[9], m[10]), min(min(m[12], m[13]), m[14])));
    float e11 = min(min(min(m[5], m[6]), min(m[7], m[9])), min(min(m[10], m[11]), min(min(m[13], m[14]), m[15])));
    return mix(mix(e00, e10, f.x), mix(e01, e11, f.x), f.y);
}

// Under a shader pack its clouds are sky pixels too, so the mask cannot put the ring behind them: where the picture the
// ring goes onto (Sampler1) is pale and grey rather than the sky's colour, and not dark, it is taken for cloud and the
// ring mostly goes. The sun's own glare is pale as well and keeps the ring.
float behindCloud(vec2 uv, vec3 d, vec3 sunDir) {
    if (UseBackdrop == 0) return 0.0;
    vec3 c = texture(Sampler1, uv).rgb;
    float hi = max(c.r, max(c.g, c.b));
    float lo = min(c.r, min(c.g, c.b));
    float grey = 1.0 - smoothstep(0.10, 0.30, (hi - lo) / max(hi, 1.0e-4));
    float lit = smoothstep(0.05, 0.16, hi);
    float glare = 1.0 - smoothstep(0.12, 0.25, acos(clamp(dot(d, sunDir), -1.0, 1.0)));
    return grey * lit * (1.0 - glare);
}
float hash1(float n) {
    uint v = uint(int(floor(n)) + 65536) * 1664525u + 1013904223u;
    v ^= v >> 16u;
    v *= 2246822519u;
    v ^= v >> 13u;
    return float(v) * (1.0 / 4294967296.0);
}

float noise1(float x) {
    float i = floor(x);
    float f = x - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(hash1(i), hash1(i + 1.0), f);
}

// The light along the path at {@code behind} radians behind its body, over an arc of {@code span}: a comet's tail
// while the arcs are short, one even ring once they close.
float alongPath(float behind, float span, float whole) {
    if (behind > span) return 0.0;
    float t = behind / max(span, 1.0e-4);
    float comet = (1.0 - t) * (1.0 - t);
    float tailEnd = span >= TAU - 1.0e-3 ? 1.0 : 1.0 - smoothstep(span * 0.8, span, behind);
    float even = (0.78 + 0.22 * exp(-behind * 2.0)) * tailEnd;
    return mix(comet, even, whole);
}

void main() {
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    vec3 e1 = normalize(PathE1);
    vec3 e2 = normalize(PathE2);
    vec3 n = normalize(cross(e1, e2));
    float off = asin(clamp(dot(d, n), -1.0, 1.0));
    if (abs(off) > 0.42 || d.y < -0.03) discard;

    // the bodies' angle on the path, the sun's at SunAngle and the moon's half a turn on
    float along = atan(dot(d, e1), dot(d, e2));
    float span = radians(clamp(RingDegrees, 0.0, 360.0));
    float sunBehind = mod(SunAngle - along, TAU);
    float moonBehind = mod(SunAngle + PI - along, TAU);
    // just ahead of each body its arc fades in over a short way, so the band does not start with a hard edge
    float sunAhead = mod(SunAngle - along + PI, TAU) - PI;
    float moonAhead = mod(SunAngle + PI - along + PI, TAU) - PI;
    float lead = alongPath(0.0, span, Whole);
    float sun = max(alongPath(sunBehind, span, Whole), sunAhead < 0.0 ? lead * exp(-pow(sunAhead / 0.03, 2.0)) : 0.0);
    float moon = max(alongPath(moonBehind, span, Whole), moonAhead < 0.0 ? lead * exp(-pow(moonAhead / 0.03, 2.0)) : 0.0);
    // the head: a soft bloom on either side of the body, where the arc meets it
    float sunHead = exp(-pow(min(sunBehind, TAU - sunBehind) / 0.08, 2.0));
    float moonHead = exp(-pow(min(moonBehind, TAU - moonBehind) / 0.08, 2.0));

    // across the path: a white-hot core, a golden glow and a wider amber one, a thin haze; the glows are many fine
    // runs side by side
    float coreWidth = max(0.006, PixelAngle * 1.3);
    float core = exp(-0.5 * pow(off / coreWidth, 2.0));
    float glow = exp(-0.5 * pow(off / 0.035, 2.0));
    float wide = exp(-0.5 * pow(off / 0.09, 2.0));
    float haze = exp(-abs(off) / 0.18);
    float runs = 0.55 + 0.45 * noise1(off / 0.0035 + 41.0) * (0.7 + 0.3 * noise1(off / 0.0012 - 7.0));
    float drift = 0.88 + 0.12 * noise1(sunBehind * 9.0 + off * 140.0 - Seconds * 1.7);

    vec3 sunCore = vec3(1.0, 0.93, 0.78);
    vec3 sunGlow = vec3(1.0, 0.72, 0.36);
    vec3 sunWide = vec3(1.0, 0.55, 0.24);
    vec3 sunHaze = vec3(1.0, 0.60, 0.30);
    vec3 moonTint = vec3(0.62, 0.70, 0.86);
    float across = core * 2.0 + (glow * 0.9 + wide * 0.25) * runs + haze * 0.06;
    vec3 sunLight = sunCore * core * 2.0 + (sunGlow * glow * 0.9 + sunWide * wide * 0.25) * runs + sunHaze * haze * 0.06;
    vec3 light = sun * sunLight * drift
            + sunHead * (sunCore * core * 1.4 + sunGlow * glow * 0.6 + sunWide * wide * 0.3)
            + 0.32 * moonTint * (moon * across + moonHead * (core * 1.2 + glow * 0.5));

    // more air towards the horizon: dimmer and redder, nothing below it
    float air = smoothstep(-0.02, 0.10, d.y);
    vec3 reddened = mix(vec3(1.0, 0.55, 0.32), vec3(1.0), smoothstep(0.0, 0.28, d.y));
    light *= Strength * air * reddened;
    vec3 sunDir = normalize(e1 * sin(SunAngle) + e2 * cos(SunAngle));
    light *= 1.0 - 0.85 * behindCloud(texCoord, d, sunDir);
    if (max(light.r, max(light.g, light.b)) < 1.0 / 512.0) discard;
    float cover = coverage(texCoord);
    if (cover <= 0.0) discard;
    fragColor = vec4((1.0 - exp(-light)) * cover, 1.0);
}
