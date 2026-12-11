// realfx_light: light and colour (CANON-FX.md 12.3): the sky's light at the effect (RealFxLight), the blackbody table,
// Henyey-Greenstein, the emission's saturation and the soft clip of the composite (the black hole's), display <-> linear.

uniform vec3 SunDir;        // toward the sun (or the moon at night)
uniform vec3 SunColor;      // its light, linear
uniform vec3 Ambient;       // the sky's light, linear
uniform sampler2D Blackbody; // 512 x 1: rgb with the largest channel 1, x = log T over [log 500, log 80000]

const float REALFX_PI = 3.14159265;
const vec3 REALFX_LUMA = vec3(0.2126, 0.7152, 0.0722);
const float REALFX_EMIT_SATURATION = 1.25;

vec3 toLin(vec3 c) {
    return pow(clamp(c, 0.0, 1.0), vec3(2.2));
}

vec3 toDisplay(vec3 c) {
    return pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2));
}

vec3 blackbody(float kelvin) {
    float x = (log(clamp(kelvin, 500.0, 80000.0)) - log(500.0)) / (log(80000.0) - log(500.0));
    return texture(Blackbody, vec2((x * 511.0 + 0.5) / 512.0, 0.5)).rgb;
}

float hg(float cosTheta, float g) {
    return (1.0 - g * g) / (4.0 * REALFX_PI * pow(1.0 + g * g - 2.0 * g * cosTheta, 1.5));
}

// the film-like response of the emission's colour (luminance kept)
vec3 saturateEmission(vec3 e) {
    float l = dot(e, REALFX_LUMA);
    return max(vec3(l) + (e - vec3(l)) * REALFX_EMIT_SATURATION, vec3(0.0));
}

// emission into the room the image leaves: out = c + (1 - c)(1 - exp(-E / (1 - c)))
vec3 softAdd(vec3 base, vec3 e) {
    vec3 b = clamp(base, 0.0, 1.0);
    return b + (1.0 - b) * (1.0 - exp(-e / max(1.0 - b, vec3(1.0e-4))));
}

// a puff of smoke or dust lit by the sky: light from the sun side, half wrapped (realfx.sprite)
vec3 skyLit(vec3 albedo) {
    return albedo * (Ambient + SunColor * (0.5 + 0.5 * max(0.0, SunDir.y)) * 0.6);
}
