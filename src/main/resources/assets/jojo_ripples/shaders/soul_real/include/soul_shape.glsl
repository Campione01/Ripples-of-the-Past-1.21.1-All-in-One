// A soul's cloud before its erosion (needs soul_common.glsl): one continuous ring dome held as a dimensional profile (a
// flat base, a crown of six peaks, an opening in the middle), a skirt hanging from its outer half, an ascension's walls
// beside its path under the skirt, and two strands rising from the body while it forms, all carved by the Perlin-Worley
// billows. Smooth at the scale of a few tenths of a block, so it is baked each frame into a grid round the soul
// (shape.fsh) that the march reads; the fine erosion is the march's own. Techniques: Schneider and Vos (SIGGRAPH 2015,
// 2017) and Schneider (Nubis, 2022, 2023). As tools/preview_realistic.py Cloud.dome, skirt, wisps and density, and
// tools/preview_real_motion.py for an ascension's way.

#include "soul_noise.glsl"

// each soul's crown peaks round the ring before the clock's turn: a row a soul, the angle over 2 pi
uniform sampler2D Peaks;

const float R_OUT = 7.2;
const float BASE_LIFT = 0.35;
const float LIFT_FROM = 1.5;
const float LIFT_TO = 5.5;
const float BASE_SOFT = 0.45;
const float TOP_LOW = 1.8;
const float TOP_RISE = 1.8;
const float TOP_NOISE = 0.9;
const float SINK = 0.3;
const float W_DOME = 1.0;
const float SKIRT_IN = 3.0;
const float SKIRT_OUT = 6.0;
const float SKIRT_DOWN = 3.0;
const float W_SKIRT = 1.0;
const float TWIST = 0.25;
const float SKIRT_LOBES = 5.0;
const float SKIRT_FALL = 0.8;
const float SKIRT_ERODE = 0.5;
const float SKIRT_CUT = 0.3;
const float K_DOME = 0.6;
const float K_SKIRT = 0.62;
const float R_LO = 0.30;
const float R_HI = 0.80;
// an ascension's skirt stands clear of the way it takes, ahead and behind (the sine off it, up to where it is clear and
// from where it is whole)
const float GAP_CLEAR = 0.5;
const float GAP_WHOLE = 0.76;
// the walls beside its path, over the place of death: from their hem to where the skirt takes over under a crown
// WALL_CROWN up (as high as the crown hangs, under another), how far from the path their middles hang (farther below,
// as an arch opens), and their half length and width before the erosion
const float WALL_CROWN = 10.5;
const float WALL_LOW = 3.0;
const float WALL_TOP = 7.8;
const float WALL_OFF_TOP = 3.0;
const float WALL_OFF_LOW = 3.5;
const float WALL_LENGTH = 2.3;
const float WALL_WIDTH = 1.05;
// a level distance from the path's slope overstates how far it is by at most this
const float SLOPE = 0.64;
// the strands: how much wider and how far round they coil a block up; along an ascension's path 0.7 to 1.8 wide and
// 0.65 of a turn over their 4.55 blocks; an ascension's over a rise of STRANDS_RISE (a life of 200 ticks), stretched
// over its own (SoulRealLook.STRANDS_RISE)
const vec2 COIL = vec2(0.18, 1.7);
const vec2 COIL_ALONG_PATH = vec2(0.242, 0.898);
const float STRANDS_RISE = 8.0;
const float ERODE_TOP = 0.90;
const float ERODE_LOW = 1.10;
const float COVERAGE_FULL = 0.66;
const float ERODE_FULL = 0.62;

// A point's place round the ring, shared by every part of the shape there: its distance from the axis and angle, the
// base under it, the section's middle and half width, and the crown's peaks there.
struct Ring {
    float r;
    float th;
    float yb;
    float rm;
    float hw;
    float peak;
};

// how far along its way an ascending soul's path is, a height over the place of death (SoulAscensionMotion.outAt),
// from nodes at every eighth of its rise
float pathOut(Shot s, float y) {
    float at = clamp(8.0 * y / max(s.rise, 0.05), 0.0, 7.999);
    int k = int(at);
    return mix(soulValue(s.index, SLOT_PATH + k), soulValue(s.index, SLOT_PATH + k + 1), at - float(k));
}

// a point from an ascension's path: along its way from the path at that height, the height over the place of death,
// across
vec3 fromPath(Shot s, vec3 p) {
    // the world's up in the soul's frame
    vec2 up = vec2(s.out_.y, s.up.y);
    vec2 q = p.xy - s.anchor;
    float y = dot(q, up);
    return vec3(dot(q, vec2(up.y, -up.x)) - pathOut(s, y), y, p.z);
}

