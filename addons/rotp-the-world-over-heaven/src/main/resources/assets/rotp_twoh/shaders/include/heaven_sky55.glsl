// The realm's sky additions (ADDENDUM-55 section 4; REALM-FX.md 11.2): the purple-black star with its rim, rays and
// orange-purple vortex ring, the debris, purple sky lightning and meteors, on the sky and in the glass floor's reflection.
// Imported by heaven_paint.fsh only, in its OVERLAY section (the STATIC section the rifts share is untouched). The
// including program declares Time, Sky55 (style, meteors, bolts, evolved), Sky55More (debris packed, of which ring)
// and Sampler4, and dataAt(i) before the import.
// The CPU packs each frame (HeavenSky55.java): the live meteors and bolts from the session's seed, the star's ray table
// and the debris pieces at this time; here only the per-pixel geometry. Style 0: classic (sky-pixel cells, hard tone
// steps); 1: realistic. ADDENDUM-59: a realm that is not evolved has no dark sun (no star, ring or orbiting debris).
// Reference: realm/tools/realm55_sky.py (the same formulas in numpy).

const float DEG = PI / 180.0;
const float CELL55 = 0.2 * DEG;
const float FINE55 = 0.1 * DEG;
const float TH_D = 4.0 * DEG;
const float TH_IN = 8.5 * DEG;
const float TH_OUT = 25.0 * DEG;
const float K_SPIRAL = 1.35;
const float W_RING = 2.0 * PI / 120.0;
const float REFL_LAYERS = 0.6;
const float TAIL55 = 0.35;
const int METEOR_BASE = 64;
const int BOLT_BASE = 76;
const int BOLT_TEXELS = 52;
const int RAY_BASE = 180;
const int DEBRIS_BASE = 200;
const int DEBRIS_TEXELS = 9;
const float STAR_COS = 0.8571673007;   // cos(31 degrees): the star's widest reach (ring and realistic glow)
const float RING_COS = 0.8829475929;   // cos(28 degrees): the ring's debris pieces reach no farther
const float BOLT_MARGIN_CLASSIC = 3.5 * CELL55;
const float BOLT_MARGIN_REAL = 5.0 * DEG;

const vec3 DISC55 = vec3(7.0, 4.0, 12.0) / 255.0;
const vec3 RIM_CORE55 = vec3(246.0, 238.0, 255.0) / 255.0;
const vec3 LP55 = vec3(201.0, 167.0, 240.0) / 255.0;
const vec3 PURPLE55 = vec3(129.0, 53.0, 184.0) / 255.0;
const vec3 RAY_FAR55 = vec3(164.0, 120.0, 240.0) / 255.0;
const vec3 DEBRIS_BODY55 = vec3(27.0, 20.0, 38.0) / 255.0;
const vec3 DEBRIS_LIT55 = vec3(58.0, 44.0, 82.0) / 255.0;
const vec3 BOLT_CORE55 = vec3(240.0, 226.0, 255.0) / 255.0;
const vec3 BOLT_GLOW55 = vec3(155.0, 77.0, 255.0) / 255.0;
const vec3 METEOR_CORE55 = vec3(238.0, 246.0, 255.0) / 255.0;
const vec3 METEOR_MID55 = vec3(156.0, 196.0, 255.0) / 255.0;
const vec3 METEOR_GLOW55 = vec3(90.0, 142.0, 232.0) / 255.0;

// the star: north, 20 degrees up, and its tangent basis (e1 right, e2 up)
const vec3 S_DIR = vec3(-0.0, 0.3420201433, -0.9396926208);
const vec3 S_E1 = vec3(1.0, 0.0, 0.0);
const vec3 S_E2 = vec3(0.0, 0.9396926208, 0.3420201433);

vec3 ringTone(int i) {
    if (i <= 0) return vec3(255.0, 192.0, 112.0) / 255.0;
    if (i == 1) return vec3(242.0, 106.0, 46.0) / 255.0;
    if (i == 2) return vec3(200.0, 64.0, 122.0) / 255.0;
    if (i == 3) return vec3(129.0, 53.0, 184.0) / 255.0;
    return vec3(75.0, 30.0, 122.0) / 255.0;
}

