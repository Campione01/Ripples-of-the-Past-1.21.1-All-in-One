#version 150

// The time fields in the world (TimeFieldLook), one pass after the level: each pixel's place is rebuilt from the scene's
// depth, relative to the camera's chunk corner and on the 1/16-block texel grid, then for every field the start ring
// (dark gold front, charcoal wake), the faint tint inside (warm grey slowed, cool gold sped up; none for a stop), the
// bronze-gold line engraved where the real boundary meets the world, and the colour drawing back to the centre at the
// end. The sky takes the camera's place: tinted when the camera is inside, never lined.
// With PACK defined (TimeFieldPackPass) the same goes over a shader pack's finished picture. Its depth is the one from
// before the pack's composites: as coarse as an upscaler left it, and beside the pixel by another step in every frame
// where the pack smooths over time. So a block's face is found from the depth around, put on the grid blocks lie on and
// met by the pixel's own ray, which keeps the marks still.

uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ChunkSampler;

uniform mat4 InvViewProj;
uniform vec3 CamInChunk;
// blocks per pixel per block of distance, line fade start and end, field count
uniform vec4 Frame;
// grid chunk minus camera chunk (x, z), chunk-set fields present
uniform vec4 Grid;
uniform vec2 ChunkSeed;
uniform mat4 Field0;
uniform mat4 Field1;
uniform mat4 Field2;
uniform mat4 Field3;
uniform mat4 Field4;
uniform mat4 Field5;
uniform mat4 Field6;
uniform mat4 Field7;
#ifdef PACK
// the depth without water, glass and the hand
uniform sampler2D OpaqueSampler;
// the part of both depths that holds the scene, in texels
uniform vec2 Filled;
#endif

in vec2 texCoord;

out vec4 fragColor;

const vec3 BRONZE = vec3(0.78, 0.58, 0.26);
const vec3 DARK_GOLD = vec3(0.46, 0.34, 0.12);
const vec3 CHARCOAL = vec3(0.10, 0.095, 0.09);
const int GRID_HALF = 64;
const float TEXEL = 1.0 / 16.0;
const float NONE = -1.0e9;

// the chunk of the place looked at, and the grid's cells of it and the eight around it
vec2 home;
ivec2 cells[9];
#ifdef PACK
// how far the place moves to the next pixel on the right and to the one above
vec2 right = vec2(0.0);
vec2 up = vec2(0.0);
#endif

mat4 field(int i) {
    if (i == 0) return Field0;
    if (i == 1) return Field1;
    if (i == 2) return Field2;
    if (i == 3) return Field3;
    if (i == 4) return Field4;
    if (i == 5) return Field5;
    if (i == 6) return Field6;
    return Field7;
}

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

// a steady value per world texel, for the line's rough grain
float grain(vec2 texel) {
    uvec2 u = uvec2(ivec2(texel) & ivec2(0xFFFF));
    uint h = u.x * 73856093u ^ u.y * 19349663u;
    h ^= h >> 13;
    h *= 1274126177u;
    h ^= h >> 16;
    return float(h & 1023u) / 1023.0;
}

// a chunk's coverage bits (x) and whether this client holds it (y), from the grid around the camera's chunk
ivec2 cell(vec2 chunk) {
    ivec2 at = ivec2(chunk - Grid.xy) + GRID_HALF;
    if (at.x < 0 || at.y < 0 || at.x >= 2 * GRID_HALF || at.y >= 2 * GRID_HALF) {
        return ivec2(0);
    }
    vec4 t = texelFetch(ChunkSampler, at, 0);
    return ivec2(int(t.r * 255.0 + 0.5), t.g > 0.5 ? 1 : 0);
}

bool covers(ivec2 c, int bit) {
    return ((c.x >> bit) & 1) == 1;
}

