#version 330 core
// The black hole of The World Over Heaven (BLACKHOLE-FX.md 4, 5, 6.2), drawn over a finished image: the vanilla frame
// with no shader pack, the pack's final image under any Iris pack. Each pixel's light path is a null geodesic of a
// Schwarzschild hole traced in its orbital plane (u = rs / r, u'' = -u + 1.5 u^2, RK4 over the orbital angle) from the
// camera until it falls in or leaves; on the way it gathers the thin accretion disc it crosses (blackbody colour, Doppler
// beaming, gravitational redshift, turbulence). Far from the hole the bending comes from an exact table. What a bent path
// sees is read off a screen behind the hole in the frame copy, at the mip level its squeeze asks for. The lenses of one
// frame (holes, the charge's dots, the release's wake) are folded nearest first, each one bending the image the nearer
// ones leave. Writes the background term and the emission (HDR, before bloom); the composite pass finishes them.
// Reference: realm/tools/blackhole_fx.py (draw_hole, aim_pass), the same formulas in numpy.

uniform mat4 InvViewProj;   // clip space to camera-relative world (the view's rotation and projection, no translation)
uniform mat4 ViewProj;      // camera-relative world to clip space
uniform mat4 InvProj;       // clip space to view space, for the depth copies
uniform vec3 Fwd;           // the camera's forward
uniform vec2 OutSize;       // the frame's size in pixels
uniform vec2 DepthScale;    // the part of the depth copies a pack's upscaler filled (1, 1 with none)
uniform float PixelAngle;   // one pixel at one block: 2 tan(fov / 2) / height
uniform int Slots;          // lenses in Sampler6, nearest first
uniform vec4 Aim;           // the aim marker's target, camera-relative, and 1 while it shows
uniform vec4 AimState;      // its clock in ticks, 1 when the aim is clamped, 0, 0

uniform sampler2D Sampler0; // the frame, linear, with mipmaps
uniform sampler2D Sampler1; // depth copy A: the opaque scene, raw window depth
uniform sampler2D Sampler2; // depth copy B: with translucent surfaces and the hand
uniform sampler2D Sampler3; // the weak-field bending: 512 x 1, x = log b over [log 3.2, log 40000] (b in rs)
uniform sampler2D Sampler4; // blackbody: 512 x 1, rgb with luminance 1 and a = luminance / that of T_IN, x = log T
uniform sampler2D Sampler5; // the disc's turbulence: 512 x 256, repeating, with mipmaps
uniform sampler2D Sampler6; // the lenses: 16 texels each (BlackHoleFrame.pack)

layout(location = 0) out vec4 outLayer; // rgb: the background term (linear, after the disc's transmission); a: region
layout(location = 1) out vec4 outEmit;  // rgb: emission (HDR, linear, saturated); a: 1 where the scene is in front

const float PI = 3.14159265359;
const float TAU = 6.28318530718;
const float RS0 = 0.38490018;       // the Schwarzschild radius of a 1-block shadow
const float B_CRIT = 2.59807621;    // 3 sqrt(3) / 2, in rs
const float DISC_IN = 2.5;
const float DISC_FADE = 3.3;
const float DISC_OUT = 4.4;
const float T_IN = 6200.0;
const float RIM_HEAT = 0.32;
const float RIM_WIDTH = 0.22;
const float EXPOSURE = 1.9;
const float EMIT_SATURATION = 1.35;
const float DISC_KNEE = 0.8;          // the disc's highlights: unchanged below, rolled off toward DISC_TOP
const float DISC_TOP = 2.4;
const float DISC_WHITE_T = 5500.0;    // the disc's own white point, K
const float DISC_CHROMA = 1.7;
const float DISC_PERIOD = 28.0;
const float TURB_PERIOD = 40.0;
const float MARCH_RS = 13.0;
const float OUT_RS = 60.0;
const float SCREEN_DIST = 2.5;
const float TAPER_START = 8.0;
const float TAPER_END = 16.0;
const float DOT_TAPER_START = 3.0;
const float DOT_TAPER_END = 6.0;
const float STEP_MIN = 0.07;
const float STEP_MAX = 0.2;
const int MAX_STEPS = 160;
const float SHOCK_PUSH = 0.42;
const float SHOCK_THICKNESS = 0.38;
const float SWALLOW_FLASH_TICKS = 4.0;
const float SWALLOW_RING_TICKS = 6.0;
const float AIM_RIPPLE_TICKS = 10.0;
const float AIM_BREATH_TICKS = 20.0;
const float FLASH_T = 14000.0;
const float SWALLOW_T = 11000.0;
const float DOT_RING_T = 9000.0;
const float LOG_B0 = 1.16315081;    // log 3.2
const float LOG_B1 = 10.59663473;   // log 40000
const float LOG_T0 = 6.21460810;    // log 500
const float LOG_T1 = 11.28978191;   // log 80000