Ring ringAt(Shot s, vec3 p) {
    Ring g;
    g.r = length(p.xz);
    g.th = atan(p.z, p.x);
    float lift = smoothstep(LIFT_FROM, LIFT_TO, g.r);
    g.yb = s.crown - BASE_BELOW + BASE_LIFT * lift * lift;
    float ro = s.opening * (1.0 + 0.16 * sin(5.0 * g.th + s.phases.x));
    float big = R_OUT * (1.0 + 0.06 * sin(3.0 * g.th + s.phases.y));
    g.rm = 0.5 * (ro + big);
    g.hw = 0.5 * (big - ro);
    g.peak = textureLod(Peaks, vec2((g.th - s.peakTurn) / (2.0 * PI), (float(s.index) + 0.5) / 2.0), 0.0).r;
    return g;
}

// the ring dome: its distance inside (blocks, negative outside), how high a point stands in it, its width
vec3 dome(Shot s, Ring g, float y, float nr) {
    float top = s.crown + TOP_LOW + TOP_RISE * clamp(g.peak + TOP_NOISE * (nr - 0.5), 0.0, 1.0);
    // the cross-section: the profile falls off as an ellipse's norm from the section's middle, so that every level the
    // erosion leaves as the surface has the same round shape; the section sinks a little below the flat base
    float bottom = g.yb - SINK * g.hw;
    float halfH = 0.5 * (top - bottom);
    float u = abs(g.r - g.rm) / g.hw;
    float v = abs(y - 0.5 * (top + bottom)) / halfH;
    float e = sqrt(u * u + v * v);
    float core = min(g.hw, halfH);
    float width = W_DOME * core;
    float d = min((1.0 - e) * core, (y - g.yb) * (width / BASE_SOFT));
    return vec3(d, clamp((y - g.yb) / (top - g.yb), 0.0, 1.0), width);
}

// the skirt hanging from the dome's outer half: its profile and how far down it hangs (0 at the base)
vec2 skirtAt(Shot s, Ring g, float y) {
    float bottom = s.crown - SKIRT_DOWN;
    float depth = clamp((g.yb - y) / (g.yb - bottom), 0.0, 1.0);
    float hang = 0.5 + 0.5 * sin(SKIRT_LOBES * (g.th + TWIST * max(g.yb - y, 0.0)) + s.phases.z);
    float u = abs(g.r - 0.5 * (SKIRT_IN + SKIRT_OUT)) / (0.5 * (SKIRT_OUT - SKIRT_IN));
    float fall = pow(1.0 - depth, SKIRT_FALL * (1.6 - hang));
    float gap = s.slant > 0.0 ? smoothstep(GAP_CLEAR, GAP_WHOLE, abs(sin(g.th))) : 1.0;
    return vec2(min(min((1.0 - u * u) * fall, 1.0), (g.yb + 1.5 - y) / 0.5) * gap, depth);
}

// an ascension's walls' hem and top over the place of death, under its crown
vec2 wallHeights(Shot s) {
    return s.crown / WALL_CROWN * vec2(WALL_LOW, WALL_TOP);
}

// how far down an ascension's walls a point from its path is (0 at the top)
float wallDepth(Shot s, vec3 q) {
    vec2 h = wallHeights(s);
    return clamp((h.y - q.y) / (h.y - h.x), 0.0, 1.0);
}

// where in the nearer wall's section a point from the path is: 1 long at its edge
vec2 wallSpan(Shot s, vec3 q) {
    return vec2(q.x / WALL_LENGTH, (abs(q.z) - mix(WALL_OFF_TOP, WALL_OFF_LOW, wallDepth(s, q))) / WALL_WIDTH);
}

// an ascension's walls at a point from its path: their profile and how far down they hang (0 at the top)
vec2 wallsAt(Shot s, vec3 q) {
    float depth = wallDepth(s, q);
    vec2 span = wallSpan(s, q);
    float hang = 0.5 + 0.5 * sin(1.9 * q.x + 2.0 * sign(q.z) + s.phases.z);
    float fall = pow(1.0 - depth, SKIRT_FALL * (1.6 - hang));
    float whole = min((1.0 - dot(span, span)) * fall, wallHeights(s).y + 1.0 - q.y);
    return vec2(whole > 0.0 ? whole * (q.z > 0.0 ? s.walls.x : s.walls.y) : whole, depth);
}

// how much of the strands' shaped rise a block of a soul's own is
float strandsAlong(Shot s) {
    return STRANDS_RISE / max(s.rise, 0.05);
}

// the two strands rising from the body while the cloud forms (from the soul's axis, or from its path)
float strands(Shot s, vec3 p) {
    if (s.wisps <= 0.0) {
        return 0.0;
    }
    vec2 coil = s.slant > 0.0 ? COIL_ALONG_PATH : COIL;
    float y = p.y * strandsAlong(s);
    float rad = 0.7 + coil.x * y;
    float a0 = coil.y * y - 0.05 * s.clock + s.seed;
    vec2 c = rad * vec2(cos(a0), sin(a0));
    float w = 0.30 + 0.05 * y;
    vec2 d0 = p.xz - c;
    vec2 d1 = p.xz + c;
    float wv = smoothstep(0.0, 0.8, y) * (1.0 - smoothstep(s.wispHead - 0.8, s.wispHead + 0.6, y));
    return (exp(-dot(d0, d0) / (w * w)) + exp(-dot(d1, d1) / (w * w))) * wv * s.wisps;
}

