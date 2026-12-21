// One soul's ring cloud of gold and the light in the air round it, marched along a ray (needs soul_common.glsl).
//
// The shape (soul_shape.glsl) is read from the shape grid baked this frame (shape.fsh) and eaten at its surface by
// inverted Worley noise at every sample. Three lights reach it, each through its own shadow march: a light from heaven
// fixed in the world (azimuth from the soul's seed), the light in the opening and the soul's; the first steps of each
// with the full erosion, the far ones from the light grid (light.fsh). Four octaves of multiple scattering shift it
// from pale gold to amber; each step is integrated analytically. Techniques: Schneider and Vos (SIGGRAPH 2015, 2017)
// and Schneider (Nubis, 2022, 2023) for the noise, the profile and the erosion; Hillaire (SIGGRAPH 2016) for the step
// integration; Wrenninge, Kulla and Lundqvist (SIGGRAPH 2013 talk) for the octaves. Every number follows
// tools/preview_realistic.py, the approved offline prototype.

#include "soul_shape.glsl"

// the shape grid (shape.fsh)
uniform sampler2D Shape;
// the far shadow steps' optical depth toward the key light, the opening's and the soul's (light.fsh)
uniform sampler2D Light;
// the erosion's mean over the noise, which the far shadow steps take instead of sampling it
uniform float ErosionMean;

const float GAIN_LOW = 8.0;
const float GAIN_TOP = 24.0;
const float SIGMA_T = 3.2;

const float STEP = 0.15;
const int MAX_STEPS = 64;
const float SKIP_BELOW = -0.5;
const float EARLY = 0.03;

// the GUIDE's golds in linear light: #FFE156 and #F5B82E bound the midtones, two steps on toward #DF9218
const vec3 GOLD_HI = vec3(1.00, 0.75, 0.095);
const vec3 GOLD_LO = vec3(0.91, 0.48, 0.027);
const vec3 GOLD_MID = 0.5 * (GOLD_HI + GOLD_LO);
const vec3 GOLD_DEEP = vec3(0.96, 0.62, 0.06);
const vec3 AMBER = vec3(0.85, 0.40, 0.018);
const vec3 KEY_COLOUR = vec3(1.00, 0.93, 0.74);
// the key light's shadow steps: the first KEY_NEAR with the full erosion at each sample, the rest from the light grid
const float KEY_AT[5] = float[5](0.18, 0.44, 0.90, 1.70, 3.00);
const float KEY_DS[5] = float[5](0.24, 0.36, 0.62, 1.05, 1.55);
const int KEY_NEAR = 2;
// the opening's light (3 steps) and the soul's (2 steps), one after the other; the first of each near
const float POINT_AT[5] = float[5](0.25, 0.70, 1.60, 0.40, 1.20);
const float POINT_DS[5] = float[5](0.35, 0.60, 1.10, 0.60, 1.00);
const float PORTAL_ABOVE = 1.5;
const float PORTAL_R0 = 3.7;
const vec3 PORTAL_COLOUR = vec3(1.00, 0.90, 0.66);
const float SOUL_R0 = 3.2;
const vec3 SOUL_COLOUR = vec3(1.00, 0.78, 0.20);
const vec3 DAY_TOP = GOLD_HI * 0.08;
const vec3 DAY_LOW = GOLD_MID * 0.60;
const vec3 NIGHT_TOP = AMBER * 0.12;
const vec3 NIGHT_LOW = GOLD_MID * 0.55;
const vec3 ALBEDO = vec3(1.00, 0.96, 0.88);
const float AO_FLOOR = 0.6;
const float FORWARD = 0.76;
const float POWDER = 0.72;

const vec3 CREAM = vec3(1.00, 0.98, 0.89);
const vec3 HEAVEN = vec3(1.00, 0.85, 0.45);
const vec3 NIGHT_WARM = vec3(1.00, 0.88, 0.55);
const vec3 SOUL_GLOW = vec3(1.00, 0.84, 0.34);
// the light over the opening: 2.2 of ivory toned into a flat white disc; a halo wider than 1.0 lays a brown haze over
// the night sky in the opening
const float CORE_I = 1.0;
const float CORE_SIGMA = 0.7;
const float HALO_I = 0.12;
const float HALO_SIGMA = 1.0;
const vec3 CORE_GOLD = vec3(1.00, 0.80, 0.36);
const float CONE_I = 0.10;
const float GLOW = 0.65;
const float FLASH = 2.0;

