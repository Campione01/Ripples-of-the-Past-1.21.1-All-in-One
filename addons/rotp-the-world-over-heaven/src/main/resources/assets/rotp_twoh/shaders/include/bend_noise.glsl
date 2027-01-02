// Gradient noise as BendNoise has it, about -0.7 to 0.7, one bump to a unit.

float noiseCorner(ivec2 cell, vec2 off, int seed) {
    uint h = uint(cell.x) * 374761393u + uint(cell.y) * 668265263u + uint(seed) * 1274126177u;
    h = (h ^ (h >> 13)) * 1274126177u;
    float angle = float((h ^ (h >> 16)) & 0xffffu) / 65536.0 * 6.283185307179586;
    return cos(angle) * off.x + sin(angle) * off.y;
}

float noise(vec2 p, int seed) {
    ivec2 cell = ivec2(floor(p));
    vec2 f = p - vec2(cell);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float low = mix(noiseCorner(cell, f, seed), noiseCorner(cell + ivec2(1, 0), f - vec2(1.0, 0.0), seed), u.x);
    float high = mix(noiseCorner(cell + ivec2(0, 1), f - vec2(0.0, 1.0), seed),
        noiseCorner(cell + ivec2(1, 1), f - vec2(1.0), seed), u.x);
    return mix(low, high, u.y);
}
