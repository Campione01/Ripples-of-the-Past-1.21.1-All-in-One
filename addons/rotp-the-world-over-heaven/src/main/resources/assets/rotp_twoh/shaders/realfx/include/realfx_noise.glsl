// realfx_noise: the shared 64^3 noise (CANON-FX.md 12.3; RealFxTables bakes it the same way as realfx.noise_texture:
// value noise on a 16^3 lattice, quintic between lattice points, 16-bit, REPEAT, trilinear), its fbm and the
// interleaved gradient noise that jitters every ray march. The formulas are realfx.py's.

uniform sampler3D Noise;

const vec3 REALFX_OCT1 = vec3(17.3, 5.1, 29.7);
const vec3 REALFX_OCT2 = vec3(41.9, 23.3, 7.7);
const vec3 REALFX_OCT3 = vec3(11.1, 37.9, 53.3);

// one trilinear sample at p in texel units
float tex3(vec3 p) {
    return texture(Noise, p / 64.0).r;
}

// fbm of p in noise features (1.0 = one lattice cell = 4 texels): octaves x2.03, gains 0.5, result in [0, 1]
float fbm1(vec3 p) {
    return tex3(p * 4.0);
}

float fbm2(vec3 p) {
    p *= 4.0;
    return (tex3(p) + 0.5 * tex3(p * 2.03 + REALFX_OCT1)) / 1.5;
}

float fbm3(vec3 p) {
    p *= 4.0;
    return (tex3(p) + 0.5 * tex3(p * 2.03 + REALFX_OCT1) + 0.25 * tex3(p * 4.1209 + REALFX_OCT2)) / 1.75;
}

float fbm4(vec3 p) {
    p *= 4.0;
    return (tex3(p) + 0.5 * tex3(p * 2.03 + REALFX_OCT1) + 0.25 * tex3(p * 4.1209 + REALFX_OCT2)
            + 0.125 * tex3(p * 8.365427 + REALFX_OCT3)) / 1.875;
}

// interleaved gradient noise (Jimenez) of a target pixel
float ign(vec2 fragCoord) {
    vec2 p = floor(fragCoord);
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}