// a distance that never overstates how far the cloud is (blocks; negative outside); q from the soul's axis, or its path
float bound(Shot s, vec3 p, Ring g, vec3 q) {
    float d = dome(s, g, p.y, 1.0).x;
    if (s.skirt > 0.0) {
        // the skirt hangs within its ring and above its hem: out of them, how far out bounds it (under the hem its
        // profile is 0, which would keep the march from skipping the air under the ring)
        float beyond = max(abs(g.r - 0.5 * (SKIRT_IN + SKIRT_OUT)) - 0.5 * (SKIRT_OUT - SKIRT_IN),
                s.crown - SKIRT_DOWN - p.y);
        if (s.slant > 0.0) {
            beyond = max(beyond, GAP_CLEAR * g.r - abs(p.z));
            vec2 h = wallHeights(s);
            float past = max((length(wallSpan(s, q)) - 1.0) * WALL_WIDTH, max(h.x - q.y, q.y - h.y - 1.0));
            d = max(d, past > 0.0 ? -SLOPE * past : 0.5 * max(wallsAt(s, q).x, 0.0));
        }
        d = max(d, beyond > 0.0 ? -beyond : 0.5 * skirtAt(s, g, p.y).x);
    }
    if (s.wisps > 0.0) {
        // the strands' heights are their shaped rise's; the head's distance is a block's of the soul's own
        float along = strandsAlong(s);
        float reach = 1.3 + ((s.slant > 0.0 ? COIL_ALONG_PATH.x : COIL.x) + 0.05) * q.y * along - length(q.xz);
        d = max(d, min(s.slant > 0.0 && reach < 0.0 ? SLOPE * reach : reach, (s.wispHead + 0.8) / along - q.y));
    }
    return d;
}

// The grid's texel at a point: the profile carved by the billows (0 outside the cloud); how high the point stands in
// the dome where the dome leads, or how far down the skirt where the skirt or a strand does (negative); the billows'
// swirl; the bound. The two parts of the second meet at 0, so that it blends between texels without a step.
vec4 shapeAt(Shot s, vec3 p) {
    Ring g = ringAt(s, p);
    vec3 q = s.slant > 0.0 ? fromPath(s, p) : p;
    float sd = bound(s, p, g, q);
    vec4 n = noiseAt(coords(s, p, R_SCALE, RISE_R * s.clock, noiseTurn(s, p.y)));
    float nr = smoothstep(R_LO, R_HI, n.r);
    vec3 dd = dome(s, g, p.y, nr);
    vec2 sk = s.skirt > 0.0 ? skirtAt(s, g, p.y) : vec2(-1.0, 0.0);
    float pw = strands(s, q);
    float pDome = clamp(dd.x / dd.z, 0.0, 1.0);
    float pSkirt = clamp(sk.x / W_SKIRT, 0.0, 1.0) * s.skirt;
    if (s.slant > 0.0 && s.skirt > 0.0) {
        vec2 walls = wallsAt(s, q);
        float pWalls = clamp(walls.x, 0.0, 1.0);
        sk = vec2(max(sk.x, walls.x), pWalls > pSkirt ? walls.y : sk.y);
        pSkirt = 1.0 - (1.0 - pSkirt) * (1.0 - pWalls);
    }
    float pWisp = clamp(pw, 0.0, 1.0);
    bool lead = pDome >= max(pSkirt, pWisp);
    float place = lead ? dd.y : -sk.y;
    if (s.coverage <= 1.0e-4 || (dome(s, g, p.y, 1.0).x <= 0.0 && sk.x <= 0.0 && pw <= 1.0e-3)) {
        return vec4(0.0, place, n.a, sd);
    }
    // a soft union, so that the skirt runs into the dome without a seam where their edges cross
    float p0 = 1.0 - (1.0 - pDome) * (1.0 - pSkirt) * (1.0 - pWisp);
    float k = lead ? K_DOME : K_SKIRT * (1.0 + SKIRT_CUT * sk.y);
    float cn = max(s.coverage / COVERAGE_FULL, 1.0e-3);
    float pc = clamp((p0 - (1.0 - cn)) / cn, 0.0, 1.0);
    float cut = k * (1.0 - nr);
    return vec4(clamp((pc - cut) / (1.0 - cut), 0.0, 1.0), place, n.a, sd);
}

// how high a point stands in the dome, from the grid's second channel
float heightOf(float place) {
    return max(place, 0.0);
}

// how hard the erosion eats at a point, from the grid's second channel
float erodeOf(Shot s, float place) {
    float e = place >= 0.0 ? ERODE_LOW + (ERODE_TOP - ERODE_LOW) * place : ERODE_LOW * (1.0 - SKIRT_ERODE * place);
    return e * (s.erode / ERODE_FULL);
}
