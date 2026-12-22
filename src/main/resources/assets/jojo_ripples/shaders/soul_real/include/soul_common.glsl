// The realistic soul clouds' shared inputs: the frame's camera (positions relative to it), the scene's depth copies
// (SceneDepth) and the values of each soul drawn (SoulRealLook.pack; the slots below are SoulRealLook.Slot's).

uniform mat4 InvViewProj;
uniform vec2 FrameSize;
uniform vec2 DepthExtent;
uniform float PixelAngle;
uniform sampler2D DepthA;
uniform sampler2D DepthB;
uniform vec4 Soul[54];
uniform int Souls;

#define SOUL_VEC4S 27
#define SLOT_AXIS 0
#define SLOT_CROWN 3
#define SLOT_LOW 4
#define SLOT_SEED 5
#define SLOT_CLOCK 6
#define SLOT_NIGHT 7
#define SLOT_COVERAGE 8
#define SLOT_ERODE 9
#define SLOT_OPENING 10
#define SLOT_SKIRT 11
#define SLOT_WISPS 12
#define SLOT_WISP_HEAD 13
#define SLOT_KEY 14
#define SLOT_PORTAL 15
#define SLOT_SOUL 16
#define SLOT_CORE 17
#define SLOT_GLOW 18
#define SLOT_CONE 19
#define SLOT_FILAMENT 20
#define SLOT_RETRACT 21
#define SLOT_GROUND 22
#define SLOT_FLASH 23
#define SLOT_REACH 24
#define SLOT_KEY_DIR 29
#define SLOT_NOISE_OFFSET 32
#define SLOT_NOISE_TURN 35
#define SLOT_PHASES 36
#define SLOT_PEAK_TURN 39
#define SLOT_LONG_FILAMENTS 40
#define SLOT_SLANT 41
#define SLOT_WALLS 42
#define SLOT_OUT 44
#define SLOT_UP 47
#define SLOT_ANCHOR 50
#define SLOT_SOUL_LIGHT_AT 52
#define SLOT_GLOW_AT 54
#define SLOT_FLASH_Y 56
#define SLOT_GROUND_AT 57
#define SLOT_BEAM_FOOT 60
#define SLOT_BEAM 62
#define SLOT_BEAM_TOP 64
#define SLOT_BEAM_WIDTHS 65
#define SLOT_PATH 67
#define SLOT_FILAMENTS 76
#define SLOT_RISE 106
#define SLOT_FILAMENTS_OUT 107
// the grids round each soul (shape.fsh, light.fsh): SHAPE_SIDE texels across the box, SHAPE_LAYERS layers from under
// the box to its top; held as a 2D atlas, a tile a layer, SHAPE_TILES tiles a row, soul 0's rows then soul 1's
#define SHAPE_SIDE 64
#define SHAPE_LAYERS 64
#define SHAPE_TILES 8

const float PI = 3.14159265358979;
const float NO_SURFACE = 1.0e4;
// nearer than this in the copy with the hand, and in front of the opaque scene: the hand (under a shader pack)
const float HAND = 0.8;
const vec3 REC709 = vec3(0.2126, 0.7152, 0.0722);

// the cloud's box: a cylinder round the axis from under everything the cloud has there (s.low) to above the crown
const float BOX_R = 7.8;
const float BOX_ABOVE = 4.2;
// the cloud's flat base under the crown
const float BASE_BELOW = 1.3;
// nearer to the eye than the first nothing of an ascension's clouds or light shows, from the second on all of it
const float NEAR_EYE_CLEAR = 1.6;
const float NEAR_EYE_FULL = 3.2;

// One soul's values. Its cloud stands upright in a frame of its own: x out along the soul's way, y up the crown's axis,
// z across; axis is that frame's origin from the camera. A descent's (slant 0) is the world's, on the ground at the
// body; an ascension's leans with its crown, and what lies along its way (the place of death, the soul, the light's
// column) has z = 0 there.
struct Shot {
    vec3 axis;
    float crown;
    float low;
    float seed;
    float clock;
    float night;
    float coverage;
    float erode;
    float opening;
    float skirt;
    float wisps;
    float wispHead;
    float key;
    float portal;
    float soul;
    float core;
    float glow;
    float cone;
    float filament;
    float retract;
    float ground;
    float flash;
    float reach[5];
    float longFilaments;
    vec3 keyDir;
    vec3 offset;
    float turn;
    vec3 phases;
    float peakTurn;
    int index;
    float slant;
    vec2 walls;
    vec3 out_;
    vec3 up;
    vec2 anchor;
    vec2 soulLightAt;
    vec2 glowAt;
    float flashY;
    vec3 groundAt;
    vec2 beamFoot;
    vec2 beam;
    float beamTop;
    vec2 beamWidths;
    float rise;
    float filamentsOut;
};