struct Hole {
    vec3 c; float m;
    vec3 axis; float discScale;
    vec3 e1; float discAlpha;
    vec3 e2; float heat;
    float spin; float plunge; float flash; float t;
    float shockR; float shockGain; float ring; float lensGain;
    bool dot; bool capture; int swallows; float vis;
};

vec4 slotTexel(int s, int k) {
    return texelFetch(Sampler6, ivec2(s * 16 + k, 0), 0);
}

Hole loadHole(int s) {
    Hole h;
    vec4 a = slotTexel(s, 0);
    vec4 b = slotTexel(s, 1);
    vec4 c = slotTexel(s, 2);
    vec4 d = slotTexel(s, 3);
    vec4 e = slotTexel(s, 4);
    vec4 f = slotTexel(s, 5);
    vec4 g = slotTexel(s, 6);
    h.c = a.xyz; h.m = a.w;
    h.axis = b.xyz; h.discScale = b.w;
    h.e1 = c.xyz; h.discAlpha = c.w;
    h.e2 = d.xyz; h.heat = d.w;
    h.spin = e.x; h.plunge = e.y; h.flash = e.z; h.t = e.w;
    h.shockR = f.x; h.shockGain = f.y; h.ring = f.z; h.lensGain = f.w;
    h.dot = g.x > 0.5; h.capture = g.y > 0.5; h.swallows = int(g.z + 0.5); h.vis = g.w;
    return h;
}

vec3 rayAt(vec2 uv) {
    vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    return normalize(p.xyz / p.w);
}

// camera-relative point to the frame's uv; x < 0 when it is behind the camera
vec2 project(vec3 p) {
    vec4 c = ViewProj * vec4(p, 1.0);
    if (c.w <= 1.0e-4) return vec2(-1.0);
    return c.xy / c.w * 0.5 + 0.5;
}

float rawDepth(sampler2D t, vec2 uv) {
    return texture(t, clamp(uv, 0.0, 1.0) * DepthScale).r;
}

// the distance along the pixel's ray to the scene, 1e9 for the sky
float distAt(sampler2D t, vec2 uv) {
    float z = rawDepth(t, uv);
    if (z >= 1.0) return 1.0e9;
    vec4 v = InvProj * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return length(v.xyz / v.w);
}

float viewZAt(sampler2D t, vec2 uv) {
    float z = rawDepth(t, uv);
    if (z >= 1.0) return 1.0e9;
    vec4 v = InvProj * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return -v.z / v.w;
}

// total bending of a path from infinity to infinity, impact parameter b in rs
float weakBend(float b) {
    if (b > 40000.0) return 2.0 / b;
    float x = (log(max(b, 3.2)) - LOG_B0) / (LOG_B1 - LOG_B0);
    return texture(Sampler3, vec2((x * 511.0 + 0.5) / 512.0, 0.5)).r;
}