// the cloud's density (0 to 1, times SIGMA_T a block) and how high the point stands in the dome, from the grid's texel
// there; the full erosion only where asked (the march and the near shadow steps)
vec2 density(Shot s, vec3 p, vec4 g, bool full) {
    float p1 = g.x;
    float hf = heightOf(g.y);
    if (p1 <= 0.0) {
        return vec2(0.0, hf);
    }
    float e = full ? erosionAt(s, p, g.z) : ErosionMean;
    float raw = max(0.0, p1 - e * erodeOf(s, g.y) * pow(1.0 - 0.85 * p1, 0.85));
    float gain = GAIN_LOW + (GAIN_TOP - GAIN_LOW) * hf;
    return vec2(pow(clamp(gain * raw, 0.0, 1.0), 1.05 + (0.50 - 1.05) * hf), hf);
}

float densityAt(Shot s, vec3 p, bool full) {
    return density(s, p, gridAt(Shape, s, p), full).x;
}

// Henyey-Greenstein, scaled so that an even spread is 1
float hg(float c, float g) {
    return (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * c, 1.5);
}

// the phase functions of the first three octaves at the cosine c between the ray and the light (the fourth is even)
vec3 phases(float c) {
    return vec3(FORWARD * hg(c, 0.80) + (1.0 - FORWARD) * hg(c, -0.24),
            FORWARD * hg(c, 0.52) + (1.0 - FORWARD) * hg(c, -0.14),
            FORWARD * hg(c, 0.26) + (1.0 - FORWARD) * hg(c, -0.06));
}

// light carried to the eye for each unit of light coming in through optical depth tau, by octaves
vec3 scatter(float tau, float c, vec3 phase) {
    float powderRaw = 1.0 - POWDER * exp(-1.8 * tau);
    float facing = clamp(0.5 * c + 0.5, 0.0, 1.0);
    float powder = powderRaw + (1.0 - powderRaw) * 0.85 * facing * facing;
    vec3 out_ = 0.80 * phase.x * exp(-1.00 * tau) * powder * vec3(1.00, 0.86, 0.38);
    out_ += 0.48 * phase.y * exp(-0.46 * tau) * powder * GOLD_HI;
    out_ += 0.28 * phase.z * exp(-0.22 * tau) * GOLD_DEEP;
    out_ += 0.16 * exp(-0.10 * tau) * AMBER;
    return out_;
}

// where the opening's light (0) or the soul's (1) shines from
vec3 pointLight(Shot s, int light) {
    return vec3(0.0, light == 0 ? s.crown + PORTAL_ABOVE : s.soulLightY, 0.0);
}

// The far shadow steps from a point (the light grid's texel there): toward the key light and toward each point light,
// with the erosion's mean, short of the point light itself.
vec3 farShadow(Shot s, vec3 p) {
    vec3 out_ = vec3(0.0);
    for (int j = KEY_NEAR; j < 5; j++) {
        out_.x += densityAt(s, p + s.keyDir * KEY_AT[j], false) * KEY_DS[j];
    }
    for (int light = 0; light < 2; light++) {
        vec3 to = pointLight(s, light) - p;
        float dist = length(to);
        vec3 l = to / max(dist, 1.0e-4);
        int first = light == 0 ? 0 : 3;
        int count = light == 0 ? 3 : 2;
        for (int j = 1; j < count; j++) {
            float a = POINT_AT[first + j];
            if (a < dist) {
                out_[1 + light] += densityAt(s, p + l * a, false) * POINT_DS[first + j];
            }
        }
    }
    return out_;
}

