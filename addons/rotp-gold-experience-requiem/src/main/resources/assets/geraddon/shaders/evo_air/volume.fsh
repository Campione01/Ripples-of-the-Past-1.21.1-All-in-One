#version 330 core

// At a part of the frame's size: the thin blue-green mist that lies on the ground about them, and the few light bands of
// golden cloud beside and behind the two in the air. Both are marched up to the first surface, so they end where the ground,
// a wall or a leg begins. Colours are as shown and multiplied by the alpha; the second output is how far the march went.

#include "../../evo_real/include/evo_common.glsl"

const int MOST = 5;

uniform sampler2D Lightmap;
uniform vec2 LightAt;
// the world's still point from the eye: what is carved by noise is carved there and does not follow anybody
uniform vec3 Origin;
// the mist: its middle on the ground from the eye; how strong it is
uniform vec3 Middle;
uniform float Mist;
// the ground's height by place, from the eye; its lowest corner and how many blocks it spans
uniform sampler2D Ground;
uniform vec3 GroundAt;
// the clouds: for each its middle and half its length, then its direction (x, z), its strength and a number of its own
uniform int Bands;
uniform vec4 Band[MOST * 2];
// the middle of the two from the eye: nothing golden comes before them
uniform vec3 Two;
// which way the eye looks, and 1 when it is the eye of one of the two
uniform vec3 Ahead;
uniform float OwnEyes;

in vec2 uv;
layout(location = 0) out vec4 outColour;
layout(location = 1) out float outStop;

const vec3 AZURE = vec3(0.78, 0.97, 1.00);
const vec3 AZURE_DEEP = vec3(0.33, 0.62, 0.70);
// brighter than white by day: so thin a gold before a blue sky is grey otherwise
const vec3 CLOUD = vec3(1.30, 1.06, 0.48);
const vec3 CLOUD_DEEP = vec3(1.12, 0.76, 0.28);
const float MIST_MOST = 0.28;
const float CLOUD_MOST = 0.27;
const float MIST_TOP = 1.05;
const float MIST_REACH = 4.5;
const int MIST_STEPS = 18;
const int CLOUD_STEPS = 9;

float ground(vec2 xz) {
    return texture(Ground, (xz - GroundAt.xy) / GroundAt.z).r;
}

// how thick the mist is at a place, and in y how high it lies there in its own fold, 0 to 1
vec2 mistAt(vec3 p) {
    vec2 across = p.xz - Middle.xz;
    float r = length(across);
    float over = p.y - ground(p.xz);
    if (r > MIST_REACH + 0.6 || over > MIST_TOP || over < -0.25) {
        return vec2(0.0);
    }
    // it turns slowly about where it began, and its own eddies draw it out into flowing strips
    float turn = Tick * 0.0042;
    vec2 a = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * (p.xz - Origin.xz);
    vec3 q = vec3(a.x, over * 1.5, a.y);
    float eddy = noise(q * 0.55 + vec3(0.0, Tick * 0.007, 4.0)) * 6.2831853;
    q.xz += vec2(cos(eddy), sin(eddy)) * 0.55;
    float big = noise(vec3(q.x * 0.72, Tick * 0.010, q.z * 0.72) + 11.0);
    // drawn out along the way round them, so that it streams and does not stand in lumps
    vec2 out_ = across / max(r, 0.25);
    vec2 round_ = vec2(-out_.y, out_.x);
    vec2 along = vec2(dot(q.xz, vec2(0.8, 0.6)), dot(q.xz, vec2(-0.6, 0.8)));
    vec3 k = vec3(along.x * 0.95, q.y, along.y * 2.3);
    k.xz += round_ * 0.5;
    float folds = noise(k * vec3(1.15, 1.6, 1.15) + vec3(Tick * 0.011, -Tick * 0.010, 0.0));
    float fine = noise(k * vec3(2.9, 3.6, 2.9) + vec3(Tick * 0.020, -Tick * 0.018, 6.0));
    float finest = noise(k * vec3(6.4, 7.0, 6.4) + vec3(Tick * 0.030, 0.0, 2.0));
    float cloth = folds * 0.52 + fine * 0.30 + finest * 0.18;
    float top = 0.20 + (MIST_TOP - 0.24) * smoothstep(0.15, 0.85, big) * (0.30 + 0.90 * folds);
    float lies = smoothstep(top, top * 0.45, over) * smoothstep(-0.25, 0.05, over);
    // it has no edge: outwards it gets thinner and tears, each fold at a place of its own
    float outwards = clamp((r + (big - 0.5) * 3.2 + (folds - 0.5) * 1.5) / MIST_REACH, 0.0, 1.0);
    float ends = (1.0 - smoothstep(0.24, 1.0, outwards)) * (1.0 - smoothstep(MIST_REACH - 0.5, MIST_REACH + 0.6, r));
    // fine lines of flow in it, along the way it streams
    float flow = 1.0 - abs(2.0 * noise(vec3(k.x * 0.9 - Tick * 0.016, k.y * 1.4, k.z * 3.4 + folds * 1.8) + 21.0) - 1.0);
    float torn = 0.41 + 0.12 * smoothstep(0.35, 1.0, outwards);
    float cloths = smoothstep(torn, torn + 0.29, cloth + (big - 0.5) * 0.24) * (0.78 + 0.34 * flow * flow);
    return vec2(lies * ends * cloths, clamp(over / top, 0.0, 1.0));
}

