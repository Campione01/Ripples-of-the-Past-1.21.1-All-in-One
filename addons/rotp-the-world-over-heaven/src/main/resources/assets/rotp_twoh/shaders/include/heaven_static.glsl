// The realm's background, shared by heaven_paint (the realm itself) and heaven_rift (the rifts, CANON-FX.md 3.7):
// one function of the view ray, the camera and time. The including program declares Sampler1 (sky_cube.png),
// Sampler2 (galaxy.png), Sampler3 (galaxy_wash.png), Time and FloorY before the import.
// Reference: realm/tools/realm_bg.py (the same formulas in numpy).

const float PI = 3.14159265359;
const vec3 WHITE = vec3(1.0);
const vec3 WARM_WHITE = vec3(1.0, 0.973, 0.925);
const vec3 GOLD = vec3(0.957, 0.788, 0.365);
const vec3 LIGHT_PURPLE = vec3(0.788, 0.655, 0.941);
const vec3 CRIMSON = vec3(0.72, 0.13, 0.26);

const float SKY_GAIN = 1.9;
const float SKY_DRIFT = 2.0 * PI / 1800.0;
const float GALAXY_DRIFT = 2.0 * PI / 3600.0;
const float GALAXY_GAIN = 0.66;
const float STAR_GRID = 900.0;
const float STAR_DENSITY = 0.0016;
const float STAR_DENSITY_BIG = 0.0011;
const float GLOW_HEIGHT = 0.06;
const float GLOW_STRENGTH = 0.22;
const float NADIR_FADE_LO = -0.85;
const float NADIR_FADE_HI = -0.45;
const float NADIR_WASH = 0.85;
const float NADIR_PULL = 0.5;
const float SEAM_NEAR = 2.0;
const float SEAM_FAR = 6.0;
const float SEAM_GAIN = 0.035;

