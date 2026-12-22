// The filaments of light hanging from a soul's cloud (needs soul_common.glsl and soul_cloud.glsl): from the opening's
// rim to where SoulAscensionMotion lays their feet, widening as they fall, broken by the noise, ivory at the top and
// gold below, hidden where the cloud stands in front of them and behind the scene. As tools/preview_realistic.py
// lines().

const vec3 FILAMENT_GOLD = vec3(1.00, 0.80, 0.25);
// the first three reach the ground
const float FILAMENT_WIDTH[5] = float[5](0.22, 0.24, 0.38, 0.28, 0.30);
const float FILAMENT_LIGHT[5] = float[5](1.6, 1.35, 1.1, 0.9, 0.75);

// the filaments' light along a ray (eye and ray in the soul's frame), the cloud's front and coverage there, the
// scene's distance, and how wide a pixel is (a filament never draws thinner than about one)
vec3 filaments(Shot s, vec3 eye, vec3 d, float front, float cover, float stop, float pixelAngle) {
    vec3 out_ = vec3(0.0);
    if (s.filament <= 0.0) {
        return out_;
    }
    // Every filament keeps within reachOut of the light's column (the farthest foot of a descent's leans out 0.09 of
    // the crown's height; a long life's short filaments farther, as far as their farthest end packed), its glow at most
    // three widths wider, so that a ray passing farther from it misses them all.
    vec4 beam = pastBeam(s, eye, d);
    float reachOut = max(2.2 + 0.09 * s.crown, s.filamentsOut);
    float far = length(eye - vec3(s.beamFoot, 0.0)) + s.crown + reachOut;
    float off = beam.x >= 0.0 ? beam.y : length(cross(eye - vec3(s.beamFoot, 0.0), vec3(s.beam, 0.0)));
    if (off > reachOut + 3.0 * max(0.15, 1.2 * pixelAngle * far)) {
        return out_;
    }
    for (int i = 0; i < 5; i++) {
        float reach = s.reach[i];
        float light = FILAMENT_LIGHT[i] * s.filament;
        // a soul's own view leaves out the three that reach the ground: they would hang past its eyes
        if (reach <= 0.0 || light <= 0.0 || i < 3 && s.longFilaments <= 0.0) {
            continue;
        }
        vec3 from = soulVec3(s.index, SLOT_FILAMENTS + 6 * i);
        vec3 u = soulVec3(s.index, SLOT_FILAMENTS + 6 * i + 3) - from;
        float top = from.y;
        float bottomY = top + u.y * reach;
        bottomY += (top - bottomY) * s.retract;
        float uu = dot(u, u);
        vec3 w0 = eye - from;
        float b = dot(d, u);
        float dd = dot(d, d);
        float dw = dot(d, w0);
        float e = dot(w0, u);
        float den = max(dd * uu - b * b, 1.0e-9);
        float tr = (b * e - uu * dw) / den;
        float sl = clamp((dd * e - b * dw) / den, 0.0, 1.0);
        vec3 pl = from + u * sl;
        float dist = length(eye + d * tr - pl);
        float half_ = 0.5 * FILAMENT_WIDTH[i] * 0.35 * (1.0 + 1.2 * sl);
        float wide = max(half_, pixelAngle * max(tr, 0.05) * 1.2);
        float taper = smoothstep(bottomY, bottomY + 1.5, pl.y) * (1.0 - smoothstep(top - 0.9, top + 0.05, pl.y));
        float seen = (tr > 0.05 ? nearEye(s, tr) : 0.0) * (tr > front ? 1.0 - cover : 1.0)
                * (1.0 - smoothstep(stop, stop + 0.3, tr));
        float glow = light * (half_ / wide) * exp(-(dist / wide) * (dist / wide)) * taper * seen;
        if (glow > 1.0e-4) {
            vec3 q = pl * vec3(0.25, 0.9, 0.25) + vec3(7.0 * float(i), -0.012 * s.clock, 3.0 * float(i));
            float broken = texture(Noise, q * R_SCALE * 4.0).r;
            glow *= 0.35 + 0.65 * smoothstep(0.3, 0.75, broken);
            out_ += glow * mix(CREAM, FILAMENT_GOLD, sl);
        }
    }
    return out_;
}
