#version 330 core
// The realm of The World Over Heaven: the sky above the floor plane and the star ocean below it, one function of the
// view ray, the camera and time (REALM-FX.md 4.3). With no shaders it is drawn as the sky; on a shader pack it is
// painted over the pack's final image where the void shell shows. The STATIC section (shaders/include/heaven_static.glsl,
// shared with the rifts' heaven_rift) is what a pack that declared the realm could draw itself (ITRP-HANDOFF.md);
// OVERLAY holds what only the mod knows (session, bodies, ripples).
// Reference: realm/tools/realm_bg.py (the same formulas in numpy).

uniform mat4 InvViewProj;
uniform vec3 CameraRel;     // camera position relative to the integer origin of the realm's marks
uniform float FloorY;       // the floor's top, relative to the same origin
uniform float Time;         // seconds
uniform int UseMask;        // 1: paint only where the shell's marker depth is in Sampler0
uniform int GlassMode;      // 1: the glass over what lies under the floor (Sampler0 the scene's depth)
uniform int MarkerA;       // the depth bits of the shell, and of its read-back
uniform int MarkerB;
uniform vec2 MaskSize;
uniform vec3 Arena;         // x, z, radius (radius 0: no arena)
uniform vec4 Clock;         // throne ring x, z, remaining share, alpha (alpha 0: none)
uniform vec4 Warn;          // overtime 0..1, drain pulse 0..1, drain phase 0..1, early gather 0..1
uniform vec4 Ending;        // collapse light 0..1, dome radius, 0, 0
uniform vec3 DomeCenter;    // relative to the origin
uniform vec3 Counts;        // ripples, bodies, streaks in Sampler4
uniform vec4 Sky55;         // the sky additions: style (1 realistic), meteors, bolts, evolved (ADDENDUM-55, -59)
uniform vec2 Sky55More;     // debris pieces packed (those that can show), of which the ring's

uniform sampler2D Sampler0; // the shell mask (depth before the move), general route only
uniform sampler2D Sampler1; // sky_cube.png
uniform sampler2D Sampler2; // galaxy.png
uniform sampler2D Sampler3; // galaxy_wash.png
uniform sampler2D Sampler4; // 64 x 1 RGBA32F: ripples 0..23, bodies 24..39, streaks 40..43, streak alpha 44..47
uniform sampler2D Sampler5; // the vanilla sun (the environment rules' day veil)
uniform sampler2D Sampler6; // the vanilla moon phases

// the environment rules in the realm (ADDENDUM-52 section 3; EnvHeaven): weather greys the star ocean, a time other
// than midnight lays that time's vanilla sky over it
uniform vec4 EnvWeather;    // rain, thunder, flash, day amount (0: no veil)
uniform vec3 EnvSky;        // the vanilla sky colour at the rule's time (plains)
uniform vec3 EnvFog;        // its fog colour toward the camera's look
uniform vec4 EnvSunrise;    // the sunrise fan's rgba (a 0: none)
uniform vec3 EnvFanX;       // the fan's frame (columns)
uniform vec3 EnvFanY;
uniform vec3 EnvFanZ;
uniform vec3 EnvSunN;       // the sun's quad: its normal and axes (the moon's normal is -EnvSunN)
uniform vec3 EnvSunX;
uniform vec3 EnvSunZ;
uniform vec2 EnvMoon;       // the moon phase's corner in moon_phases.png
uniform float EnvFar;       // the render distance in blocks

in vec2 texCoord;
out vec4 fragColor;

// ===== STATIC ===== (shaders/include/heaven_static.glsl, shared with heaven_rift)

#moj_import <rotp_twoh:heaven_static.glsl>

// ===== OVERLAY =====

const float PX = 1.0 / 16.0;

vec4 dataAt(int i) {
    return texelFetch(Sampler4, ivec2(i, 0), 0);
}