// smoothstep that also takes a falling edge (e0 > e1), as the prototype's does
float ss(float e0, float e1, float x) {
    float t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

float hash2(int ix, int iy, int seed) {
    uint h = uint(ix) * 374761393u + uint(iy) * 668265263u + uint(seed) * 2147483647u;
    h = (h ^ (h >> 13u)) * 1274126177u;
    h = h ^ (h >> 16u);
    return float(h & 0xFFFFFFu) / 16777216.0;
}

float hash3(int ix, int iy, int iz, int seed) {
    return hash2(ix * 31 + iz * 17, iy * 13 - iz * 7, seed);
}

vec3 rotY(vec3 d, float a) {
    float c = cos(a);
    float s = sin(a);
    return vec3(c * d.x + s * d.z, d.y, -s * d.x + c * d.z);
}

vec3 starColor(float tint) {
    return tint < 0.62 ? WHITE : (tint < 0.84 ? LIGHT_PURPLE : GOLD);
}

// The six skybox faces in one atlas: row 0 = +X -X +Y, row 1 = -Y +Z -Z (make_heaven_textures.py).
vec3 cubeSample(vec3 d) {
    vec3 a = abs(d);
    int idx;
    vec3 c;
    vec3 r;
    vec3 u;
    if (a.x >= a.y && a.x >= a.z) {
        if (d.x > 0.0) { idx = 0; c = vec3(1, 0, 0); r = vec3(0, 0, 1); u = vec3(0, 1, 0); }
        else { idx = 1; c = vec3(-1, 0, 0); r = vec3(0, 0, -1); u = vec3(0, 1, 0); }
    } else if (a.y >= a.z) {
        if (d.y > 0.0) { idx = 2; c = vec3(0, 1, 0); r = vec3(1, 0, 0); u = vec3(0, 0, 1); }
        else { idx = 3; c = vec3(0, -1, 0); r = vec3(1, 0, 0); u = vec3(0, 0, -1); }
    } else {
        if (d.z > 0.0) { idx = 4; c = vec3(0, 0, 1); r = vec3(-1, 0, 0); u = vec3(0, 1, 0); }
        else { idx = 5; c = vec3(0, 0, -1); r = vec3(1, 0, 0); u = vec3(0, 1, 0); }
    }
    float dc = dot(d, c);
    vec2 local = vec2(dot(d, r) / dc + 1.0, 1.0 - (dot(d, u) / dc + 1.0) * 0.5);
    local.x *= 0.5;
    vec2 face = vec2(textureSize(Sampler1, 0)) / vec2(3.0, 2.0);
    vec2 inset = 0.5 / face;
    local = clamp(local, inset, 1.0 - inset);
    vec2 tile = vec2(float(idx % 3), float(idx / 3));
    return textureLod(Sampler1, (tile + local) / vec2(3.0, 2.0), 0.0).rgb;
}

// Which cell of a grid x grid subdivision of the cube face d points into.
void cubeCell(vec3 d, float grid, out int face, out int i, out int j) {
    vec3 a = abs(d);
    int axis = (a.x >= a.y && a.x >= a.z) ? 0 : (a.y >= a.z ? 1 : 2);
    float m = a[axis];
    float sgn = d[axis];
    face = axis * 2 + (sgn < 0.0 ? 1 : 0);
    float a1 = d[(axis + 1) % 3] / m;
    float a2 = d[(axis + 2) % 3] / m;
    i = int(floor((a1 + 1.0) * 0.5 * grid));
    j = int(floor((a2 + 1.0) * 0.5 * grid));
}

vec4 pixelStars(vec3 d, float density, int seed, float sizeCells) {
    int face;
    int i;
    int j;
    cubeCell(d, STAR_GRID, face, i, j);
    int ci = int(floor(float(i) / sizeCells));
    int cj = int(floor(float(j) / sizeCells));
    if (hash3(ci, cj, face, seed) >= density) return vec4(0.0);
    float b = hash3(ci, cj, face, seed + 1);
    float tw = 0.75 + 0.25 * sin(Time * (1.3 + 2.0 * hash3(ci, cj, face, seed + 2)) + 6.283 * b);
    return vec4(starColor(hash3(ci, cj, face, seed + 3)), (0.35 + 0.65 * b * b) * tw);
}

// glow colour, star gain, glow gain, glow height widening, for an overtime level and pulse
vec3 glowColor(float overtime) {
    return mix(LIGHT_PURPLE * 0.65 + GOLD * 0.35, CRIMSON, overtime);
}

float glowGain(float overtime, float pulse) {
    return 1.0 + overtime * (0.15 + 0.45 * pulse);
}

vec3 horizonGlow(vec3 d, float overtime, float pulse) {
    float elev = asin(clamp(d.y, -1.0, 1.0));
    float g = exp(-max(elev, 0.0) / (GLOW_HEIGHT * (1.0 + 0.5 * overtime)));
    return glowColor(overtime) * g * GLOW_STRENGTH * glowGain(overtime, pulse);
}

vec3 sky(vec3 d, float overtime, float pulse) {
    vec3 dr = rotY(d, Time * SKY_DRIFT);
    vec3 col = cubeSample(dr) * SKY_GAIN;
    vec4 s1 = pixelStars(dr, STAR_DENSITY, 11, 1.0);
    vec4 s2 = pixelStars(dr, STAR_DENSITY_BIG, 23, 2.0);
    float starGain = 1.0 - 0.2 * overtime;
    col += (s1.rgb * s1.a * 0.85 + s2.rgb * s2.a) * starGain;
    return col + horizonGlow(d, overtime, pulse);
}

vec3 galaxy(vec3 d) {
    vec3 dr = rotY(d, -Time * GALAXY_DRIFT);
    float u = atan(dr.z, dr.x) / (2.0 * PI) + 0.5;
    float v = 0.5 - asin(clamp(dr.y, -1.0, 1.0)) / PI;
    vec2 sharpSize = vec2(textureSize(Sampler2, 0));
    vec2 washSize = vec2(textureSize(Sampler3, 0));
    vec3 sharp = textureLod(Sampler2, vec2(fract(u), clamp(v, 0.5 / sharpSize.y, 1.0 - 0.5 / sharpSize.y)), 0.0).rgb;
    float vb = clamp(0.5 + (v - 0.5) * NADIR_PULL, 0.5 / washSize.y, 1.0 - 0.5 / washSize.y);
    vec3 blur = textureLod(Sampler3, vec2(fract(u), vb), 0.0).rgb;
    float ka = ss(-0.88, -0.99, dr.y);
    if (ka > 0.0) {
        vec3 avg = vec3(0.0);
        for (int k = 0; k < 8; k++) {
            avg += textureLod(Sampler3, vec2((float(k) + 0.5) / 8.0, vb), 0.0).rgb;
        }
        blur = mix(blur, avg / 8.0, ka);
    }
    float k = ss(NADIR_FADE_HI, NADIR_FADE_LO, dr.y);
    return (sharp * (1.0 - k) + blur * k * NADIR_WASH) * GALAXY_GAIN;
}

// a layer of square stars at a fixed depth under the glass, in world space
vec3 deepStars(vec3 cam, vec3 d, float depth, float cell, float density, float size16, int seed, float gain) {
    float y = FloorY - depth;
    vec3 q = cam + d * ((y - cam.y) / min(d.y, -1e-6));
    int cx = int(floor(q.x / cell));
    int cz = int(floor(q.z / cell));
    if (hash2(cx, cz, seed) >= density) return vec3(0.0);
    float px = floor(hash2(cx, cz, seed + 5) * (cell * 16.0 - size16)) / 16.0;
    float pz = floor(hash2(cx, cz, seed + 7) * (cell * 16.0 - size16)) / 16.0;
    float lx = q.x - float(cx) * cell;
    float lz = q.z - float(cz) * cell;
    float s = size16 / 16.0;
    if (lx < px || lx >= px + s || lz < pz || lz >= pz + s) return vec3(0.0);
    float b = hash2(cx, cz, seed + 9);
    float tw = 0.7 + 0.3 * sin(Time * (0.9 + 1.7 * b) + 6.283 * hash2(cx, cz, seed + 11));
    return starColor(hash2(cx, cz, seed + 13)) * (0.45 + 0.55 * b) * tw * gain;
}

// The floor below the camera: galaxy, two parallax layers, the glass's reflection and its seams near the camera.
vec3 floorStatic(vec3 d, vec3 cam, float overtime, float pulse) {
    vec3 col = galaxy(d);
    float graze = ss(0.06, 0.32, -d.y);
    col += deepStars(cam, d, 10.0, 1.0, 0.12, 2.0, 101, 1.0) * graze;
    col += deepStars(cam, d, 34.0, 1.0, 0.20, 1.0, 202, 0.7) * graze;
    float cosv = clamp(-d.y, 0.0, 1.0);
    float f = 0.04 + 0.96 * pow(1.0 - cosv, 5.0);
    vec3 refl = vec3(d.x, -d.y, d.z);
    col = col * (1.0 - f) + sky(refl, overtime, pulse) * f;
    float t = (FloorY - cam.y) / min(d.y, -1e-6);
    vec3 p = cam + d * t;
    float fx = mod(floor(p.x * 16.0), 16.0);
    float fz = mod(floor(p.z * 16.0), 16.0);
    float seam = (fx == 0.0 || fz == 0.0) ? 1.0 : 0.0;
    col += LIGHT_PURPLE * seam * (1.0 - ss(SEAM_NEAR, SEAM_FAR, t)) * SEAM_GAIN;
    return col;
}

vec3 heavenStatic(vec3 d, vec3 cam, float overtime, float pulse) {
    if (d.y < 0.0 && cam.y > FloorY) return floorStatic(d, cam, overtime, pulse);
    if (cam.y <= FloorY) return galaxy(d);  // under the floor (spectators): the galaxy all round
    return sky(d, overtime, pulse);
}

