// The bloom's threshold and the tone curve of the realistic soul clouds (needs soul_common.glsl), as
// tools/preview_realistic.py prefilter() and tone().

const float THRESHOLD = 1.25;
const float KNEE = 0.25;
const float SHOULDER = 0.6;
const vec3 TONE_IVORY = vec3(1.00, 0.99, 0.94);

// what passes the bloom's threshold, with a soft knee
vec3 prefilter(vec3 c) {
    float lum = dot(c, REC709);
    float soft = clamp(lum - THRESHOLD + KNEE, 0.0, 2.0 * KNEE);
    soft = soft * soft / (4.0 * KNEE + 1.0e-5);
    return c * max(max(soft, lum - THRESHOLD) / max(lum, 1.0e-5), 0.0);
}

float maxOf(vec3 c) {
    return max(c.r, max(c.g, c.b));
}

// light above 1 brought down along a shoulder, the brightest gold turned toward ivory instead of clipping a channel:
// luminance first, then as much of the colour as still fits
vec3 tone(vec3 c) {
    float lum = dot(c, REC709);
    float lt = lum < SHOULDER ? lum
            : SHOULDER + (1.0 - SHOULDER) * (1.0 - exp(-(lum - SHOULDER) / (1.0 - SHOULDER)));
    vec3 c1 = c * (lt / max(lum, 1.0e-6));
    vec3 ivory = TONE_IVORY * (lt / dot(TONE_IVORY, REC709));
    float mx = maxOf(c1);
    float need = clamp((mx - 1.0) / max(mx - maxOf(ivory), 1.0e-6), 0.0, 1.0);
    float k = max(need, 0.55 * smoothstep(0.8, 1.0, lt));
    return clamp(c1 + (ivory - c1) * k, 0.0, 1.0);
}

vec3 screen(vec3 a, vec3 b) {
    return 1.0 - (1.0 - a) * (1.0 - b);
}