// ripple kinds: 1 footstep, 2 arrival, 3 blink, 4 touch-mark flash
vec3 ripples(vec2 s) {
    vec3 add = vec3(0.0);
    int n = int(Counts.x);
    for (int i = 0; i < 24; i++) {
        if (i >= n) break;
        vec4 r = dataAt(i);
        int kind = int(r.w + 0.5);
        float age = r.z;
        float rr = length(s - r.xy);
        if (kind == 4) {
            // a plain ring under a struck target, gone in six ticks
            float life = 0.3;
            if (age > life) continue;
            float core = abs(rr - 0.8) < 0.5 * PX ? 1.0 : 0.0;
            float band = (abs(rr - 0.8) < 1.5 * PX && core == 0.0) ? 1.0 : 0.0;
            add += (WHITE * core * 0.95 + GOLD * band * 0.85) * (1.0 - age / life);
            continue;
        }
        float speed = kind == 2 ? 7.0 : (kind == 3 ? 6.0 : 1.8);
        float width = kind == 2 ? 0.07 : (kind == 3 ? 0.05 : 0.04);
        float amp = kind == 2 ? 1.0 : (kind == 3 ? 0.8 : 0.45);
        float life = kind == 2 ? 2.2 : (kind == 3 ? 0.5 : 0.9);
        if (age < 0.0 || age > life) continue;
        float rad = speed * age;
        float band = abs(rr - rad) < width ? 1.0 : 0.0;
        float inner = (rr < rad - width && rr > rad - width * 4.0) ? 0.25 : 0.0;
        float fade = pow(1.0 - age / life, 1.5);
        add += (LIGHT_PURPLE * 0.6 + WHITE * 0.4) * (band + inner) * fade * amp;
    }
    return add;
}

float contactShade(vec2 s) {
    float keep = 1.0;
    int n = int(Counts.y);
    for (int i = 0; i < 16; i++) {
        if (i >= n) break;
        vec4 b = dataAt(24 + i);
        float rr = length(s - b.xy) / max(b.z, 1e-3);
        float k = clamp(1.0 - b.w / 2.5, 0.0, 1.0);
        float tone = rr < 0.55 ? 0.45 : (rr < 0.8 ? 0.28 : (rr < 1.0 ? 0.14 : 0.0));
        keep *= 1.0 - tone * k;
    }
    return keep;
}

vec3 streaks(vec2 s) {
    vec3 add = vec3(0.0);
    int n = int(Counts.z);
    for (int i = 0; i < 4; i++) {
        if (i >= n) break;
        vec4 seg = dataAt(40 + i);
        float a = dataAt(44 + i).x;
        vec2 v = seg.zw - seg.xy;
        float u = clamp(dot(s - seg.xy, v) / max(dot(v, v), 1e-6), 0.0, 1.0);
        float dd = length(s - (seg.xy + u * v));
        float core = dd < 0.5 * PX ? 1.0 : 0.0;
        float halo = (dd < 2.5 * PX && core == 0.0) ? 1.0 : 0.0;
        add += (WHITE * core * 0.9 + LIGHT_PURPLE * halo * 0.45) * a * pow(u, 0.6);
    }
    return add;
}

// The throne ring under the caster is the realm's clock: the gold arc left of the 45 s, clockwise from north.
vec3 throneRing(vec2 s, float overtime, float drainPhase, float gather) {
    if (Clock.w <= 0.0) return vec3(0.0);
    vec2 dv = s - Clock.xy;
    float radius = 1.6 * (1.0 - 0.75 * gather);
    float rr = length(dv);
    float dr = rr - radius;
    float core = abs(dr) < 0.5 * PX ? 1.0 : 0.0;
    float band = (abs(dr) < 1.5 * PX && core == 0.0) ? 1.0 : 0.0;
    float frac = mod(atan(dv.x, -dv.y) + 2.0 * PI, 2.0 * PI) / (2.0 * PI);
    vec3 add;
    if (overtime > 0.0) {
        float run = abs(mod(frac - drainPhase + 0.5, 1.0) - 0.5) < 0.04 ? 1.0 : 0.0;
        vec3 calm = (WHITE * core * 0.95 + GOLD * band * 0.85) * (frac < Clock.z ? 1.0 : 0.0);
        vec3 warn = CRIMSON * (core + band) * 0.55 + WHITE * run * core * 0.9 + CRIMSON * run * band * 0.6;
        add = mix(calm, warn, overtime);
    } else {
        float left = frac < Clock.z ? 1.0 : 0.0;
        add = (WHITE * core * 0.95 + GOLD * band * 0.85) * left + LIGHT_PURPLE * (core + band) * (1.0 - left) * 0.18;
    }
    return add * Clock.w * (1.0 + 1.5 * gather);
}