// a weak-field path from a camera at rc (rs) to infinity, for the pixel's straight impact parameter bl (rs)
float weakFromCamera(float bl, float rc) {
    float b = inversesqrt(max(1.0 / (bl * bl) - 1.0 / (rc * rc * rc), 1.0e-18));
    float s0 = sqrt(max(rc * rc - b * b, 0.0));
    float frac = min(s0 * (2.0 * s0 * s0 + 3.0 * b * b) / (2.0 * rc * rc * rc), 1.0);
    return 0.5 * weakBend(b) * (1.0 + frac);
}

vec4 blackbody(float T) {
    float x = (log(clamp(T, 500.0, 79000.0)) - LOG_T0) / (LOG_T1 - LOG_T0);
    return texture(Sampler4, vec2((x * 511.0 + 0.5) / 512.0, 0.5));
}

// Below the composite's per-channel shoulder a colour keeps its hue; the hot side of the disc ran far past it and came
// out white. Its luminance is rolled off (hue kept), so only the thinnest, hottest edge still nears white.
float compressDiscHighlights(float y) {
    if (y <= DISC_KNEE) return y;
    float span = DISC_TOP - DISC_KNEE;
    return DISC_KNEE + span * (1.0 - exp(-(y - DISC_KNEE) / span));
}

// The disc's colour against its own white point (the gas at rest reads near white, the side turning toward the viewer
// blue, the side turning away red: on the display's white the bright side's 6000-8000 K is white too), with its
// chroma raised, at the given luminance.
vec3 discColour(vec3 rgb, float y) {
    vec3 c = rgb / max(blackbody(DISC_WHITE_T).rgb, vec3(1.0e-4));
    c /= max(dot(c, vec3(0.2126, 0.7152, 0.0722)), 1.0e-6);
    c = max(vec3(1.0) + (c - vec3(1.0)) * DISC_CHROMA, vec3(0.0));
    return c * y;
}

// radiance (rgb) and opacity (a) where a traced path crosses the disc plane: X from the centre (blocks), k the traced
// direction there (the light runs the other way), sm how squeezed the disc is in this pixel (its mean near the ring)
vec4 discEmission(Hole h, vec3 X, vec3 k, float rsb, float sm) {
    float ds = max(h.discScale, 1.0e-3);
    float rin = DISC_IN * ds;
    float x = dot(X, h.e1);
    float y = dot(X, h.e2);
    float rho = sqrt(x * x + y * y);
    float theta = atan(y, x);
    float xr = max(rho, 0.3 * rin) / rin;
    float om = TAU / DISC_PERIOD * h.spin / (xr * sqrt(xr));
    float lr = log(max(rho, 1.0e-3) / rin);
    // two phases of the flow half a period apart, so the shear never winds the pattern up
    float ph = fract(h.t / TURB_PERIOD);
    float tb = 0.0;
    for (int i = 0; i < 2; i++) {
        float p = fract(ph + 0.5 * float(i));
        float seed = i == 0 ? 21.0 : 37.0;
        float th = theta - om * p * TURB_PERIOD + seed;
        tb += (1.0 - abs(2.0 * p - 1.0))
                * textureLod(Sampler5, vec2(lr * 14.0 / 64.0 + seed * 0.37, th / TAU), sm * 4.0).r;
    }
    tb = mix(tb, 0.5, sm);
    float edge = smoothstep(rin - 0.05 * ds, rin + 0.06 * ds, rho);
    float fade = 1.0 - smoothstep(DISC_FADE * ds, DISC_OUT * ds, rho);
    float clump = smoothstep(0.30, 0.78, tb);
    float tau = edge * fade * (0.22 + 1.6 * pow(clump, 1.2)) * h.discAlpha;
    float q = (rho - rin) / (RIM_WIDTH * ds);
    float rim = 1.0 + RIM_HEAT * exp(-q * q);
    float xo = max(rho, rin) / rin;
    float temp = T_IN * h.heat * rim * inversesqrt(xo * sqrt(xo)) * (0.88 + 0.24 * tb);
    // the plunging gas inside the edge: thin, thinning toward the horizon
    float pl = clamp((rho - rsb) / max(rin - rsb, 1.0e-3), 0.0, 1.0);
    tau += 0.06 * h.plunge * pow(pl, 2.2) * (1.0 - edge) * (0.5 + tb) * min(h.discAlpha * 2.0, 1.0);
    if (rho < rin) temp = T_IN * h.heat * 0.75 * (0.88 + 0.24 * tb);
    // Doppler (circular orbits counter-clockwise about the normal; the plunging gas keeps the edge's angular momentum)
    // and the gravitational shift from the static frame
    float rr = max(rho, rsb * 1.02);
    float betaK = sqrt(rsb / (2.0 * max(max(rr, rin) - rsb, 1.0e-3)));
    float beta = rho >= rin ? betaK : betaK * rin / rr;
    beta = min(beta * min(abs(h.spin), 2.0), rho >= rin ? 0.6 : 0.3) * (h.spin >= 0.0 ? 1.0 : -1.0);
    vec3 v = normalize(cross(h.axis, X));
    float mu = dot(v, -k);
    float g = sqrt(clamp(1.0 - rsb / rr, 0.0, 1.0)) * sqrt(1.0 - beta * beta) / (1.0 - beta * mu);
    vec4 bb = blackbody(temp * g);
    float cosi = abs(dot(k, h.axis));
    float a = 1.0 - exp(-tau / max(cosi, 0.08));
    return vec4(discColour(bb.rgb, compressDiscHighlights(EXPOSURE * bb.a)), a);
}