vec3 ringRamp(float u) {
    u = clamp(u, 0.0, 1.0);
    vec3 c0 = vec3(255.0, 226.0, 176.0) / 255.0;
    vec3 c1 = vec3(255.0, 160.0, 72.0) / 255.0;
    vec3 c2 = vec3(236.0, 90.0, 44.0) / 255.0;
    vec3 c3 = vec3(192.0, 64.0, 126.0) / 255.0;
    vec3 c4 = vec3(129.0, 53.0, 184.0) / 255.0;
    vec3 c5 = vec3(62.0, 26.0, 102.0) / 255.0;
    if (u <= 0.10) return mix(c0, c1, u / 0.10);
    if (u <= 0.26) return mix(c1, c2, (u - 0.10) / 0.16);
    if (u <= 0.45) return mix(c2, c3, (u - 0.26) / 0.19);
    if (u <= 0.68) return mix(c3, c4, (u - 0.45) / 0.23);
    return mix(c4, c5, (u - 0.68) / 0.32);
}

float angleTo(vec3 d, vec3 c) {
    return atan(length(cross(d, c)), dot(d, c));
}

int imod55(int a, int p) {
    return a - p * int(floor(float(a) / float(p)));
}

float wrap55(float a) {
    return mod(a + PI, 2.0 * PI) - PI;
}

float soft55(float base, float e) {
    float b = clamp(base, 0.0, 1.0);
    return b + (1.0 - b) * (1.0 - exp(-max(e, 0.0)));
}

vec3 soft55(vec3 base, vec3 e) {
    return vec3(soft55(base.r, e.r), soft55(base.g, e.g), soft55(base.b, e.b));
}

float vnoise55(float x, float y, int seed, int period) {
    float xf = floor(x);
    float yf = floor(y);
    int x0 = int(xf);
    int yi = int(yf);
    float fx = x - xf;
    float fy = y - yf;
    float ux = fx * fx * (3.0 - 2.0 * fx);
    float uy = fy * fy * (3.0 - 2.0 * fy);
    int x1 = x0 + 1;
    if (period > 0) {
        x0 = imod55(x0, period);
        x1 = imod55(x1, period);
    }
    float a = hash2(x0, yi, seed);
    float b = hash2(x1, yi, seed);
    float c = hash2(x0, yi + 1, seed);
    float e = hash2(x1, yi + 1, seed);
    return (a * (1.0 - ux) + b * ux) * (1.0 - uy) + (c * (1.0 - ux) + e * ux) * uy;
}

float fbm55(float x, float y, int seed, int octaves, int period) {
    float s = 0.0;
    float a = 0.5;
    float norm = 0.0;
    for (int o = 0; o < 4; o++) {
        if (o >= octaves) break;
        float f = float(1 << o);
        s += a * vnoise55(x * f, y * f, seed + 17 * o, period > 0 ? period * (1 << o) : 0);
        norm += a;
        a *= 0.5;
    }
    return s / norm;
}

// ---- the star ------------------------------------------------------------------------------------------------------