vec3 arenaFloor(vec3 col, vec2 s, float overtime, float pulse) {
    if (Arena.z <= 0.0) return col;
    float rr = length(s - Arena.xy);
    float line = abs(rr - Arena.z) < 2.0 * PX ? 1.0 : 0.0;
    float core = abs(rr - Arena.z) < 0.5 * PX ? 1.0 : 0.0;
    col *= rr > Arena.z ? 0.85 : 1.0;
    return col + (glowColor(overtime) * line * 0.7 + WHITE * core * 0.6) * glowGain(overtime, pulse);
}

// the floor marks the mod alone knows of; s is the floor point snapped to the texel grid
vec3 floorOverlay(vec3 col, vec3 d, vec3 cam, float overtime, float pulse) {
    float t = (FloorY - cam.y) / min(d.y, -1e-6);
    vec3 p = cam + d * t;
    vec2 s = floor(p.xz * 16.0) / 16.0 + 1.0 / 32.0;
    col += ripples(s);
    col *= contactShade(s);
    col += throneRing(s, overtime, Warn.z, Warn.w);
    col += streaks(s);
    return arenaFloor(col, s, overtime, pulse);
}

// the arena's edge standing up: a low veil in four bands and a thin pillar about every six blocks, in equal arcs all round
vec3 arenaCurtain(vec3 d, vec3 cam, float overtime, float pulse) {
    if (Arena.z <= 0.0) return vec3(0.0);
    vec2 o = cam.xz - Arena.xy;
    vec2 dd = d.xz;
    float a = dot(dd, dd);
    float b = 2.0 * dot(o, dd);
    float c = dot(o, o) - Arena.z * Arena.z;
    float disc = b * b - 4.0 * a * c;
    if (disc <= 0.0 || a < 1e-9) return vec3(0.0);
    float tt = (-b + sqrt(disc)) / (2.0 * a);
    if (tt <= 0.0) return vec3(0.0);
    vec3 hp = cam + d * tt;
    float h = hp.y - FloorY;
    if (h < 0.0) return vec3(0.0);
    float veil = h < 2.0 ? (4.0 - floor(h / 0.5)) / 4.0 * 0.16 : 0.0;
    float circ = 2.0 * PI * Arena.z;
    float n = max(1.0, floor(circ / 6.0 + 0.5));
    float spacing = circ / n;
    float arc = (atan(hp.z - Arena.y, hp.x - Arena.x) + PI) * Arena.z;
    float k = floor(arc / spacing);
    float off = arc - k * spacing;
    float pillar = 0.0;
    if (off < PX && h < 5.0) {
        float tw = 0.8 + 0.2 * sin(Time * 1.3 + hash2(int(k), int(k), 41) * 6.283);
        pillar = floor((1.0 - h / 5.0) * 4.0) / 4.0 * 0.55 * tw;
    }
    return (glowColor(overtime) * 0.7 + WHITE * 0.3) * (veil + pillar) * glowGain(overtime, pulse);
}