// the light a point of the cloud sends along the ray: the key light, the opening's and the soul's, each through its own
// shadow march (the near steps here, the far ones from the light grid), and the ambient light, darker low in the dome
vec3 lightAt(Shot s, vec3 p, float hfrac, vec3 view, float jitter, vec3 keyPhase) {
    vec3 out_ = vec3(0.0);
    float spread = 1.0 + 0.3 * (jitter - 0.5);
    vec3 far = gridAt(Light, s, p).rgb;
    if (s.key > 0.0) {
        float tau = far.x;
        for (int j = 0; j < KEY_NEAR; j++) {
            tau += densityAt(s, p + s.keyDir * (KEY_AT[j] * spread), true) * KEY_DS[j];
        }
        out_ += s.key * KEY_COLOUR * scatter(SIGMA_T * tau, dot(view, s.keyDir), keyPhase);
    }
    for (int light = 0; light < 2; light++) {
        float power = light == 0 ? s.portal : s.soul;
        if (power <= 0.0) {
            continue;
        }
        vec3 to = pointLight(s, light) - p;
        float dist = length(to);
        vec3 l = to / max(dist, 1.0e-4);
        int first = light == 0 ? 0 : 3;
        float tau = light == 0 ? far.y : far.z;
        float a = POINT_AT[first] * spread;
        if (a < dist) {
            tau += densityAt(s, p + l * a, true) * POINT_DS[first];
        }
        float r0 = light == 0 ? PORTAL_R0 : SOUL_R0;
        float fall = power / (1.0 + (dist / r0) * (dist / r0));
        float c = dot(view, l);
        out_ += fall * (light == 0 ? PORTAL_COLOUR : SOUL_COLOUR) * scatter(SIGMA_T * tau, c, phases(c));
    }
    vec3 top = mix(DAY_TOP, NIGHT_TOP, s.night);
    vec3 low = mix(DAY_LOW, NIGHT_LOW, s.night);
    out_ += (top + low * (1.0 - hfrac)) * (AO_FLOOR + (1.0 - AO_FLOOR) * hfrac);
    return out_;
}

// where a ray enters and leaves the box's cylinder (t0 > t1 when it misses)
vec2 cylinderHit(vec3 eye, vec3 d, float r, float h0, float h1) {
    float a = max(d.x * d.x + d.z * d.z, 1.0e-9);
    float b = 2.0 * (eye.x * d.x + eye.z * d.z);
    float c = eye.x * eye.x + eye.z * eye.z - r * r;
    float disc = b * b - 4.0 * a * c;
    if (disc <= 0.0) {
        return vec2(1.0, 0.0);
    }
    float sq = sqrt(disc);
    float dy = abs(d.y) > 1.0e-9 ? d.y : 1.0e-9;
    float ya = (h0 - eye.y) / dy;
    float yb = (h1 - eye.y) / dy;
    return vec2(max(max((-b - sq) / (2.0 * a), min(ya, yb)), 0.05), min((-b + sq) / (2.0 * a), max(ya, yb)));
}

// the distance along the ray to its closest approach to c, and how near it passes
vec2 closest(vec3 eye, vec3 d, vec3 c) {
    float t = dot(c - eye, d);
    return vec2(t, length(eye + d * t - c));
}

struct Marched {
    vec3 light;
    float alpha;
    vec3 air;
    float front;
    float at;
};