vec3 star55(vec3 c, vec3 d, float t, bool real) {
    float cosc = dot(d, S_DIR);
    if (cosc <= STAR_COS) return c;
    float th = angleTo(d, S_DIR);
    if (th >= TH_OUT + (real ? 6.0 : 2.0) * DEG) return c;
    float ph = atan(dot(d, S_E2), dot(d, S_E1));
    if (!real) {
        float u0 = th * cos(ph);
        float v0 = th * sin(ph);
        float us = (floor(u0 / CELL55) + 0.5) * CELL55;
        float vs = (floor(v0 / CELL55) + 0.5) * CELL55;
        th = length(vec2(us, vs));
        ph = atan(vs, us);
        // the vortex ring: spiral cloud cells in five hard tones, alpha in three steps
        float u = (th - TH_IN) / (TH_OUT - TH_IN);
        float r = th - TH_D;
        if (u >= 0.0 && u < 1.0) {
            float lr = log(max(th, 1e-5) / TH_IN);
            float psi = ph + K_SPIRAL * lr - W_RING * t;
            float n = fbm55(psi / (2.0 * PI) * 14.0, lr * 4.5, 31, 3, 14);
            float nf = fbm55(psi / (2.0 * PI) * 40.0, lr * 12.0, 37, 2, 40);
            bool fire = u < 0.02 + 0.16 * nf * n;
            float prof = clamp(1.15 - 1.1 * u, 0.0, 1.0);
            float lev = floor(clamp(prof * ss(0.30, 0.70, n), 0.0, 0.999) * 4.0) / 3.0;
            if (fire) lev = 1.0;
            float uu = clamp(u + 0.30 * (n - 0.5), 0.0, 0.999);
            vec3 tone = ringTone(min(int(uu * 5.0), 4));
            if (fire) tone = u < 0.06 * nf ? ringTone(0) : ringTone(1);
            float cover = lev * clamp(0.9 - 0.55 * u, 0.3, 0.9);
            c = c * (1.0 - cover) + tone * (0.95 * lev);
        }
        // the corona: a spiky burst in three hard steps; its reach follows an angular pattern and the ray table
        if (r >= 0.0 && r < 11.5 * DEG) {   // the longest ray: 2.8 x the disc radius
            float burst = pow(vnoise55(ph / (2.0 * PI) * 36.0 + 0.11 * t, 0.5, 59, 36), 2.5);
            float reach = 1.5 * DEG + 4.0 * DEG * pow(burst, 0.7);
            // a ray is within 10 degrees of 20k and 3 degrees wide at most here: only the three nearest can reach
            int k0 = int(floor(ph / (2.0 * PI / 18.0) + 0.5));
            for (int j = -1; j <= 1; j++) {
                vec4 ray = dataAt(RAY_BASE + imod55(k0 + j, 18));
                if (abs(wrap55(ph - ray.x)) * max(th, TH_D) < ray.z * CELL55) reach = max(reach, ray.y);
            }
            float f = r / reach;
            int lvl = f < 0.22 ? 3 : (f < 0.5 ? 2 : (f < 1.0 ? 1 : 0));
            vec3 gc = lvl == 3 ? RIM_CORE55 : (lvl == 2 ? LP55 : PURPLE55 * 0.75 + LP55 * 0.25);
            float ga = lvl == 3 ? 0.85 : (lvl == 2 ? 0.6 : (lvl == 1 ? 0.35 : 0.0));
            c = c * (1.0 - ga) + gc * ga;
        }
        // the disc and its two-cell rim
        if (r >= CELL55 && r < 2.0 * CELL55) c = c * 0.4 + LP55 * 0.9;
        if (r >= 0.0 && r < CELL55) c = RIM_CORE55;
        if (th < TH_D) c = DISC55;
        return c;
    }
    float u = (th - TH_IN) / (TH_OUT - TH_IN);
    float band = ss(-0.03, 0.06, u) * (1.0 - ss(0.35, 1.0, u));
    if (band > 0.0) {
        float lr = log(max(th, 1e-5) / TH_IN);
        float psi = ph + K_SPIRAL * lr - W_RING * t;
        float n = fbm55(psi / (2.0 * PI) * 14.0, lr * 4.5, 31, 4, 14);
        float n2 = fbm55(psi / (2.0 * PI) * 9.0 + 3.1, lr * 3.0, 53, 3, 9);
        float heat = 2.4 * exp(-max(u, 0.0) / 0.11) + 0.6;
        float E = band * (0.10 + 2.0 * n * n) * heat;
        float dust = 1.0 - 0.6 * ss(0.55, 0.78, n2) * band;
        float cover = clamp(band * (0.3 + 0.9 * n), 0.0, 0.9) * 0.85;
        c = c * ((1.0 - cover) * dust);
        c = soft55(c, ringRamp(u + 0.22 * (n - 0.5)) * E * 0.95);
    }
    float r = th - TH_D;
    float rp = max(r, 0.0);
    if (r > -0.02 * DEG) {
        float corona = 0.95 * exp(-rp / (0.85 * DEG)) + 0.32 * exp(-rp / (4.0 * DEG));
        float s1 = vnoise55(ph / (2.0 * PI) * 48.0, 0.37, 61, 48);
        float s2 = vnoise55(ph / (2.0 * PI) * 140.0, 0.71, 67, 140);
        float breathe = 0.85 + 0.15 * vnoise55(ph / (2.0 * PI) * 12.0 + t * 0.15, 0.2, 71, 12);
        float streak = (pow(s1, 4.0) * 1.1 + pow(s2, 6.0) * 0.7) * breathe;
        float rays = streak * exp(-rp / (5.5 * DEG)) * ss(0.0, 0.3 * DEG, r) * 1.5;
        float kk = clamp(rp / (3.0 * DEG), 0.0, 1.0);
        c = soft55(c, (RIM_CORE55 * (1.0 - kk) + RAY_FAR55 * kk) * (corona + rays) * 1.1);
    }
    float a = ss(TH_D + 0.035 * DEG, TH_D - 0.035 * DEG, th);
    c = c * (1.0 - a) + DISC55 * a;
    float x = (r - 0.03 * DEG) / (0.07 * DEG);
    return soft55(c, RIM_CORE55 * (2.8 * exp(-0.5 * x * x)));
}

