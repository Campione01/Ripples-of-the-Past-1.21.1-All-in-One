// rain_hash: the drops of the own rain, line for line OwnRainDrops (the contract keeps the constants equal). Drop i
// of a zone falls from its start under the Stand to the floor below, and takes a new place on every fall.

const float SPEED = 7.0;
const float EXPOSURE = 0.0625;
const uint H_SEED = 0x9E3779B1u;
const uint H_DROP = 0x85EBCA77u;
const uint H_CYCLE = 0xC2B2AE3Du;
const uint H_MIX_1 = 0x7FEB352Du;
const uint H_MIX_2 = 0x846CA68Bu;
const uint PHASE_CYCLE = 0x7FFFFFFFu;
const float ZONE_R = 2.98;
const float CURTAIN_EDGE = 1.7;
const float SHIELD_REACH = 1.95;
const float SHIELD_HALF_ARC = 59.0;
const float DROP_REACH = 0.12;
const int SHAPE_LIGHT = 0;
const int SHAPE_HEAVY = 1;
const int SHAPE_CURTAIN = 2;
const int SHAPE_SHIELD = 3;
const int SHAPE_BURST = 4;
const int SHAPE_DROP = 5;

uint rmix(uint h, uint k) {
    uint x = h + k * H_SEED;
    x ^= x >> 16u;
    x *= H_MIX_1;
    x ^= x >> 15u;
    x *= H_MIX_2;
    x ^= x >> 16u;
    return x;
}

uint rhash(uint seed, uint i, uint cycle) {
    return rmix(seed * H_SEED + i * H_DROP + cycle * H_CYCLE, 0u);
}

float unit(uint h) {
    return float(h >> 8u) / 16777216.0;
}

float falloff(float r, float core, float edge) {
    if (r <= core) return 1.0;
    float t = min((r - core) / (3.0 - core), 1.0);
    return 1.0 + (edge - 1.0) * t;
}

// RainColumns.weight
float shapeWeight(int shape, float r) {
    if (shape == SHAPE_LIGHT) return falloff(r, 1.35, 0.55);
    if (shape == SHAPE_HEAVY) return falloff(r, 1.6, 0.85);
    if (shape == SHAPE_CURTAIN) return r > CURTAIN_EDGE ? 0.9 : 0.4;
    if (shape == SHAPE_SHIELD) return 0.8;
    return 1.0;
}

float maxWeight(int shape) {
    if (shape == SHAPE_CURTAIN) return 0.9;
    if (shape == SHAPE_SHIELD) return 0.8;
    return 1.0;
}

float diskRadius(int shape, uint i, float u) {
    float radius = shape == SHAPE_BURST ? 1.0 : shape == SHAPE_DROP ? DROP_REACH : ZONE_R;
    if (shape == SHAPE_CURTAIN && (i & 3u) != 0u) {
        return sqrt(CURTAIN_EDGE * CURTAIN_EDGE + u * (ZONE_R * ZONE_R - CURTAIN_EDGE * CURTAIN_EDGE));
    }
    if (shape == SHAPE_CURTAIN) return CURTAIN_EDGE * sqrt(u);
    return radius * sqrt(u);
}

// where drop i lands on one fall (offset from the Stand) in a zone `size` times a person-sized user's; false when it
// sits that fall out
bool placeDrop(int shape, uint seed, uint i, uint cycle, float yawDeg, float size, out vec2 d) {
    uint h = rhash(seed, i, cycle);
    float a = unit(h);
    float b = unit(rmix(h, 1u));
    float c = unit(rmix(h, 2u));
    float r;
    if (shape == SHAPE_SHIELD) {
        r = SHIELD_REACH * sqrt(a);
        float yaw = radians(yawDeg + (b * 2.0 - 1.0) * SHIELD_HALF_ARC);
        d = vec2(-sin(yaw), cos(yaw)) * r;
    } else {
        r = diskRadius(shape, i, a);
        float angle = b * 6.283185307;
        d = vec2(cos(angle), sin(angle)) * r;
    }
    d *= size;
    return !(c * maxWeight(shape) > shapeWeight(shape, r));
}

// drop i now: its fall's number and how far down it is (0 at the start, 1 at the floor)
void dropClock(uint seed, uint i, float seconds, float fall, float speed, out int cycle, out float f, out float period) {
    period = max(fall, 0.25) / (SPEED * speed);
    float u = seconds / period + unit(rhash(seed, i, PHASE_CYCLE));
    float k = floor(u);
    cycle = int(k);
    f = u - k;
}