// the strong field: the path from the camera (or where the straight ray enters the exit sphere) in its orbital plane;
// returns 0 when it leaves (e: its direction at infinity), 1 when it falls in. The march only notes where the path crosses
// the disc plane (at most four times); the disc's light is gathered after it, front to back.
int trace(Hole h, vec3 d, vec3 p0, float rsb, float camR, float tcl, float blin, float s, bool inFront, bool emit,
          inout vec3 E, inout float Tr, out vec3 e) {
    e = d;
    float rOut = OUT_RS * rsb;
    vec3 x0 = p0;
    if (camR > rOut) x0 = p0 + d * (tcl - sqrt(max(rOut * rOut - blin * blin, 0.0)));
    x0 /= rsb;
    float r0 = length(x0);
    vec3 ex = x0 / r0;
    vec3 L = cross(x0, d);
    float ln = length(L);
    if (ln < 1.0e-7) return dot(d, ex) < 0.0 ? 1 : 0;
    vec3 nL = L / ln;
    vec3 ey = cross(nL, ex);
    float u = 1.0 / r0;
    float up = -dot(d, ex) / (r0 * max(dot(d, ey), 1.0e-9));
    float b = inversesqrt(max(up * up + u * u - u * u * u, 1.0e-18));
    float an = dot(ex, h.axis);
    float cn = dot(ey, h.axis);
    float nextC = mod(atan(-an, cn), PI);
    if (nextC < 1.0e-7) nextC += PI;
    float uExit = 1.0 / max(OUT_RS, camR / rsb * 1.01);
    float phi = 0.0;
    int status = 1;
    int n = 0;
    vec3 c0 = vec3(0.0);
    vec3 c1 = vec3(0.0);
    vec3 c2 = vec3(0.0);
    vec3 c3 = vec3(0.0);
    for (int i = 0; i < MAX_STEPS; i++) {
        float H = STEP_MIN + (STEP_MAX - STEP_MIN) * (1.0 - smoothstep(0.08, 0.35, u));
        float k1u = up;
        float k1p = -u + 1.5 * u * u;
        float u2 = u + 0.5 * H * k1u;
        float k2u = up + 0.5 * H * k1p;
        float k2p = -u2 + 1.5 * u2 * u2;
        float u3 = u + 0.5 * H * k2u;
        float k3u = up + 0.5 * H * k2p;
        float k3p = -u3 + 1.5 * u3 * u3;
        float u4 = u + H * k3u;
        float k4u = up + H * k3p;
        float k4p = -u4 + 1.5 * u4 * u4;
        float u1 = u + H / 6.0 * (k1u + 2.0 * k2u + 2.0 * k3u + k4u);
        float up1 = up + H / 6.0 * (k1p + 2.0 * k2p + 2.0 * k3p + k4p);
        if (emit && nextC <= phi + H && n < 4) {
            // the crossing inside this step: cubic Hermite through both ends
            float t = (nextC - phi) / H;
            float t2 = t * t;
            float t3 = t2 * t;
            float uc = (2.0 * t3 - 3.0 * t2 + 1.0) * u + (t3 - 2.0 * t2 + t) * H * up + (-2.0 * t3 + 3.0 * t2) * u1
                    + (t3 - t2) * H * up1;
            float upc = ((6.0 * t2 - 6.0 * t) * u + (-6.0 * t2 + 6.0 * t) * u1) / H + (3.0 * t2 - 4.0 * t + 1.0) * up
                    + (3.0 * t2 - 2.0 * t) * up1;
            if (uc > uExit && uc < 1.0) {
                vec3 c = vec3(nextC, uc, upc);
                if (n == 0) c0 = c; else if (n == 1) c1 = c; else if (n == 2) c2 = c; else c3 = c;
                n++;
            }
            nextC += PI;
        }
        if (u1 >= 1.0) break;
        if (u1 <= uExit && up1 < 0.0) {
            float phiE = phi + H * (u - uExit) / max(u - u1, 1.0e-12);
            float pinf = phiE + asin(clamp(b * uExit, 0.0, 1.0));
            e = cos(pinf) * ex + sin(pinf) * ey;
            status = 0;
            break;
        }
        u = u1;
        up = up1;
        phi += H;
    }
    // paths that graze the photon sphere see a squeezed disc: its mean
    float sm = 1.0 - smoothstep(1.03, 1.16, b / B_CRIT);
    for (int k = 0; k < n; k++) {
        vec3 c = k == 0 ? c0 : (k == 1 ? c1 : (k == 2 ? c2 : c3));
        float r = 1.0 / c.y;
        vec3 dirc = cos(c.x) * ex + sin(c.x) * ey;
        vec3 X = dirc * r * rsb;
        // only the scene in front of the hole hides the disc
        if (inFront && length(X - p0) >= s) continue;
        vec3 kd = normalize((-c.z / (c.y * c.y)) * dirc + r * (-sin(c.x) * ex + cos(c.x) * ey));
        vec4 em = discEmission(h, X, kd, rsb, sm * (k >= 1 ? 1.0 : 0.8));
        E += Tr * em.a * em.rgb;
        Tr *= 1.0 - em.a;
    }
    return status;
}