// how far inside a field's boundary (negative outside), and how far from a line that is drawn
vec2 bounds(mat4 f, vec2 p) {
    int shape = int(f[0].x + 0.5);
    float inner;
    float edge;
    if (shape == 1) {
        inner = min(min(p.x - f[1].x, f[1].z - p.x), min(p.y - f[1].y, f[1].w - p.y));
        edge = inner;
    }
    else if (shape == 2) {
        inner = f[1].z - length(p - f[1].xy);
        edge = inner;
    }
    else if (shape == 3) {
        int bit = int(f[0].z + 0.5);
        vec2 inChunk = p - home * 16.0;
        if (covers(cells[4], bit)) {
            inner = max(0.0, min(min(p.x - f[1].x, f[1].z - p.x), min(p.y - f[1].y, f[1].w - p.y)));
            edge = -NONE;
            for (int k = 0; k < 9; k++) {
                if (k == 4 || cells[k].y == 0 || covers(cells[k], bit)) {
                    continue;
                }
                int dx = k % 3 - 1;
                int dz = k / 3 - 1;
                float ex = dx < 0 ? inChunk.x : dx > 0 ? 16.0 - inChunk.x : 0.0;
                float ez = dz < 0 ? inChunk.y : dz > 0 ? 16.0 - inChunk.y : 0.0;
                edge = min(edge, max(ex, ez));
            }
        }
        else {
            inner = NONE;
            edge = NONE;
        }
    }
    else {
        inner = f[0].y - length(p - f[1].xy);
        edge = -NONE;
    }
    return vec2(inner, edge);
}

// how much of a pixel lies from one distance to another, `run` being how far the distance goes across the pixel
float within(float at, float from, float to, float run) {
#ifdef PACK
    float wide = max(run, 1.0e-4);
    return clamp((min(at + 0.5 * wide, to) - max(at - 0.5 * wide, from)) / wide, 0.0, 1.0);
#else
    return at >= from && at < to ? 1.0 : 0.0;
#endif
}

// the picture with every field's marks at a place (from the camera; the sky takes the camera's own)
vec3 marked(vec3 scene, vec3 rel, bool sky, int count) {
    float dist = length(rel);
    vec2 texel = floor((CamInChunk.xz + rel.xz) * 16.0);
    vec2 p = (texel + 0.5) * TEXEL;
    float px = max(Frame.x * dist, TEXEL);
    float near = sky ? 0.0 : 1.0 - smoothstep(Frame.y, Frame.z, dist);
    float rough = grain(texel + ChunkSeed * 256.0);
#ifdef PACK
    // a pixel that takes in more than half a texel shows no texels: the place itself and an even grain do not flicker
    float most = length(right) + length(up);
    if (most > 0.5 * TEXEL) {
        p = CamInChunk.xz + rel.xz;
        rough = mix(rough, 0.5, min(1.0, most / TEXEL - 0.5));
    }
#endif
    float shade = clamp(0.3 + luma(scene) * 1.4, 0.3, 1.15) * (0.9 + 0.2 * rough);

    home = floor(p / 16.0);
    for (int k = 0; k < 9; k++) {
        cells[k] = ivec2(0);
    }
    if (Grid.z > 0.5) {
        for (int k = 0; k < 9; k++) {
            cells[k] = cell(home + vec2(float(k % 3 - 1), float(k / 3 - 1)));
        }
    }

    vec3 colour = scene;
    for (int i = 0; i < 8; i++) {
        if (i >= count) {
            break;
        }
        mat4 f = field(i);
        float ring = f[3].x;
        float inset = f[3].y;
        float strength = f[3].z;
        vec2 b = bounds(f, p);
        float inner = b.x;
        float edge = b.y;
        float reach = inner - inset;
        float front = ring < 0.0 ? NONE : f[0].y * (1.0 - ring);

        if (f[2].w > 0.0 && reach >= 0.0 && inner >= front) {
            colour = mix(colour, luma(colour) * f[2].rgb, f[2].w * strength);
        }
        if (sky) {
            continue;
        }
        bool lined = f[0].w > 0.5;
        bool chunked = int(f[0].x + 0.5) == 3 && inset <= 0.0;
        float e = chunked ? edge : reach;
        float gold = max(2.0 * TEXEL, px * 2.0);
        float rim = max(TEXEL, px);
        vec2 run = vec2(0.0);
        float across = 0.0;
#ifdef PACK
        // a distance goes no further across the pixel than the place does, so most pixels are out of the line's reach
        lined = lined && e > -rim - 2.0 * most && e < gold + rim + 2.0 * most;
        if (lined || ring >= 0.0) {
            run = abs(bounds(f, p + right) - b) + abs(bounds(f, p + up) - b);
            across = chunked ? run.y : run.x;
            // on ground seen at a flat angle, where the line would break up into dots, it keeps a pixel of gold, though
            // never more than a block of the ground
            gold = max(gold, min(across, 1.0));
            rim = max(rim, min(0.5 * across, 0.5));
            // a wall that stands along the boundary lies beside the line, or all of it would be gold
            lined = lined && across > 0.0;
        }
#endif
        if (ring >= 0.0 && inner > NONE) {
            float width = max(f[3].w, px * 2.0);
            float d = inner - front;
            float wake = clamp(1.0 - (d - width) / (width * 2.5), 0.0, 1.0);
            colour = mix(colour, DARK_GOLD * shade, 0.75 * (1.0 - ring * ring) * near * within(d, 0.0, width, run.x));
            colour = mix(colour, CHARCOAL, 0.5 * wake * (1.0 - ring) * near * within(d, width, width * 3.5, run.x));
        }
        if (lined) {
            float show = strength * near * (ring < 0.0 ? 1.0 : smoothstep(0.75, 1.0, ring));
            colour = mix(colour, BRONZE * shade, 0.85 * show * within(e, 0.0, gold, across));
            colour = mix(colour, CHARCOAL, 0.6 * show
                    * (within(e, gold, gold + rim, across) + within(e, -rim, 0.0, across)));
        }
    }
    return colour;
}