// ---- debris (uploaded per piece: centre and cone, basis and size, flattening, turn, toward-star, vertices) -----------

vec3 debris55(vec3 c, vec3 d, bool real, int count, int ring) {
    int k0 = dot(d, S_DIR) < RING_COS ? ring : 0;   // the ring's pieces come first
    for (int k = k0; k < 22; k++) {
        if (k >= count) break;
        int base = DEBRIS_BASE + k * DEBRIS_TEXELS;
        vec4 p0 = dataAt(base);
        float cosc = dot(d, p0.xyz);
        if (cosc <= max(p0.w, 0.0)) continue;
        vec4 p1 = dataAt(base + 1);
        vec4 p2 = dataAt(base + 2);
        vec4 p3 = dataAt(base + 3);
        vec2 tv = dataAt(base + 4).xy;
        float size = p1.w;
        float flatK = p2.w;
        int n = int(p3.z + 0.5);
        float x = dot(d, p1.xyz) / cosc;
        float y = dot(d, p2.xyz) / cosc;
        if (!real) {
            x = (floor(x / CELL55) + 0.5) * CELL55;
            y = (floor(y / CELL55) + 0.5) * CELL55;
        }
        float lx = p3.x * x + p3.y * y;
        float ly = -p3.y * x + p3.x * y;
        // the star-shaped polygon: the edge of the sector the point's angle falls in (unflattened plane)
        vec2 q = vec2(lx, ly / flatK);
        float phi = mod(atan(q.y, q.x), 2.0 * PI);
        float a0 = dataAt(base + 5).x;
        float sd = 0.0;
        vec2 nrm = vec2(0.0, 1.0);
        for (int j = 0; j < 7; j++) {
            if (j >= n) break;
            int j1 = j + 1 == n ? 0 : j + 1;
            vec4 vj = dataAt(base + 5 + j / 2);
            vec4 vk = dataAt(base + 5 + j1 / 2);
            vec2 aj = j % 2 == 0 ? vj.xy : vj.zw;
            vec2 ak = j1 % 2 == 0 ? vk.xy : vk.zw;
            float aj1 = ak.x + (j1 == 0 ? 2.0 * PI : 0.0);
            if (!((phi >= aj.x && phi < aj1) || (j == n - 1 && phi < a0))) continue;
            vec2 v0 = aj.y * vec2(cos(aj.x), sin(aj.x));
            vec2 v1 = ak.y * vec2(cos(ak.x), sin(ak.x));
            vec2 ed = v1 - v0;
            nrm = vec2(ed.y, -ed.x) / length(ed);
            sd = dot(q - v0, nrm);
        }
        float facing = dot(nrm, tv);
        float along = lx * tv.x + ly * tv.y;
        if (!real) {
            bool inside = sd < 0.0;
            bool edge = inside && sd > -1.15 * CELL55;
            bool lit = edge && facing > 0.25;
            if (inside) c = along > 0.25 * size ? DEBRIS_LIT55 : DEBRIS_BODY55;
            if (edge && !lit) c = PURPLE55 * 0.45 + DEBRIS_BODY55 * 0.55;
            if (lit) c = LP55;
        } else {
            float aa = ss(0.03 * DEG, -0.03 * DEG, sd);
            float fac = pow(clamp(facing, 0.0, 1.0), 1.5);
            vec3 shade = DEBRIS_BODY55 + (DEBRIS_LIT55 - DEBRIS_BODY55) * clamp(along / size + 0.4, 0.0, 1.0);
            c = c * (1.0 - aa) + shade * aa;
            float rim = exp(-max(-sd, 0.0) / (0.07 * DEG)) * fac * aa * 2.2;
            float halo = exp(-max(sd, 0.0) / (0.12 * DEG)) * fac * (1.0 - aa) * 0.35;
            c = soft55(c, (RIM_CORE55 * 0.6 + LP55 * 0.4) * (rim + halo));
        }
    }
    return c;
}