// what a bent path sees: the image behind as a screen facing the camera SCREEN_DIST shadow radii behind the centre; the
// outgoing line (A from the centre, e) meets it there. Paths bent back toward the camera are mirrored through it. False
// when the source is nearer than the hole (it cannot be behind it): the pixel keeps its own colour.
bool backdrop(Hole h, vec3 A, vec3 e, float m, out vec2 uvOut) {
    uvOut = vec2(0.0);
    vec3 nv = normalize(h.c);
    if (dot(e, nv) < 0.05) e = normalize(e - 2.0 * dot(e, nv) * nv);
    vec3 plane = nv * (SCREEN_DIST * max(m, 1.0e-3));
    float t = dot(plane - A, nv) / max(dot(e, nv), 0.05);
    vec2 u = project(h.c + A + e * t);
    if (u.x < -0.5) return false;
    uvOut = clamp(u, 0.0, 1.0);
    return viewZAt(Sampler1, uvOut) >= dot(h.c, Fwd) - 0.5;
}

// how far the lens of slot s can reach from its centre (blocks): beyond it the pixel is not this lens's
float reachOf(int s, float m) {
    vec4 tb = slotTexel(s, 1);
    vec4 tc = slotTexel(s, 2);
    vec4 te = slotTexel(s, 4);
    vec4 tf = slotTexel(s, 5);
    vec4 tg = slotTexel(s, 6);
    bool isDot = tg.x > 0.5;
    float reach = max((isDot ? DOT_TAPER_END : TAPER_END) * m, max(MARCH_RS * RS0 * m, 1.2 * m));
    if (tc.w > 0.01 && !isDot) reach = max(reach, DISC_OUT * tb.w + 0.3);
    if (tf.y > 0.0) reach = max(reach, tf.x + 3.5 * SHOCK_THICKNESS + SHOCK_PUSH);
    if (te.z > 0.0) reach = max(reach, 1.0);
    return reach;
}

