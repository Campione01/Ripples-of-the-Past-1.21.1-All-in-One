// rain_noise: our own value noise for the wet patches (periodic over 256 blocks, so the camera offset can wrap) and the
// ring ripples of drops landing on wet ground. Needs rain_hash.

uniform vec3 NoiseCam;      // the camera's position modulo 256 blocks

float latticeValue(vec2 c, float period) {
    vec2 m = mod(c, period);
    uint x = uint(int(m.x));
    uint y = uint(int(m.y));
    return unit(rmix(x * 0x8DA6B343u ^ y * 0xD8163841u, 7u));
}

float valueNoise(vec2 x, float period) {
    vec2 i = floor(x);
    vec2 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    float a = latticeValue(i, period);
    float b = latticeValue(i + vec2(1.0, 0.0), period);
    float c = latticeValue(i + vec2(0.0, 1.0), period);
    float d = latticeValue(i + vec2(1.0, 1.0), period);
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

// the pack-style patch sum: fine noise plus three times a coarse one (0 to 4)
float patchNoise(vec2 worldXz) {
    return valueNoise(worldXz * 5.0, 1280.0) + 3.0 * valueNoise(worldXz * 0.375, 96.0);
}

// rings from drops landing on 0.3 m cells, one per cell every 0.4 / rate seconds, growing to 0.12 m over 0.5 s;
// the normal's tilt in xz
vec2 ripples(vec2 worldXz, float seconds, float rate) {
    vec2 tilt = vec2(0.0);
    if (rate <= 0.0) return tilt;
    vec2 cell = floor(worldXz / 0.3);
    float period = 0.4 / max(rate, 0.05);
    for (int dz = -1; dz <= 1; dz++) {
        for (int dx = -1; dx <= 1; dx++) {
            vec2 c = cell + vec2(float(dx), float(dz));
            vec2 m = mod(c, 4096.0);
            uint h = rmix(uint(int(m.x)) * 0x27D4EB2Fu ^ uint(int(m.y)) * 0x165667B1u, 11u);
            vec2 centre = (c + vec2(unit(h), unit(rmix(h, 1u)))) * 0.3;
            float age = fract(seconds / period + unit(rmix(h, 2u))) * period;
            if (age >= 0.5) continue;
            vec2 off = worldXz - centre;
            float dist = length(off);
            float ring = exp(-pow((dist - 0.12 * age / 0.5) / 0.015, 2.0)) * (1.0 - age / 0.5);
            if (dist > 1.0e-4) tilt += off / dist * ring;
        }
    }
    return tilt;
}