// ---- lightning (uploaded: a header, a box and a polyline per path) ----------------------------------------------------

vec2 boltPoint(int base, int i) {
    vec4 v = dataAt(base + 8 + i / 2);
    return (i % 2 == 0) ? v.xy : v.zw;
}

float segDist55(vec2 p, vec2 a, vec2 b) {
    vec2 v = b - a;
    float u = clamp(dot(p - a, v) / max(dot(v, v), 1e-12), 0.0, 1.0);
    return length(p - (a + u * v));
}

vec3 lightning55(vec3 c, vec3 d, bool real, int bolts) {
    for (int b = 0; b < 2; b++) {
        if (b >= bolts) break;
        int base = BOLT_BASE + b * BOLT_TEXELS;
        vec4 h0 = dataAt(base);
        vec4 h2 = dataAt(base + 2);
        float cosc = dot(d, h0.xyz);
        if (cosc <= max(h2.w, 0.0)) continue;
        vec4 h1 = dataAt(base + 1);
        vec4 counts = dataAt(base + 3);
        float f = h0.w;
        vec2 pt = vec2(dot(d, h1.xyz), dot(d, h2.xyz)) / cosc;
        float rr = length(pt);
        float margin = real ? BOLT_MARGIN_REAL : BOLT_MARGIN_CLASSIC;
        float dmin = 1e9;
        int at = 0;
        if (!real) {
            c += (PURPLE55 * 0.7 + LP55 * 0.3) * ((rr < 5.0 * DEG ? 0.20 : (rr < 10.0 * DEG ? 0.10 : 0.0)) * f);
            vec2 cell = floor(pt / CELL55 + 0.5);
            for (int p = 0; p < 4; p++) {
                int n = int(counts[p] + 0.5);
                vec4 box = dataAt(base + 4 + p);
                if (n > 1 && pt.x > box.x - margin && pt.x < box.z + margin && pt.y > box.y - margin && pt.y < box.w + margin) {
                    vec2 a = floor(boltPoint(base, at) / CELL55 + 0.5);
                    for (int i = 1; i < 84; i++) {
                        if (i >= n) break;
                        vec2 e = floor(boltPoint(base, at + i) / CELL55 + 0.5);
                        dmin = min(dmin, segDist55(cell, a, e));
                        a = e;
                    }
                }
                at += n;
            }
            if (dmin < 0.5) c = (f > 0.5 ? BOLT_CORE55 : LP55) * min(1.0, 0.4 + f);
            else if (dmin < 1.5) c += BOLT_GLOW55 * (0.55 * f);
            else if (dmin < 2.5) c += BOLT_GLOW55 * (0.25 * f);
        } else {
            for (int p = 0; p < 4; p++) {
                int n = int(counts[p] + 0.5);
                vec4 box = dataAt(base + 4 + p);
                float w = p == 0 ? 1.0 : 0.6;
                if (n > 1 && pt.x > box.x - margin && pt.x < box.z + margin && pt.y > box.y - margin && pt.y < box.w + margin) {
                    vec2 a = boltPoint(base, at);
                    for (int i = 1; i < 84; i++) {
                        if (i >= n) break;
                        vec2 e = boltPoint(base, at + i);
                        dmin = min(dmin, segDist55(pt, a, e) / w);
                        a = e;
                    }
                }
                at += n;
            }
            float k1 = dmin / (0.05 * DEG);
            float k2 = dmin / (0.45 * DEG);
            float core = exp(-0.5 * k1 * k1) * 2.8;
            float glow = exp(-0.5 * k2 * k2) * 0.8 + exp(-dmin / (1.6 * DEG)) * 0.18;
            float k3 = rr / (8.0 * DEG);
            float cloud = exp(-0.5 * k3 * k3);
            c = c * (1.0 + 1.2 * f * cloud);
            c = soft55(c, (BOLT_CORE55 * core + BOLT_GLOW55 * glow + PURPLE55 * (0.25 * cloud)) * f);
        }
    }
    return c;
}