vec4 mist(Ray ray, float stop, vec2 before, float jitter, vec3 day) {
    // the flat round space it lies in
    float low = Middle.y - 1.6;
    float high = Middle.y + MIST_TOP + 0.4;
    float a = (low - ray.o.y) / ray.d.y;
    float b = (high - ray.o.y) / ray.d.y;
    float near = max(min(a, b), 0.0);
    float far = min(max(a, b), stop);
    vec2 o = -Middle.xz;
    float dd = dot(ray.d.xz, ray.d.xz);
    float k = dot(o, ray.d.xz) / max(dd, 1.0e-6);
    float h = k * k - (dot(o, o) - (MIST_REACH + 0.6) * (MIST_REACH + 0.6)) / max(dd, 1.0e-6);
    if (h <= 0.0) {
        return vec4(0.0);
    }
    h = sqrt(h);
    near = max(near, -k - h);
    far = min(far, -k + h);
    if (far <= near) {
        return vec4(0.0);
    }
    float each = (far - near) / float(MIST_STEPS);
    vec3 light = vec3(0.0);
    float cover = 0.0;
    float clear = 1.0;
    for (int i = 0; i < MIST_STEPS; i++) {
        float t = near + each * (float(i) + jitter);
        vec3 p = ray.d * t;
        vec2 here = mistAt(p);
        // never right before the eye
        here.x *= smoothstep(0.7, 2.3, t);
        if (here.x <= 0.004) {
            continue;
        }
        // a fold is dark where there is more of it above it, towards the light
        float shade = clamp(here.x - mistAt(p + vec3(0.12, 0.16, -0.14)).x, -0.5, 0.5);
        vec3 c = mix(AZURE_DEEP, AZURE, clamp(0.42 + here.y * 0.40 + shade * 1.3, 0.0, 1.0)) * (0.10 + 0.90 * day);
        vec3 to = Wound.xyz - p;
        c += GOLD * Wound.w * 0.12 / (dot(to, to) + 0.55);
        // water before it takes its share of the light, not of how thick the mist is
        float taken = 1.0 - exp(-here.x * each * 4.2);
        float seen = taken * clear * through(before, t);
        light += c * seen;
        cover += seen;
        clear *= 1.0 - taken;
    }
    return vec4(light, cover) * MIST_MOST * Mist;
}

