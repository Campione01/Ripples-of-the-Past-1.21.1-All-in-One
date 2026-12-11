// realfx_volume: the shared ray march (CANON-FX.md 12.3; realfx.march). Include after realfx_common, realfx_noise and
// realfx_light, and after defining, in absolute world positions (CamPos + the camera-relative point):
//     float density(vec3 P);            extinction per block = Sigma x density
//     vec3 albedo(vec3 P, float rho);   linear
// and, when wanted, before the include:
//     #define REALFX_SHADOW             two samples toward the sun at 0.45 and 1.3 blocks
//     #define REALFX_POINT_LIGHT        the uniforms PointPos (relative), PointColor (rgb x intensity), PointR0
//     #define REALFX_EMISSION           and define vec3 emission(vec3 P, float rho) (linear, added to the scattered light)
// Light: the sun with Henyey-Greenstein g and the shadow, the sky's ambient, the point light seen through a crude optical
// depth. One step per StepLen blocks along the ray (MinSteps to MaxSteps), jittered by interleaved gradient noise; a ray
// stops at the opaque scene and once 99 % is covered. Returns premultiplied colour and coverage.

uniform float Sigma;
uniform float PhaseG;
uniform float StepLen;
uniform int MinSteps;
uniform int MaxSteps;
#ifdef REALFX_POINT_LIGHT
uniform vec3 PointPos;
uniform vec3 PointColor;
uniform float PointR0;
#endif

vec4 realfxMarch(vec2 fragCoord, vec3 dir, float t0, float t1) {
    if (t1 <= t0) return vec4(0.0);
    int steps = clamp(int(ceil((t1 - t0) / max(StepLen, 1.0e-3))), MinSteps, MaxSteps);
    float dt = (t1 - t0) / float(steps);
    float jit = ign(fragCoord);
    float T = 1.0;
    vec3 L = vec3(0.0);
    float phase = hg(dot(dir, SunDir), PhaseG) * 4.0 * REALFX_PI;
    for (int k = 0; k < 256; k++) {
        if (k >= steps || T < 0.01) break;
        vec3 rel = dir * (t0 + (float(k) + jit) * dt);
        vec3 P = CamPos + rel;
        float rho = density(P);
        if (rho <= 1.0e-5) continue;
        float st = Sigma * rho * dt;
        float a = 1.0 - exp(-st);
        float sunT = 1.0;
#ifdef REALFX_SHADOW
        float sh = density(P + SunDir * 0.45) + density(P + SunDir * 1.3);
        sunT = exp(-Sigma * sh * 0.65 * 1.6);
#endif
        vec3 Ls = SunColor * (phase * sunT) + Ambient;
#ifdef REALFX_POINT_LIGHT
        float dv = length(rel - PointPos);
        Ls += PointColor * (1.0 / (1.0 + (dv / PointR0) * (dv / PointR0)) * exp(-Sigma * rho * dv * 0.35));
#endif
        vec3 Li = albedo(P, rho) * Ls;
#ifdef REALFX_EMISSION
        Li += emission(P, rho);
#endif
        L += T * a * Li;
        T *= exp(-st);
    }
    return vec4(L, 1.0 - T);
}