// ---- meteors (uploaded: axis and rho, frame, arc, sign, age, duration, the band's cosines) --------------------------

vec3 meteors55(vec3 c, vec3 d, bool real, int count) {
    for (int m = 0; m < 3; m++) {
        if (m >= count) break;
        int base = METEOR_BASE + m * 4;
        vec4 t0 = dataAt(base);
        vec4 t3 = dataAt(base + 3);
        float cd = dot(d, t0.xyz);
        if (cd <= t3.z || cd >= t3.w) continue;
        vec4 t1 = dataAt(base + 1);
        vec4 t2 = dataAt(base + 2);
        vec3 ax = t0.xyz;
        float rho = t0.w;
        vec3 f1 = t1.xyz;
        float dphi = t1.w;
        vec3 f2 = t2.xyz;
        float sgn = t2.w;
        float age = t3.x;
        float dur = t3.y;
        float th = angleTo(d, ax);
        float ph = atan(dot(d, f2), dot(d, f1));
        float fh = min(age / dur, 1.0);
        float thn = th;
        float phn = ph;
        if (!real) {
            float us = (floor(th * cos(ph) / FINE55) + 0.5) * FINE55;
            float vs = (floor(th * sin(ph) / FINE55) + 0.5) * FINE55;
            thn = length(vec2(us, vs));
            phn = atan(vs, us);
        }
        float prog = (wrap55(phn) * sgn) / dphi;
        float tau = age - prog * dur;
        bool on = prog >= 0.0 && prog <= fh;
        float bright = (on ? exp(-max(tau, 0.0) / TAIL55) : 0.0) * min(1.0, age / 0.08);
        float dist = abs(thn - rho);
        float phHead = sgn * dphi * fh;
        vec3 head = cos(rho) * ax + sin(rho) * (cos(phHead) * f1 + sin(phHead) * f2);
        float burn = age < dur ? 1.0 : max(0.0, 1.0 - (age - dur) / 0.12);
        if (!real) {
            int lv = on ? (tau < 0.10 ? 3 : (tau < 0.28 ? 2 : (tau < 0.62 ? 1 : 0))) : 0;
            bool core = dist < 0.55 * FINE55;
            bool glw = dist < 1.55 * FINE55 && !core;
            vec3 tone = lv == 3 ? METEOR_CORE55 : (lv == 2 ? METEOR_MID55 : METEOR_GLOW55);
            float amt = lv == 3 ? 1.0 : (lv == 2 ? 0.8 : (lv == 1 ? 0.55 : 0.0));
            if (core && lv > 0) c = c * (1.0 - amt) + tone * amt;
            if (glw && lv >= 2) c += METEOR_GLOW55 * (0.35 * amt);
            float hu = floor(th * cos(ph) / FINE55);
            float hv = floor(th * sin(ph) / FINE55);
            float thh = angleTo(head, ax);
            float phh = atan(dot(head, f2), dot(head, f1));
            float icu = floor(thh * cos(phh) / FINE55);
            float icv = floor(thh * sin(phh) / FINE55);
            bool hd = hu >= icu && hu <= icu + 1.0 && hv >= icv && hv <= icv + 1.0;
            if (burn > 0.0 && hd) c = METEOR_CORE55 * 0.5 + vec3(0.5);
        } else {
            float dh = angleTo(d, head);
            float k1 = dist / (0.028 * DEG);
            float k2 = dist / (0.13 * DEG);
            float k3 = dh / (0.10 * DEG);
            float core = exp(-0.5 * k1 * k1) * bright * 2.4;
            float glw = exp(-0.5 * k2 * k2) * bright * 0.55;
            float hd = (exp(-0.5 * k3 * k3) * 3.0 + exp(-dh / (0.5 * DEG)) * 0.35) * burn;
            c = soft55(c, METEOR_CORE55 * (core + hd) + METEOR_GLOW55 * glw);
        }
    }
    return c;
}