vec3 endings(vec3 col, vec3 d, vec3 cam) {
    float closing = Ending.x;
    if (closing > 0.0) {
        float elev = abs(asin(clamp(d.y, -1.0, 1.0)));
        float front = closing * 1.9 - 0.25;
        float m = ss(front, front - 0.55, elev);
        col = col * (1.0 - m) + (WARM_WHITE * 1.15 * 0.6 + GOLD * 0.4) * m;
        col += WARM_WHITE * closing * closing * closing * 0.6;
    }
    float er = Ending.y;
    if (er > 0.0) {
        vec3 oc = cam - DomeCenter;
        float m;
        float rim = 0.0;
        if (dot(oc, oc) < er * er) {
            m = 1.0;
        } else {
            float b = dot(d, oc);
            float c = dot(oc, oc) - er * er;
            float disc = b * b - c;
            m = (disc > 0.0 && -b - sqrt(max(disc, 0.0)) > 0.0) ? 1.0 : 0.0;
            float chord = sqrt(max(disc, 0.0)) / er;
            rim = m * ((chord < 0.28 ? 1.0 : 0.0) + (chord < 0.12 ? 1.0 : 0.0));
        }
        col = col * (1.0 - 0.88 * m) + (WARM_WHITE * 0.75 + GOLD * 0.3) * 0.88 * m + GOLD * 0.25 * rim;
    }
    return col;
}

// ===== SKY55 ===== (shaders/include/heaven_sky55.glsl: the star, ring, debris, lightning, meteors; this program only)

#moj_import <rotp_twoh:heaven_sky55.glsl>

// ===== PAINT =====

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