#ifdef PACK
// the sky, and the cosmos shells that stand for it a few float steps under 1
const float SKY = 1.0 - 16.0 / 16777216.0;
// a nearer surface within this many blocks of the eye is the hand
const float HAND = 0.8;

// a depth's place from the camera, counted from the far plane, where nothing is lost but the depth's own steps
vec3 place(vec2 uv, float depth) {
    vec4 at = InvViewProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0) - InvViewProj[2] * (2.0 - 2.0 * depth);
    return at.xyz / at.w;
}

float depthAt(ivec2 at) {
    return texelFetch(DepthSampler, at, 0).r;
}

// the depth's step to the next texel, from the side where two more lie in line: the other one is past the face's edge
float slope(ivec2 at, ivec2 by, float depth) {
    float before = 1.0e9;
    float after = 1.0e9;
    float stepBefore = 0.0;
    float stepAfter = 0.0;
    if (all(greaterThanEqual(at - 2 * by, ivec2(0)))) {
        float next = depthAt(at - by);
        stepBefore = depth - next;
        before = abs(2.0 * next - depthAt(at - 2 * by) - depth);
    }
    if (all(lessThan(at + 2 * by, ivec2(Filled)))) {
        float next = depthAt(at + by);
        stepAfter = next - depth;
        after = abs(2.0 * next - depthAt(at + 2 * by) - depth);
    }
    return after < before ? stepAfter : stepBefore;
}

// the height or side a face lies at: the roundest one the depth's error leaves open
float level(float at, float slack) {
    for (float grid = 1.0; grid >= TEXEL; grid *= 0.5) {
        float on = floor(at / grid + 0.5) * grid;
        if (abs(at - on) <= slack) {
            return on;
        }
    }
    return NONE;
}

// where the ray through a point of the screen meets the face lying across an axis, a touch inside the block it belongs to
vec3 meet(vec2 uv, vec3 axis, float face) {
    vec3 from = place(uv, 0.0);
    vec3 ray = place(uv, 0.9) - from;
    float into = dot(axis, ray);
    float slant = abs(into) < 1.0e-9 ? 1.0e-9 : into;
    vec3 met = from + ray * ((face - dot(axis, from)) / slant);
    return mix(met, vec3(face + sign(into) * 0.5 * TEXEL), axis);
}