// ---- together ------------------------------------------------------------------------------------------------------

vec3 layers55(vec3 c, vec3 d) {
    bool real = Sky55.x > 0.5;
    if (Sky55.w > 0.5) c = star55(c, d, Time, real);
    c = lightning55(c, d, real, int(Sky55.z + 0.5));
    c = debris55(c, d, real, int(Sky55More.x + 0.5), int(Sky55More.y + 0.5));
    return meteors55(c, d, real, int(Sky55.y + 0.5));
}

// whether d can meet any layer at all: the star's cone, a debris piece's, a bolt's, a meteor's band
bool near55(vec3 d) {
    if (Sky55.w > 0.5 && dot(d, S_DIR) > STAR_COS) return true;
    int n = int(Sky55More.x + 0.5);
    for (int k = dot(d, S_DIR) < RING_COS ? int(Sky55More.y + 0.5) : 0; k < 22; k++) {
        if (k >= n) break;
        vec4 p0 = dataAt(DEBRIS_BASE + k * DEBRIS_TEXELS);
        if (dot(d, p0.xyz) > max(p0.w, 0.0)) return true;
    }
    int bolts = int(Sky55.z + 0.5);
    for (int b = 0; b < 2; b++) {
        if (b >= bolts) break;
        int base = BOLT_BASE + b * BOLT_TEXELS;
        if (dot(d, dataAt(base).xyz) > max(dataAt(base + 2).w, 0.0)) return true;
    }
    int meteors = int(Sky55.y + 0.5);
    for (int m = 0; m < 3; m++) {
        if (m >= meteors) break;
        float cd = dot(d, dataAt(METEOR_BASE + m * 4).xyz);
        vec4 t3 = dataAt(METEOR_BASE + m * 4 + 3);
        if (cd > t3.z && cd < t3.w) return true;
    }
    return false;
}

// The sky above the floor gets the layers; the glass below shows them in its reflection, at the glass's Fresnel and
// REFL_LAYERS (they are much brighter than the sky cube). Under the floor (spectators) there is no sky.
vec3 sky55(vec3 col, vec3 d, vec3 cam, float overtime, float pulse) {
    if (cam.y <= FloorY) return col;
    if (d.y >= 0.0) return layers55(col, d);
    vec3 refl = vec3(d.x, -d.y, d.z);
    if (!near55(refl)) return col;
    vec3 base = sky(refl, overtime, pulse);
    vec3 added = layers55(base, refl) - base;
    float cosv = clamp(-d.y, 0.0, 1.0);
    float f = 0.04 + 0.96 * pow(1.0 - cosv, 5.0);
    return col + added * f * REFL_LAYERS;
}