// How much of this display pixel is the shell: the mask eroded by one render pixel, because an upscaler's edge and the
// mask's jitter need not agree; that edge then shows what the pack drew of the shell's own picture.
float shellCoverage(vec2 uv) {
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

// ===== THE ENVIRONMENT RULES (env_mock.heaven_backdrop) =====

const float ENV_VEIL = 0.65;
const float ENV_VEIL_FLOOR = 0.5;

vec3 envFanPoint(vec3 v) {
    return EnvFanX * v.x + EnvFanY * v.y + EnvFanZ * v.z;
}

// the sunrise fan: 16 triangles from a centre on the horizon toward the sun (alpha a) to a ring 120 out (alpha 0)
float envFan(vec3 d) {
    float a = EnvSunrise.a;
    vec3 c0 = envFanPoint(vec3(0.0, 100.0, 0.0));
    vec3 tv = -c0;
    for (int j = 0; j < 16; j++) {
        float a0 = float(j) * 6.2831853 / 16.0;
        float a1 = float(j + 1) * 6.2831853 / 16.0;
        vec3 e1 = envFanPoint(vec3(sin(a0) * 120.0, cos(a0) * 120.0, -cos(a0) * 40.0 * a)) - c0;
        vec3 e2 = envFanPoint(vec3(sin(a1) * 120.0, cos(a1) * 120.0, -cos(a1) * 40.0 * a)) - c0;
        vec3 p = cross(d, e2);
        float det = dot(p, e1);
        if (abs(det) <= 1.0e-9) continue;
        float inv = 1.0 / det;
        float u = dot(p, tv) * inv;
        vec3 q = cross(tv, e1);
        float v = dot(d, q) * inv;
        float t = dot(e2, q) * inv;
        if (u >= 0.0 && v >= 0.0 && u + v <= 1.0 && t > 0.0) return a * (1.0 - u - v);
    }
    return 0.0;
}

// a sun or moon quad 100 out (added as the sky adds them)
vec3 envQuad(vec3 d, vec3 n, float halfSize, sampler2D tex, bool moon) {
    float dn = dot(d, n);
    if (dn <= 1.0e-6) return vec3(0.0);
    vec3 p = d * (100.0 / dn);
    float x = dot(p, EnvSunX);
    float z = dot(p, EnvSunZ);
    if (abs(x) > halfSize || abs(z) > halfSize) return vec3(0.0);
    vec2 uv = moon ? EnvMoon + vec2(0.25 * (halfSize - x) / (2.0 * halfSize), (z + halfSize) / (2.0 * halfSize) * 0.5)
                   : vec2((x + halfSize) / (2.0 * halfSize), (z + halfSize) / (2.0 * halfSize));
    vec4 s = texelFetch(tex, ivec2(fract(uv) * vec2(textureSize(tex, 0))), 0);
    return s.rgb * s.a;
}

// the vanilla sky at the rule's time: the disc 16 up in the sky colour under the sky fog, the fog colour past it, the fan,
// the sun and the moon with 1 - rain (no clouds and no stars: the realm has neither)
vec3 envDaySky(vec3 d) {
    vec3 c = EnvFog;
    if (d.y > 1.0e-6) {
        float h = 16.0 * length(d.xz) / d.y;
        if (h <= 512.0) {
            float t = clamp(max(h, 16.0) / EnvFar, 0.0, 1.0);
            float f = t * t * (3.0 - 2.0 * t);
            c = EnvSky * (1.0 - f) + EnvFog * f;
        }
    }
    if (EnvSunrise.a > 0.0) {
        float a = envFan(d);
        c = c * (1.0 - a) + EnvSunrise.rgb * a;
    }
    float vis = 1.0 - EnvWeather.x;
    if (vis > 0.0) {
        c += vis * envQuad(d, EnvSunN, 30.0, Sampler5, false);
        c += vis * envQuad(d, -EnvSunN, 20.0, Sampler6, true);
    }
    return c;
}

vec3 envVeil(vec3 col, vec3 d) {
    float side = d.y < -1.0e-4 ? ENV_VEIL_FLOOR : 1.0;
    if (EnvWeather.x > 0.0) {
        float lum = dot(col, vec3(0.3, 0.59, 0.11));
        float k = EnvWeather.x * 0.75 * side;
        col = col * (1.0 - k) + lum * 0.6 * k;
    }
    if (EnvWeather.y > 0.0) {
        float lum = dot(col, vec3(0.3, 0.59, 0.11));
        float k = EnvWeather.y * 0.6 * side;
        col = col * (1.0 - k) + lum * 0.2 * k;
    }
    if (EnvWeather.z > 0.0) {
        float f = 0.45 * min(1.0, EnvWeather.z);
        col = col * (1.0 - f) + vec3(0.8, 0.8, 1.0) * f;
    }
    if (EnvWeather.w > 0.0) {
        float k = EnvWeather.w * ENV_VEIL * side;
        col = col * (1.0 - k) + envDaySky(d) * k;
    }
    return col;
}

// the floor is glass over the star ocean (its block is invisible): what lies under its top (the reality copy's torn
// underside, REALM-FX.md 11.4) is seen through it, veiled toward a deep violet with its depth under the floor
// (0.45 (1 - e^(-depth / 5))) and under the same Fresnel reflection of the sky as the empty floor; one blend:
// a = 1 - (1 - v)(1 - F), tone = (GLASS_DEEP v (1 - F) + sky F) / a. Sampler0 is the scene's depth, MaskSize its size.
const vec3 GLASS_DEEP = vec3(0.10, 0.05, 0.28);
// The glass weighs a surface by what it is. The TOP of a block (a floor, a tread) within GLASS_CLEAR of the plane is the
// ground a player stands on, though it is not all in the plane (a dirt path and farmland 1/16 under it, soul sand and mud
// 1/8, a bottom slab 1/2): it is not veiled, the glass comes in over GLASS_RAMP and below that it is whole. A SIDE (the
// wall of a pit, a step or the rim of the copy) is glass from the plane down; it is covered gradually over its first
// GLASS_SIDE_RAMP (nothing at the plane, about 0.47 of the glass 1/16 under it, nearly all of it at 1/8), so that the
// 1/16 to 1/8 high edge of a path or of soul sand beside the ground is only lightly veiled. A texel is a top when its
// surface normal, taken to the neighbour texel nearer in space on each axis, leans at most 60 degrees from the vertical
// (|n.y| >= GLASS_TOP_FACE |n|): in doubt it is the ground, so that a path is never veiled. The same numbers as
// client/realm/HeavenGlassGround.java. The weight and the normal are those of the depth texel; the view direction, and
// so the reflection, is the pixel's own (texCoord): the depth of a shader pack that upscales is coarser than the picture,
// and the texel's centre would show the sky in the glass in blocks.
const float GLASS_CLEAR = 0.55;
const float GLASS_RAMP = 0.30;
const float GLASS_SIDE_RAMP = 0.13;
const float GLASS_TOP_FACE = 0.5;

// the offset from the camera of what a texel of the scene's depth shows
vec3 glassPoint(ivec2 texel) {
    ivec2 c = clamp(texel, ivec2(0), ivec2(MaskSize) - 1);
    float depth = texelFetch(Sampler0, c, 0).r;
    vec4 hit = InvViewProj * vec4((vec2(c) + 0.5) / MaskSize * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return hit.xyz / hit.w;
}

// the step to the neighbour nearer in space; a texel off the edge of the picture (no step) never wins
vec3 nearerStep(vec3 toNext, vec3 fromPrev) {
    float a = dot(toNext, toNext);
    float b = dot(fromPrev, fromPrev);
    return (a < b && a > 0.0) || b == 0.0 ? toNext : fromPrev;
}

bool glassTop(ivec2 c, vec3 p) {
    vec3 sx = nearerStep(glassPoint(c + ivec2(1, 0)) - p, p - glassPoint(c - ivec2(1, 0)));
    vec3 sy = nearerStep(glassPoint(c + ivec2(0, 1)) - p, p - glassPoint(c - ivec2(0, 1)));
    vec3 n = cross(sx, sy);
    return abs(n.y) >= GLASS_TOP_FACE * length(n);
}

vec4 glassOver() {
    if (CameraRel.y <= FloorY) return vec4(0.0);
    ivec2 c = clamp(ivec2(texCoord * MaskSize), ivec2(0), ivec2(MaskSize) - 1);
    float depth = texelFetch(Sampler0, c, 0).r;
    if (depth >= 1.0 || isMarked(depth)) return vec4(0.0);
    vec3 rel = glassPoint(c);
    float y = CameraRel.y + rel.y;
    if (y >= FloorY - 1.0e-3) return vec4(0.0);
    float w = 1.0;
    if (FloorY - y < GLASS_CLEAR + GLASS_RAMP) {
        w = glassTop(c, rel) ? smoothstep(GLASS_CLEAR, GLASS_CLEAR + GLASS_RAMP, FloorY - y)
                             : smoothstep(0.0, GLASS_SIDE_RAMP, FloorY - y);
    }
    if (w <= 0.0) return vec4(0.0);
    vec4 hit = InvViewProj * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 d = normalize(hit.xyz / hit.w);
    float F = 0.04 + 0.96 * pow(1.0 - clamp(-d.y, 0.0, 1.0), 5.0);
    float v = 0.45 * (1.0 - exp(-(FloorY - y) / 5.0));
    F *= w;
    v *= w;
    vec3 r = vec3(d.x, -d.y, d.z);
    vec3 sky = sky55(heavenStatic(r, CameraRel, Warn.x, Warn.y), r, CameraRel, Warn.x, Warn.y);
    float a = 1.0 - (1.0 - v) * (1.0 - F);
    return vec4((GLASS_DEEP * v * (1.0 - F) + sky * F) / max(a, 1.0e-4), a);
}

void main() {
    if (GlassMode == 1) {
        vec4 g = glassOver();
        if (g.a <= 0.0) discard;
        fragColor = vec4(clamp(g.rgb, 0.0, 1.0), g.a);
        return;
    }
    float coverage = shellCoverage(texCoord);
    if (coverage <= 0.0) discard;
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    vec3 cam = CameraRel;
    float overtime = Warn.x;
    float pulse = Warn.y;
    bool onFloor = d.y < 0.0 && cam.y > FloorY;
    vec3 col = heavenStatic(d, cam, overtime, pulse);
    col = sky55(col, d, cam, overtime, pulse);
    if (onFloor) col = floorOverlay(col, d, cam, overtime, pulse);
    col += arenaCurtain(d, cam, overtime, pulse);
    col = endings(col, d, cam);
    col = envVeil(col, d);
    fragColor = vec4(clamp(col, 0.0, 1.0), coverage);
}