float soulValue(int i, int slot) {
    return Soul[i * SOUL_VEC4S + slot / 4][slot - (slot / 4) * 4];
}

vec2 soulVec2(int i, int slot) {
    return vec2(soulValue(i, slot), soulValue(i, slot + 1));
}

vec3 soulVec3(int i, int slot) {
    return vec3(soulValue(i, slot), soulValue(i, slot + 1), soulValue(i, slot + 2));
}

Shot shotOf(int i) {
    Shot s;
    s.axis = soulVec3(i, SLOT_AXIS);
    s.crown = soulValue(i, SLOT_CROWN);
    s.low = soulValue(i, SLOT_LOW);
    s.seed = soulValue(i, SLOT_SEED);
    s.clock = soulValue(i, SLOT_CLOCK);
    s.night = soulValue(i, SLOT_NIGHT);
    s.coverage = soulValue(i, SLOT_COVERAGE);
    s.erode = soulValue(i, SLOT_ERODE);
    s.opening = soulValue(i, SLOT_OPENING);
    s.skirt = soulValue(i, SLOT_SKIRT);
    s.wisps = soulValue(i, SLOT_WISPS);
    s.wispHead = soulValue(i, SLOT_WISP_HEAD);
    s.key = soulValue(i, SLOT_KEY);
    s.portal = soulValue(i, SLOT_PORTAL);
    s.soul = soulValue(i, SLOT_SOUL);
    s.core = soulValue(i, SLOT_CORE);
    s.glow = soulValue(i, SLOT_GLOW);
    s.cone = soulValue(i, SLOT_CONE);
    s.filament = soulValue(i, SLOT_FILAMENT);
    s.retract = soulValue(i, SLOT_RETRACT);
    s.ground = soulValue(i, SLOT_GROUND);
    s.flash = soulValue(i, SLOT_FLASH);
    for (int k = 0; k < 5; k++) {
        s.reach[k] = soulValue(i, SLOT_REACH + k);
    }
    s.longFilaments = soulValue(i, SLOT_LONG_FILAMENTS);
    s.keyDir = soulVec3(i, SLOT_KEY_DIR);
    s.offset = soulVec3(i, SLOT_NOISE_OFFSET);
    s.turn = soulValue(i, SLOT_NOISE_TURN);
    s.phases = soulVec3(i, SLOT_PHASES);
    s.peakTurn = soulValue(i, SLOT_PEAK_TURN);
    s.index = i;
    s.slant = soulValue(i, SLOT_SLANT);
    s.walls = soulVec2(i, SLOT_WALLS);
    s.out_ = soulVec3(i, SLOT_OUT);
    s.up = soulVec3(i, SLOT_UP);
    s.anchor = soulVec2(i, SLOT_ANCHOR);
    s.soulLightAt = soulVec2(i, SLOT_SOUL_LIGHT_AT);
    s.glowAt = soulVec2(i, SLOT_GLOW_AT);
    s.flashY = soulValue(i, SLOT_FLASH_Y);
    s.groundAt = soulVec3(i, SLOT_GROUND_AT);
    s.beamFoot = soulVec2(i, SLOT_BEAM_FOOT);
    s.beam = soulVec2(i, SLOT_BEAM);
    s.beamTop = soulValue(i, SLOT_BEAM_TOP);
    s.beamWidths = soulVec2(i, SLOT_BEAM_WIDTHS);
    s.rise = soulValue(i, SLOT_RISE);
    s.filamentsOut = soulValue(i, SLOT_FILAMENTS_OUT);
    return s;
}

// a direction, or a point from the axis' origin, in the soul's frame
vec3 turned(Shot s, vec3 v) {
    return vec3(dot(v, s.out_), dot(v, s.up), dot(v, cross(s.out_, s.up)));
}

// how much of an ascension's clouds and light shows at a distance from the eye; a descent's all
float nearEye(Shot s, float away) {
    return s.slant > 0.0 ? smoothstep(NEAR_EYE_CLEAR, NEAR_EYE_FULL, away) : 1.0;
}