// One soul's cloud along a ray (eye relative to the soul's ground point on its axis), stopped at the scene: its light
// (premultiplied), its coverage, the light shining in the air seen through it, where its front lies, and where along
// the ray it lies, to be put in order with another: its first sample of cloud, or where the ray passes its axis (its
// lights in the air) when it meets none.
Marched march(Shot s, vec3 eye, vec3 d, float stop, float jitter, float jitter2) {
    float low = boxLow(s);
    vec2 span = cylinderHit(eye, d, BOX_R, low, s.crown + BOX_ABOVE);
    float t0 = span.x;
    float t1 = min(span.y, stop);
    bool live = t1 > t0;
    vec3 l = vec3(0.0);
    float tr = 1.0;
    float front = NO_SURFACE;
    float first = NO_SURFACE;
    // the lights shining in the air: where the ray passes them, and the cloud's transmittance there
    vec3 portal = vec3(0.0, s.crown + PORTAL_ABOVE, 0.0);
    vec2 core = closest(eye, d, portal);
    vec2 glow = closest(eye, d, vec3(0.0, s.glowY, 0.0));
    float horiz = max(length(d.xz), 1.0e-4);
    float tAxis = -(eye.x * d.x + eye.z * d.z) / (horiz * horiz);
    float dAxis = length(eye.xz + d.xz * tAxis);
    vec3 tc = vec3(core.x, glow.x, tAxis);
    vec3 seen = vec3(-1.0);
    vec3 keyPhase = phases(dot(d, s.keyDir));
    float t = t0 + jitter * STEP;
    if (live) {
        for (int i = 0; i < MAX_STEPS; i++) {
            if (t >= t1 || tr <= EARLY) {
                break;
            }
            vec3 p = eye + d * t;
            vec4 g = gridAt(Shape, s, p);
            float sd = g.w;
            bool skip = sd < SKIP_BELOW;
            float step_ = skip ? clamp(0.8 * (-sd - 0.25), 2.5 * STEP, 1.5) : STEP;
            for (int k = 0; k < 3; k++) {
                if (seen[k] < 0.0 && tc[k] >= t && tc[k] < t + step_) {
                    seen[k] = tr;
                }
            }
            if (!skip) {
                vec2 rho = density(s, p, g, true);
                if (rho.x > 1.0e-4) {
                    first = min(first, t);
                    vec3 lin = lightAt(s, p, rho.y, d, jitter2, keyPhase);
                    float a = 1.0 - exp(-SIGMA_T * rho.x * STEP);
                    l += tr * a * ALBEDO * lin;
                    float before = tr;
                    tr *= 1.0 - a;
                    if (before >= 0.5 && tr < 0.5) {
                        front = t;
                    }
                }
            }
            t += step_;
        }
    }
    // the last few percent of a ray's transmittance are not marched: they count as covered
    float tEnd = live ? min(t, t1) : 0.0;
    for (int k = 0; k < 3; k++) {
        if (seen[k] < 0.0) {
            seen[k] = tc[k] < t0 || tc[k] <= tEnd ? 1.0 : tr;
        }
        // nothing shines through the scene in front of it
        seen[k] = clamp((seen[k] - EARLY) / (1.0 - EARLY), 0.0, 1.0) * (1.0 - smoothstep(stop, stop + 1.0, tc[k]));
    }
    float alpha = 1.0 - clamp((tr - EARLY) / (1.0 - EARLY), 0.0, 1.0);
    if (1.0 - tr > 1.0e-6) {
        l *= alpha / (1.0 - tr);
    }
    vec3 air = vec3(0.0);
    float coreLight = s.core * (CORE_I * exp(-core.y * core.y / (2.0 * CORE_SIGMA * CORE_SIGMA))
            + HALO_I * exp(-core.y * core.y / (2.0 * HALO_SIGMA * HALO_SIGMA)));
    air += coreLight * seen.x * step(0.0, core.x) * CORE_GOLD;
    air += GLOW * s.glow * exp(-glow.y * glow.y / (2.0 * 0.55 * 0.55)) * seen.y * step(0.0, glow.x) * SOUL_GLOW;
    float base = s.crown - BASE_BELOW;
    float yAxis = eye.y + d.y * tAxis;
    float reach = max(max(max(s.reach[0], s.reach[1]), max(s.reach[2], s.reach[3])), s.reach[4]);
    float reachBottom = base * (1.0 - min(1.0, reach)) + base * s.retract;
    float width = s.opening * 0.55 * (1.0 + 0.5 * (1.0 - clamp(yAxis / max(base, 0.5), 0.0, 1.0)));
    float cone = CONE_I * s.cone * exp(-dAxis * dAxis / (2.0 * width * width)) * width * 2.5066 / horiz
            * (1.0 - smoothstep(base - 0.6, base + 0.4, yAxis)) * smoothstep(reachBottom, reachBottom + 1.5, yAxis)
            * smoothstep(0.0, 1.5, yAxis);
    air += cone * seen.z * step(0.0, tAxis) * HEAVEN;
    if (s.flash > 0.0) {
        vec2 f = closest(eye, d, vec3(0.0, s.flashY, 0.0));
        air += FLASH * s.flash * exp(-f.y * f.y / 2.0) * step(0.0, f.x) * (1.0 - smoothstep(stop, stop + 1.0, f.x))
                * CREAM;
    }
    // GUIDE B.6: light over a night sky is warm, or its glow reads grey
    air *= mix(vec3(1.0), NIGHT_WARM, s.night);
    return Marched(l, alpha, air, front, first < NO_SURFACE ? first : tAxis);
}