void main() {
    ivec2 pix = ivec2(gl_FragCoord.xy);
    vec2 uv0 = gl_FragCoord.xy / OutSize;
    vec2 uv = uv0;
    vec3 d = rayAt(uv);
    float s = -1.0;
    vec3 E = vec3(0.0);
    float trAcc = 1.0;
    float region = 0.0;
    bool touched = false;
    bool keepAll = true;
    bool dark = false;
    float lodMin = 0.0;
    float nearestFront = 1.0e9;

    for (int si = 0; si < Slots; si++) {
        if (dark) break;
        vec4 ta = slotTexel(si, 0);
        if (slotTexel(si, 6).w <= 0.0) continue;
        float m = max(ta.w, 0.0);
        vec3 p0 = -ta.xyz;
        float camR = length(p0);
        float tcl = -dot(d, p0);
        float reach = reachOf(si, m);
        if (tcl <= 0.0 && camR > reach) continue;
        vec3 Q = p0 + d * tcl;
        float blin = length(Q);
        if (blin > reach) continue;
        Hole h = loadHole(si);
        if (s < 0.0) s = distAt(Sampler1, uv);
        float rsb = RS0 * m;
        float front = tcl - sqrt(max(m * m - blin * blin, 0.0));
        bool inFront = s < front;
        bool ahead = tcl > 0.0;
        float taper0 = (h.dot ? DOT_TAPER_START : TAPER_START) * m;
        float taper1 = (h.dot ? DOT_TAPER_END : TAPER_END) * m;
        // angles about the hole as the camera sees it
        vec3 nb = camR > 1.0e-6 ? p0 / camR : vec3(0.0, 0.0, 1.0);
        vec3 ub = cross(vec3(0.0, 1.0, 0.0), nb);
        ub = length(ub) < 1.0e-6 ? vec3(1.0, 0.0, 0.0) : normalize(ub);
        vec3 vb = cross(nb, ub);
        float qx = dot(Q, ub);
        float qy = dot(Q, vb);
        float phiPix = atan(qy, qx);
        float pxb = max(camR, 0.3) * PixelAngle;

        vec3 eh = vec3(0.0);
        float trh = 1.0;
        bool cap = false;
        bool bent = false;
        bool zone = false;
        vec2 uvNew = uv;
        float regh = 0.0;

        if (m > 1.0e-4) {
            bool discOn = h.discAlpha > 0.01 && !h.dot;
            float rb = max(MARCH_RS * rsb, discOn ? DISC_OUT * h.discScale + 0.3 : 0.0);
            bool strong = (ahead || camR < rb) && blin < rb && !(inFront && s < tcl - rb) && h.capture;
            bool weak = ahead && !strong && blin < taper1 && !inFront;
            if (strong) {
                zone = true;
                regh = 1.0;
                vec3 e;
                int st = trace(h, d, p0, rsb, camR, tcl, blin, s, inFront, discOn || h.plunge > 0.0, eh, trh, e);
                if (!inFront) {
                    if (st == 0) {
                        vec2 u2;
                        if (backdrop(h, cross(e, cross(p0, d)), e, m, u2)) {
                            uvNew = u2;
                            bent = true;
                        }
                    } else {
                        cap = true;
                    }
                    // the shadow's edge, softened over about a pixel
                    if (abs(blin - m) < 1.6 * pxb) {
                        trh *= smoothstep(m - 0.8 * pxb, m + 0.8 * pxb, blin);
                        if (cap) {
                            cap = false;
                            uvNew = clamp(project(h.c), 0.0, 1.0);
                            bent = true;
                        }
                        lodMin = max(lodMin, 4.0);
                    }
                }
            } else if (weak) {
                zone = true;
                float bw = blin / rsb;
                float alpha = h.capture ? weakFromCamera(bw, camR / rsb)
                        : weakBend(max(bw, 3.2)) * bw * bw / (bw * bw + 9.0);
                alpha *= h.lensGain * (1.0 - smoothstep(taper0, taper1, blin));
                vec3 lb = cross(p0, d);
                vec3 nl = normalize(lb);
                vec3 e = d * cos(alpha) + cross(nl, d) * sin(alpha);
                vec2 u2;
                if (backdrop(h, cross(e, lb), e, m, u2)) {
                    uvNew = u2;
                    bent = true;
                }
                regh = max(regh, 1.0 - smoothstep(DISC_OUT, DISC_OUT + 2.5, blin / max(m, 1.0e-3)));
            }
        }
        // the burst's lensing shock: a refracting shell with no light of its own
        if (h.shockGain > 0.0) {
            float x = (blin - h.shockR) / SHOCK_THICKNESS;
            if (ahead && !inFront && abs(x) < 3.5) {
                zone = true;
                float bp = max(blin - SHOCK_PUSH * h.shockGain * x * exp(-x * x), 0.0);
                vec2 u2 = project(h.c + Q * (bp / max(blin, 1.0e-9)));
                if (u2.x >= -0.5) {
                    uvNew = clamp(u2, 0.0, 1.0);
                    bent = true;
                }
                regh = max(regh, exp(-x * x));
            }
        }
        // light that is not the disc
        if (h.flash > 0.0 && ahead) {
            eh += 30.0 * h.flash * exp(-pow(blin / 0.32, 2.0)) * blackbody(FLASH_T).rgb;
        }
        if (h.dot && h.ring > 0.0 && m > 1.0e-4 && ahead && !inFront) {
            vec3 app = cross(nb, h.axis);
            float cosd = cos(phiPix - atan(dot(app, vb), dot(app, ub)));
            float w = 0.06 * m + 0.7 * pxb;
            float ring = exp(-pow((blin - m * 1.07) / w, 2.0));
            vec4 c = blackbody(DOT_RING_T * (1.0 + 0.28 * cosd));
            eh += 1.5 * h.ring * ring * c.a * (0.55 + 0.45 * pow(1.0 + cosd, 1.5)) * c.rgb;
            regh = max(regh, ring);
        }
        if (m >= 1.0e-3 && ahead && !inFront) {
            vec3 hot = blackbody(SWALLOW_T).rgb;
            for (int k = 0; k < h.swallows; k++) {
                vec4 sw = slotTexel(si, 8 + k);
                float ang = atan(dot(sw.xyz, vb), dot(sw.xyz, ub));
                float age = sw.w;
                float kk = max(0.0, 1.0 - age / SWALLOW_RING_TICKS);
                float dang = abs(mod(phiPix - ang + PI, TAU) - PI);
                float arc = exp(-pow(dang / 0.42, 2.0)) * exp(-pow((blin - m * 1.05) / (0.07 * m + pxb), 2.0));
                eh += 5.0 * pow(kk, 1.3) * arc * hot;
                if (age < SWALLOW_FLASH_TICKS) {
                    float kf = 1.0 - age / SWALLOW_FLASH_TICKS;
                    vec2 sp = vec2(cos(ang), sin(ang)) * m * 1.06;
                    float spot = exp(-(pow(qx - sp.x, 2.0) + pow(qy - sp.y, 2.0)) / pow(0.1 * m + pxb, 2.0));
                    eh += 24.0 * pow(kf, 1.5) * spot * hot;
                }
            }
        }
        if (zone || eh.r + eh.g + eh.b > 0.0) {
            touched = true;
            keepAll = keepAll && inFront;
            nearestFront = min(nearestFront, front);
        }
        // fold this lens in: the lenses further out see the image as this one bends it
        float vis = h.vis;
        E += trAcc * eh * vis;
        trAcc *= mix(1.0, trh, vis);
        region = max(region, regh * vis);
        if (cap) {
            trAcc *= 1.0 - vis;
            dark = vis >= 1.0;
        } else if (bent) {
            uv = mix(uv, uvNew, vis);
            d = rayAt(uv);
            s = -1.0;
        }
    }

    // the aim marker: a faint lens with a faint shadow where the hole would form (drawn under the lenses)
    if (Aim.w > 0.5 && !dark) {
        vec3 p0 = -Aim.xyz;
        float tcl = -dot(d, p0);
        vec3 Q = p0 + d * tcl;
        float b = length(Q);
        if (tcl > 0.0 && b < 3.2) {
            if (s < 0.0) s = distAt(Sampler1, uv);
            if (s >= tcl - 0.2) {
                float t = AimState.x;
                float breathe = 1.0 + 0.12 * sin(t * TAU / AIM_BREATH_TICKS);
                float delta = 0.42 * breathe * b / (b * b + 1.0) * (1.0 - smoothstep(1.6, 3.0, b));
                float darken = 0.26 * (1.0 - smoothstep(0.45, 1.05, b));
                if (AimState.y > 0.5) {
                    float ph = mod(t, AIM_RIPPLE_TICKS) / AIM_RIPPLE_TICKS;
                    float x = (b - (2.3 - 1.3 * ph)) / 0.22;
                    float amp = sin(PI * ph);
                    delta += 0.18 * amp * x * exp(-x * x);
                    darken += 0.11 * amp * exp(-x * x);
                }
                vec2 u2 = project(Aim.xyz + Q * (max(b - delta, 0.0) / max(b, 1.0e-9)));
                if (u2.x >= -0.5) uv = clamp(u2, 0.0, 1.0);
                trAcc *= 1.0 - darken;
                touched = true;
                keepAll = false;
                region = max(region, 1.0 - smoothstep(2.0, 3.2, b));
            }
        }
    }

    // the bent sample's footprint from the neighbours' sample points picks the mip level (uniform control flow here)
    vec2 fx = dFdx(uv * OutSize);
    vec2 fy = dFdy(uv * OutSize);
    float lod = max(log2(clamp(max(length(fx), length(fy)), 1.0, 64.0)), lodMin);
    // pixels no lens reaches are left alone: the targets were cleared to zero, the composite keeps the frame there
    if (!touched) discard;
    // the hand (under a pack, in depth copy B) stays in front of everything
    float sB = distAt(Sampler2, uv0);
    if (sB < 0.6) discard;
    vec3 base = texelFetch(Sampler0, pix, 0).rgb;
    vec3 bg = dark ? vec3(0.0) : textureLod(Sampler0, uv, lod).rgb * trAcc;
    // behind water or glass that is nearer than the hole: the hole and the pack's own pixel, 60 / 40
    if (sB < distAt(Sampler1, uv0) - 0.05 && sB < nearestFront) {
        bg = mix(bg, base, 0.4);
        E *= 0.6;
    }
    float lum = dot(E, vec3(0.2126, 0.7152, 0.0722));
    vec3 es = max(vec3(lum) + (E - vec3(lum)) * EMIT_SATURATION, vec3(0.0));
    outLayer = vec4(bg, max(region, 1.0 / 255.0));
    outEmit = vec4(es, keepAll ? 1.0 : 0.0);
}
