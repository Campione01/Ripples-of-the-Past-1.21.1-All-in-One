// The filaments of light hanging from a soul's cloud (needs soul_common.glsl and soul_cloud.glsl): from the opening's
// rim, widening as they fall, broken by the noise, ivory at the top and gold below, hidden where the cloud stands in
// front of them and behind the scene. As tools/preview_realistic.py lines().

const vec3 FILAMENT_GOLD = vec3(1.00, 0.80, 0.25);
// bearing (degrees), distance out at the top, lean (degrees), width; the first three reach the ground. Each hangs
// over a block off the axis that a soul's own eyes rise up, the long three 0.85 further out than first drawn so
// that their spacing stays as approved.
const vec4 FILAMENTS[5] = vec4[5](vec4(20.0, 1.1, 3.0, 0.22), vec4(200.0, 1.3, 5.0, 0.24),
        vec4(115.0, 1.4, 2.0, 0.38), vec4(300.0, 1.75, 6.0, 0.28), vec4(165.0, 1.9, 7.0, 0.30));
const float FILAMENT_LIGHT[5] = float[5](1.6, 1.35, 1.1, 0.9, 0.75);

// the filaments' light along a ray (eye relative to the soul's ground point), the cloud's front and coverage there, the
// scene's distance, and how wide a pixel is (a filament never draws thinner than about one)
vec3 filaments(Shot s, vec3 eye, vec3 d, float front, float cover, float stop, float pixelAngle) {
    vec3 out_ = vec3(0.0);
    if (s.filament <= 0.0) {
        return out_;
    }
    // Every filament keeps within reachOut of the axis (the farthest foot leans out 0.09 of the crown's height, its
    // glow at most three widths wider), so that a ray passing farther from the axis misses them all.
    float horiz = max(dot(d.xz, d.xz), 1.0e-8);
    float tAxis = max(-dot(eye.xz, d.xz) / horiz, 0.0);
    float reachOut = 2.2 + 0.09 * s.crown;
    float far = length(eye) + s.crown + reachOut;
    if (length(eye.xz + d.xz * tAxis) > reachOut + 3.0 * max(0.15, 1.2 * pixelAngle * far)) {
        return out_;
    }
    for (int i = 0; i < 5; i++) {
        float reach = s.reach[i];
        float light = FILAMENT_LIGHT[i] * s.filament;
        if (reach <= 0.0 || light <= 0.0) {
            continue;
        }
        vec4 f = FILAMENTS[i];
        bool toGround = i < 3;
        float top = toGround ? s.crown - 0.15 : s.crown - 0.9;
        float len = toGround ? top - 0.5 : 0.4 * s.crown;
        float a = radians(f.x);
        vec2 dir = vec2(cos(a), sin(a));
        float leanOut = f.y + tan(radians(f.z)) * len;
        vec3 from = vec3(dir.x * f.y, top, dir.y * f.y);
        vec3 u = vec3(dir.x * leanOut, top - len, dir.y * leanOut) - from;
        float bottomY = top - len * reach;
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
        float half_ = 0.5 * f.w * 0.35 * (1.0 + 1.2 * sl);
        float wide = max(half_, pixelAngle * max(tr, 0.05) * 1.2);
        float taper = smoothstep(bottomY, bottomY + 1.5, pl.y) * (1.0 - smoothstep(top - 0.9, top + 0.05, pl.y));
        float seen = (tr > 0.05 ? 1.0 : 0.0) * (tr > front ? 1.0 - cover : 1.0)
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