// where a ray passes the light's column (how far along the ray, how far off its middle line, how far up it from its
// foot) and how squarely it crosses it
vec4 pastBeam(Shot s, vec3 eye, vec3 d) {
    vec3 beam = vec3(s.beam, 0.0);
    vec3 from = eye - vec3(s.beamFoot, 0.0);
    vec3 dAcross = d - dot(d, beam) * beam;
    vec3 fromAcross = from - dot(from, beam) * beam;
    float across = max(length(dAcross), 1.0e-4);
    float t = -dot(fromAcross, dAcross) / (across * across);
    return vec4(t, length(fromAcross + dAcross * t), dot(from + d * t, beam), across);
}

// the heights a soul's grids span
vec2 shapeSpan(Shot s) {
    return vec2(s.low - 0.5, s.crown + BOX_ABOVE);
}

// the atlas texel at the corner of a soul's layer
vec2 tileOf(int soul, int layer) {
    int row = layer / SHAPE_TILES;
    return vec2(float(layer - row * SHAPE_TILES), float(row + soul * (SHAPE_LAYERS / SHAPE_TILES))) * float(SHAPE_SIDE);
}

// a grid at a point of the soul's frame, between the middles of its texels (0 outside the box)
vec4 gridAt(sampler2D grid, Shot s, vec3 p) {
    vec2 span = shapeSpan(s);
    vec3 q = vec3(p.xz / (2.0 * BOX_R) + 0.5, (p.y - span.x) / (span.y - span.x));
    if (any(lessThan(q, vec3(0.0))) || any(greaterThan(q, vec3(1.0)))) {
        return vec4(0.0);
    }
    // held half a texel inside the tile, so that no other layer blends in
    vec2 xy = clamp(q.xy * float(SHAPE_SIDE), 0.5, float(SHAPE_SIDE) - 0.5);
    float z = clamp(q.z * float(SHAPE_LAYERS) - 0.5, 0.0, float(SHAPE_LAYERS - 1));
    int z0 = int(z);
    int z1 = min(z0 + 1, SHAPE_LAYERS - 1);
    vec2 atlas = vec2(float(SHAPE_SIDE * SHAPE_TILES), float(2 * SHAPE_SIDE * (SHAPE_LAYERS / SHAPE_TILES)));
    vec4 a = textureLod(grid, (tileOf(s.index, z0) + xy) / atlas, 0.0);
    vec4 b = textureLod(grid, (tileOf(s.index, z1) + xy) / atlas, 0.0);
    return mix(a, b, z - float(z0));
}

bool insideBox(Shot s, vec3 p) {
    vec3 q = turned(s, p - s.axis);
    return dot(q.xz, q.xz) < BOX_R * BOX_R && q.y > s.low - 0.5 && q.y < s.crown + BOX_ABOVE;
}

struct Ray {
    vec3 o;
    vec3 d;
};

// the ray through a frame pixel (0 to FrameSize), from the near plane
Ray rayAt(vec2 pixel) {
    vec2 ndc = pixel / FrameSize * 2.0 - 1.0;
    vec4 n = InvViewProj * vec4(ndc, -1.0, 1.0);
    vec4 f = InvViewProj * vec4(ndc, 1.0, 1.0);
    vec3 a = n.xyz / n.w;
    return Ray(a, normalize(f.xyz / f.w - a));
}

// the point a depth copy holds at a frame pixel; w = 0 where it holds the sky
vec4 surfacePoint(sampler2D depth, vec2 pixel) {
    vec2 uv = pixel / FrameSize;
    float raw = texture(depth, uv * DepthExtent).r;
    if (raw >= 1.0) {
        return vec4(0.0);
    }
    vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, raw * 2.0 - 1.0, 1.0);
    return vec4(p.xyz / p.w, 1.0);
}

float distanceTo(vec4 point, Ray ray) {
    return point.w == 0.0 ? NO_SURFACE : min(length(point.xyz - ray.o), NO_SURFACE);
}

// Where a pixel's ray stops: the opaque scene (a, the pixel's point in DepthA), or a nearer translucent surface inside
// a drawn cloud's box (the soul's form, which the clouds behind it must not cover); 0 on the hand.
float stopAt(vec2 pixel, Ray ray, vec4 a) {
    vec4 b = surfacePoint(DepthB, pixel);
    float za = distanceTo(a, ray);
    float zb = distanceTo(b, ray);
    if (zb < za - 0.05) {
        if (zb < HAND) {
            return 0.0;
        }
        for (int i = 0; i < Souls; i++) {
            if (insideBox(shotOf(i), b.xyz)) {
                return zb;
            }
        }
    }
    return za;
}
