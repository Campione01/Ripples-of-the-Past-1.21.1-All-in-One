// The realistic soul clouds' noise (SoulRealNoise, a tileable 64^3 volume: R Perlin-Worley billows, G and B inverted
// Worley erosion, A the swirl) and where a point of a soul's cloud reads it (needs soul_common.glsl).

uniform sampler3D Noise;

const float R_SCALE = 0.18 / 4.0;
const float G_SCALE = 0.62 / 6.0;
const float B_SCALE = 1.6 / 10.0;
const float RISE_R = 0.006;
const float NOISE_TWIST = 0.1;
const float SWIRL = 0.32;
const float G_LO = 0.30;
const float G_HI = 0.70;
const float B_LO = 0.25;
const float B_HI = 0.75;
const float E_G = 0.62;
const float E_B = 0.40;

// how far the noise is turned about the axis at a height (cos, sin): by the clock, and below the base by the skirt's
// twist
vec2 noiseTurn(Shot s, float y) {
    float angle = s.turn + NOISE_TWIST * max(s.crown - BASE_BELOW - y, 0.0);
    return vec2(cos(angle), sin(angle));
}

// the noise's coordinates of a point: turned, risen with the clock, offset by the soul's seed
vec3 coords(Shot s, vec3 p, float scale, float rise, vec2 turn) {
    return (vec3(p.x * turn.x - p.z * turn.y, p.y - s.crown - rise, p.x * turn.y + p.z * turn.x) + s.offset) * scale;
}

vec4 noiseAt(vec3 q) {
    return textureLod(Noise, q, 0.0);
}

// the middle and the fine erosion at a point, their coordinates bent by the swirl (the billows' A there), each channel
// stretched to its full range
float erosionAt(Shot s, vec3 p, float swirl) {
    vec2 turn = noiseTurn(s, p.y);
    float ang = 2.0 * PI * swirl;
    vec3 po = p + SWIRL * vec3(cos(ang), 1.2 * (swirl - 0.5), sin(ang));
    float ng = noiseAt(coords(s, po, G_SCALE, 1.4 * RISE_R * s.clock, turn)).g;
    float nb = noiseAt(coords(s, po, B_SCALE, 2.2 * RISE_R * s.clock, turn)).b;
    float g = clamp((ng - G_LO) / (G_HI - G_LO), 0.0, 1.0);
    float b = clamp((nb - B_LO) / (B_HI - B_LO), 0.0, 1.0);
    return E_G * (1.0 - g) * (1.0 - g) + E_B * (1.0 - b) * (1.0 - b);
}
