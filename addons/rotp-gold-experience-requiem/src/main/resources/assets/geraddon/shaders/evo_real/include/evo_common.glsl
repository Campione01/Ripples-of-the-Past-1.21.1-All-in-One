// What every pass of the evolution's light knows: the camera (positions from the eye, in blocks), the depths, the light at
// the wound. Colours are linear unless a line says otherwise.

uniform mat4 ViewProj;
uniform mat4 InvViewProj;
uniform vec2 FrameSize;
uniform vec2 DepthExtent;
// blocks and bodies: what hides
uniform sampler2D SceneDepth;
// the same with water, glass and all else one sees through, and the user's own hand
uniform sampler2D FrontDepth;
uniform float SeenThrough;
uniform sampler2D FigureDepth;
uniform vec4 Wound;
uniform float Tick;

const float FAR = 1.0e4;
// A heat from here on is no heat: so much more than this is how strongly the surface shines in its own colour.
const float OWN_LIGHT = 16.0;
const vec3 DEEP = vec3(1.00, 0.52, 0.10);
const vec3 GOLD = vec3(1.00, 0.72, 0.28);
const vec3 IVORY = vec3(1.00, 0.94, 0.78);
const vec3 REC709 = vec3(0.2126, 0.7152, 0.0722);

struct Ray {
    vec3 o;
    vec3 d;
};

Ray rayAt(vec2 uv) {
    vec4 n = InvViewProj * vec4(uv * 2.0 - 1.0, -1.0, 1.0);
    vec4 f = InvViewProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 a = n.xyz / n.w;
    return Ray(a, normalize(f.xyz / f.w - a));
}

// the point a depth holds there; w = 0 for nothing
vec4 pointOf(float raw, vec2 uv) {
    if (raw >= 1.0) {
        return vec4(0.0);
    }
    vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, raw * 2.0 - 1.0, 1.0);
    return vec4(p.xyz / p.w, 1.0);
}

vec4 scenePoint(vec2 uv) {
    return pointOf(texture(SceneDepth, uv * DepthExtent).r, uv);
}

// x: how far away the nearest pane or water stands there; y: how much of what is behind it is still to be seen
vec2 pane(vec2 uv) {
    float raw = texture(FrontDepth, uv * DepthExtent).r;
    // the figure himself is in that depth too when he stands in the world, and he is no pane
    bool figure = raw > texture(FigureDepth, uv).r - 1.0e-6;
    vec4 p = pointOf(raw, uv);
    float z = p.w == 0.0 || figure ? 2.0 * FAR : length(p.xyz);
    // so near is only the hand, and through that one sees nothing
    return vec2(z, z < 0.7 ? 0.0 : SeenThrough);
}

float through(vec2 pane, float z) {
    return z > pane.x + 0.03 ? pane.y : 1.0;
}

vec4 figurePoint(vec2 uv) {
    return pointOf(texture(FigureDepth, uv).r, uv);
}

vec3 seenAt(vec3 p) {
    vec4 c = ViewProj * vec4(p, 1.0);
    return vec3(c.xy / max(c.w, 1.0e-4) * 0.5 + 0.5, c.w);
}

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
            mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}

// evenly spread over a few pixels, so that a blur of a few pixels takes it out
float dither(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

// the colour of something that glows so hot
vec3 glow(float heat) {
    return mix(mix(DEEP, GOLD, smoothstep(0.0, 0.9, heat)), IVORY, smoothstep(0.9, 2.6, heat)) * heat;
}

float maxOf(vec3 c) {
    return max(c.r, max(c.g, c.b));
}

// the soul's own curve (the core's soul_tone.glsl): the brightest gold turns toward ivory instead of clipping
vec3 tone(vec3 c) {
    const float SHOULDER = 0.6;
    float lum = dot(c, REC709);
    float lt = lum < SHOULDER ? lum : SHOULDER + (1.0 - SHOULDER) * (1.0 - exp(-(lum - SHOULDER) / (1.0 - SHOULDER)));
    vec3 c1 = c * (lt / max(lum, 1.0e-6));
    vec3 ivory = IVORY * (lt / dot(IVORY, REC709));
    float mx = maxOf(c1);
    float need = clamp((mx - 1.0) / max(mx - maxOf(ivory), 1.0e-6), 0.0, 1.0);
    float k = max(need, 0.55 * smoothstep(0.8, 1.0, lt));
    return clamp(c1 + (ivory - c1) * k, 0.0, 1.0);
}