// what one texel of the depth shows, gone on to the pixel: its place, `right` and `up`; false for the hand
bool look(ivec2 at, vec2 pixel, out vec3 rel, out bool sky) {
    rel = vec3(0.0);
    right = vec2(0.0);
    up = vec2(0.0);
    float depth = depthAt(at);
    sky = depth >= SKY;
    if (sky) {
        return true;
    }
    vec2 texel = 1.0 / Filled;
    vec2 middle = (vec2(at) + 0.5) * texel;
    vec3 own = place(middle, depth);
    float far = length(own);
    if (far < HAND && depth < texelFetch(OpaqueSampler, at, 0).r) {
        return false;
    }
    vec3 n = normalize(cross(place(middle + vec2(texel.x, 0.0), depth + slope(at, ivec2(1, 0), depth)) - own,
            place(middle + vec2(0.0, texel.y), depth + slope(at, ivec2(0, 1), depth)) - own));
    vec3 a = abs(n);
    vec3 axis = a.y >= max(a.x, a.z) ? vec3(0.0, 1.0, 0.0) : a.x >= a.z ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 0.0, 1.0);
    // the pack's shift from frame to frame puts the depth off by half a texel of its own at most
    float face = level(dot(axis, CamInChunk + own), 0.001 + 0.75 * Frame.x * far / (pixel.y * Filled.y));
    if (face > NONE && length(n - axis * dot(axis, n)) < min(0.25, 0.03 + 0.003 * far)) {
        face -= dot(axis, CamInChunk);
        rel = meet(texCoord, axis, face);
        float met = length(rel);
        if (met > 0.5 * far && met < 2.0 * far) {
            right = (meet(texCoord + vec2(pixel.x, 0.0), axis, face) - rel).xz;
            up = (meet(texCoord + vec2(0.0, pixel.y), axis, face) - rel).xz;
            return true;
        }
    }
    rel = place(texCoord, depth);
    right = (place(texCoord + vec2(pixel.x, 0.0), depth) - rel).xz;
    up = (place(texCoord + vec2(0.0, pixel.y), depth) - rel).xz;
    return true;
}
#endif

void main() {
    vec3 scene = texture(DiffuseSampler, texCoord).rgb;
    int count = int(Frame.w + 0.5);
    if (count <= 0) {
        fragColor = vec4(scene, 1.0);
        return;
    }
#ifdef PACK
    // the four texels of the depth around the pixel by their nearness; without an upscaler the pixel's own is the only one
    vec2 pixel = 1.0 / vec2(textureSize(DiffuseSampler, 0));
    vec2 at = texCoord * Filled - 0.5;
    vec2 corner = floor(at);
    vec2 part = smoothstep(0.2, 0.8, at - corner);
    vec3 marks = vec3(0.0);
    vec3 seen = vec3(NONE);
    vec3 there = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        ivec2 by = ivec2(k & 1, k >> 1);
        vec2 share = mix(1.0 - part, part, vec2(by));
        if (share.x * share.y < 0.004) {
            continue;
        }
        vec3 rel;
        bool sky;
        if (look(clamp(ivec2(corner) + by, ivec2(0), ivec2(Filled) - 1), pixel, rel, sky)) {
            if (rel != seen) {
                seen = rel;
                there = marked(scene, rel, sky, count) - scene;
            }
            marks += share.x * share.y * there;
        }
    }
    if (marks == vec3(0.0)) {
        discard;
    }
    fragColor = vec4(scene + marks, 1.0);
#else
    float depth = texture(DepthSampler, texCoord).r;
    bool sky = depth >= 1.0;
    vec4 at = InvViewProj * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec3 rel = sky ? vec3(0.0) : at.xyz / at.w;
    fragColor = vec4(marked(scene, rel, sky, count), 1.0);
#endif
}