vec4 cloud(int i, Ray ray, float stop, vec2 before, float jitter, vec3 day) {
    vec4 at = Band[i * 2];
    vec4 way = Band[i * 2 + 1];
    if (way.z <= 0.0) {
        return vec4(0.0);
    }
    // the band's own space: along it, up, across it, one at its ends
    vec3 size = vec3(at.w, 0.40, 0.60);
    vec3 o = ray.o - at.xyz;
    vec3 e = vec3(o.x * way.x + o.z * way.y, o.y, -o.x * way.y + o.z * way.x) / size;
    vec3 f = vec3(ray.d.x * way.x + ray.d.z * way.y, ray.d.y, -ray.d.x * way.y + ray.d.z * way.x) / size;
    float ff = dot(f, f);
    float k = dot(e, f) / ff;
    float h = k * k - (dot(e, e) - 1.0) / ff;
    if (h <= 0.0) {
        return vec4(0.0);
    }
    h = sqrt(h);
    float near = max(-k - h, 0.0);
    float far = min(-k + h, stop);
    if (far <= near) {
        return vec4(0.0);
    }
    vec3 to = normalize(Two);
    // from so far behind it on it shows before what is there, and whole from the second on: before the ground they stand over
    // sooner than before what rises from it, slopes, trees and walls, where it would look painted on them
    float level = 1.0 - smoothstep(0.3, 2.5, ray.d.y * stop - ground(Two.xz));
    vec2 behind = mix(vec2(110.0, 260.0), vec2(35.0, 110.0), level);
    float each = (far - near) / float(CLOUD_STEPS);
    vec3 light = vec3(0.0);
    float cover = 0.0;
    float clear = 1.0;
    for (int s = 0; s < CLOUD_STEPS; s++) {
        float t = near + each * (float(s) + jitter);
        vec3 p = ray.d * t;
        vec3 q = e + f * t;
        // it lies in a long bow, thick in some places, drawn out into threads in others
        float s0 = q.x * at.w;
        float bow = (noise(vec3(s0 * 0.75 + way.w, 1.5, Tick * 0.004)) - 0.5) * 1.1;
        float thick = mix(0.45, 1.0, noise(vec3(s0 * 1.3 + way.w * 1.7, 8.5, 0.0)));
        vec3 r = vec3(q.x, (q.y - bow) / thick, q.z / thick);
        float hull = 1.0 - dot(r, r);
        vec3 w = vec3(s0 * 0.46 - Tick * 0.0045, (q.y - bow) * 1.05, q.z * 0.9) + way.w;
        float eddy = noise(w * vec3(1.1, 1.3, 1.2) + 3.0) - 0.5;
        w += vec3(eddy * 0.7, eddy * 0.9, 0.0);
        float folds = noise(w * vec3(1.6, 2.3, 1.9) + vec3(0.0, 0.0, Tick * 0.006));
        float fine = noise(w * vec3(3.1, 5.6, 4.6) + vec3(Tick * 0.010, 0.0, 5.0));
        float finest = noise(w * vec3(6.3, 12.0, 9.0) + vec3(Tick * 0.013, 0.0, 9.0));
        float cloth = folds * 0.56 + fine * 0.29 + finest * 0.15;
        float d = smoothstep(0.0, 0.72, hull * 0.55 + cloth * 3.3 - 1.80) * smoothstep(-0.30, 0.40, hull) * smoothstep(1.0, 0.60, dot(q, q));
        // both ends are drawn out to nothing
        d *= 1.0 - smoothstep(0.22, 0.96, abs(q.x) + eddy * 0.25);
        d *= smoothstep(1.6, 4.2, t) * mix(1.0, smoothstep(0.90, 0.72, dot(normalize(p), Ahead)), OwnEyes);
        // no part of it comes between the eye and the two
        d *= smoothstep(-0.4, 0.8, dot(p - Two, to) + max(length(cross(p, to)) - 1.5, 0.0) * 0.9);
        // it hangs in the air, not on the ground
        d *= smoothstep(0.8, 1.4, p.y - ground(p.xz)) * smoothstep(behind.x, behind.y, stop - t);
        if (d <= 0.004) {
            continue;
        }
        // light from above and, inside a fold, less of it
        float lit = clamp(0.46 + (q.y - bow) * 0.75 + (0.5 - cloth) * 1.1 + eddy * 0.4, 0.0, 1.0);
        vec3 c = mix(CLOUD_DEEP, CLOUD, lit) * (0.22 + 0.78 * day);
        // before a blue sky a little warmer
        c *= mix(vec3(1.0), vec3(1.05, 0.99, 0.80), smoothstep(0.5, 0.9, dot(day, REC709)));
        // seen along its length it is no thicker than from the side
        float taken = 1.0 - exp(-d * each * 8.5 * min(1.0, 1.2 / (far - near)));
        float seen = taken * clear * through(before, t);
        light += c * seen;
        cover += seen;
        clear *= 1.0 - taken;
    }
    return vec4(light, cover) * CLOUD_MOST * way.z;
}

void main() {
    Ray ray = rayAt(uv);
    ray.o = vec3(0.0);
    vec4 figure = figurePoint(uv);
    vec4 scene = scenePoint(uv);
    float stop = min(figure.w == 0.0 ? FAR : length(figure.xyz), scene.w == 0.0 ? FAR : length(scene.xyz));
    vec2 before = pane(uv);
    float jitter = dither(gl_FragCoord.xy);
    vec3 day = texture(Lightmap, LightAt).rgb;
    vec4 sum = vec4(0.0);
    if (Mist > 0.0) {
        sum = mist(ray, stop, before, jitter, day);
    }
    for (int i = 0; i < Bands; i++) {
        vec4 c = cloud(i, ray, stop, before, jitter, day);
        sum = c + sum * (1.0 - c.a);
    }
    outColour = sum;
    outStop = min(stop, 1000.0);
}
