#version 330 core

// The realm's ground mist (ADDENDUM-56 section 3; REALM-FX.md 11.3): one fullscreen pass after the level (with no shader
// pack at the frame's end, under a pack after its final image), blended over everything. Along each view ray to its first
// surface (the depth; the glass floor; at most MIST_FAR), the optical depth of rho0 * exp(-(y - floor) / H), times a
// slowly flowing horizontal pattern; capped at MIST_CAP. Classic: the pattern on half-block cells, the opacity in steps
// of 0.036, one tone. Realistic: smooth, warmed toward the dark sun by forward scattering (not in a first-version realm,
// ADDENDUM-59). Reference: realm/tools/realm55_sky.py mist().

uniform sampler2D Sampler0; // depth: no pack, this pass's copy of the frame's; a pack, the shell mask (depth before the move)
uniform mat4 InvViewProj;   // the frame's, relative to the camera
uniform vec3 CameraRel;     // the camera relative to the paint's origin
uniform float FloorY;       // the floor's top relative to the origin
uniform vec4 Mist;          // style (1 realistic), evolved, the shell's marker in use (a pack), 0
uniform vec4 MistLattice;   // the pattern's lattice offset at the origin: x fraction, z fraction, x integer, z integer
uniform vec2 MistDrift;     // the classic pattern's drift in blocks (0.3 t, 0.12 t)
uniform int MarkerA;        // the depth bits of the shell, and of its read-back
uniform int MarkerB;
uniform vec2 DepthSize;     // the depth's extent in its texture, in texels (read texel by texel: the marker is bits)

in vec2 texCoord;
out vec4 fragColor;

const float MIST_H = 1.4;
const float MIST_RHO = 0.006;
const float MIST_CAP = 0.22;
const float MIST_FAR = 120.0;
const float MIST_PAT_FAR = 90.0;
const float STEP_CLASSIC = 0.036;
const vec3 MIST_TONE = vec3(205.0, 184.0, 242.0) / 255.0;
const vec3 MIST_WARM = vec3(244.0, 184.0, 200.0) / 255.0;
const vec3 S_DIR = vec3(-0.0, 0.3420201433, -0.9396926208);
const float HG_G = 0.55;
const float PAT_MAX = 1.95;       // the pattern's largest value (0.15 + 1.8)
const float FAINT_REAL = 0.002;   // under half a level on the mist's tone: not drawn

float hash2(int ix, int iy, int seed) {
    uint h = uint(ix) * 374761393u + uint(iy) * 668265263u + uint(seed) * 2147483647u;
    h = (h ^ (h >> 13u)) * 1274126177u;
    h = h ^ (h >> 16u);
    return float(h & 0xFFFFFFu) / 16777216.0;
}

float ss(float e0, float e1, float x) {
    float t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

// value noise at (x, y) + an integer lattice offset (ox, oy): the world's lattice, whatever the origin
float vnoiseAt(float x, float y, int ox, int oy, int seed) {
    float xf = floor(x);
    float yf = floor(y);
    int x0 = int(xf) + ox;
    int y0 = int(yf) + oy;
    float fx = x - xf;
    float fy = y - yf;
    float ux = fx * fx * (3.0 - 2.0 * fx);
    float uy = fy * fy * (3.0 - 2.0 * fy);
    float a = hash2(x0, y0, seed);
    float b = hash2(x0 + 1, y0, seed);
    float c = hash2(x0, y0 + 1, seed);
    float e = hash2(x0 + 1, y0 + 1, seed);
    return (a * (1.0 - ux) + b * ux) * (1.0 - uy) + (c * (1.0 - ux) + e * ux) * uy;
}

float fbmAt(float x, float y, int ox, int oy, int seed, int octaves) {
    float s = 0.0;
    float a = 0.5;
    float norm = 0.0;
    for (int o = 0; o < 4; o++) {
        if (o >= octaves) break;
        int f = 1 << o;
        s += a * vnoiseAt(x * float(f), y * float(f), ox * f, oy * f, seed + 17 * o);
        norm += a;
        a *= 0.5;
    }
    return s / norm;
}

// the pattern at a point relative to the origin; x and z here already carry the lattice's fractions
float pattern(vec3 p, bool real) {
    int ox = int(MistLattice.z);
    int oz = int(MistLattice.w);
    float x;
    float z;
    if (real) {
        x = p.x * 0.045 + MistLattice.x;
        z = p.z * 0.11 + MistLattice.y;
    } else {
        x = floor((p.x - MistDrift.x) * 2.0) * 0.5 * 0.045 + MistLattice.x;
        z = floor((p.z - MistDrift.y) * 2.0) * 0.5 * 0.11 + MistLattice.y;
    }
    float n = fbmAt(x, z, ox, oz, 211, real ? 4 : 3);
    return 0.15 + 1.8 * ss(0.35, 0.75, n);
}

bool isMarked(float depth) {
    uint bits = floatBitsToUint(depth);
    return bits == uint(MarkerA) || bits == uint(MarkerB);
}

void main() {
    if (CameraRel.y <= FloorY) discard;
    vec4 farP = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 d = normalize(farP.xyz / farP.w);
    float depth = texelFetch(Sampler0, clamp(ivec2(texCoord * DepthSize), ivec2(0), ivec2(DepthSize) - 1), 0).r;
    float sEnd = MIST_FAR;
    if (depth < 1.0 && !(Mist.z > 0.5 && isMarked(depth))) {
        vec4 hit = InvViewProj * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        sEnd = length(hit.xyz / hit.w);
    }
    float y0 = CameraRel.y - FloorY;
    if (d.y < -1e-5) sEnd = min(sEnd, (FloorY - CameraRel.y) / min(d.y, -1e-5));
    sEnd = min(sEnd, MIST_FAR);
    float k = -d.y / MIST_H;
    float base = MIST_RHO * exp(-y0 / MIST_H);
    float tau = abs(k) < 1e-4 ? base * sEnd : base * (exp(clamp(k * sEnd, -50.0, 50.0)) - 1.0) / k;
    bool real = Mist.x > 0.5;
    // the pattern costs most: skip it where even its largest value leaves nothing to draw
    if (1.0 - exp(-tau * PAT_MAX) < (real ? FAINT_REAL : STEP_CLASSIC)) discard;
    float sPat = min(sEnd, MIST_PAT_FAR);
    float pat = 0.65 * pattern(CameraRel + d * sPat, real) + 0.35 * pattern(CameraRel + d * (0.5 * sPat), real);
    float a = min(1.0 - exp(-tau * pat), MIST_CAP);
    vec3 tone = MIST_TONE;
    if (!real) {
        a = floor(a / STEP_CLASSIC) * STEP_CLASSIC;
    } else if (Mist.y > 0.5) {
        float mu = clamp(dot(d, S_DIR), -1.0, 1.0);
        float g2 = HG_G * HG_G;
        float hg = (1.0 - g2) / pow(1.0 + g2 - 2.0 * HG_G * mu, 1.5) / ((1.0 - g2) / pow(1.0 - HG_G, 3.0));
        float warm = clamp(hg, 0.0, 1.0);
        tone = MIST_TONE * (1.0 - 0.35 * warm) + MIST_WARM * (0.35 * warm);
    }
    if (a <= 0.0) discard;
    fragColor = vec4(tone, a);
}
