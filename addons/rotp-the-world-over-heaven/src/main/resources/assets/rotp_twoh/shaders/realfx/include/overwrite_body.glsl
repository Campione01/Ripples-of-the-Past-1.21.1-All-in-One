// overwrite_body: what a write runs over (ow_dark.fsh): the surface at a pixel, a body and the ground round it with the
// game's round shadow there, a block. Needs realfx_common, realfx_noise, realfx_light.

uniform sampler2D FrameCopy; // the frame as it is without the effects (display values)
uniform sampler2D DepthB;    // the depth with the bodies in it: Iris draws them after depth copy A is taken
uniform bool OnBlock;        // a block is written, or a thing that is no body
uniform vec3 Base;           // a body's feet, a block box's lowest corner; camera-relative
uniform vec3 Extent;         // a body's width, height, width; a block box's size
uniform float Reach;         // how far from a body's axis the write goes, in blocks
uniform float Age;           // ticks
uniform float Seed;
uniform float Strength;      // a body: 0 to 1, what the light on the hand that wrote leaves to it
uniform bool OwnEyes;        // the camera is in this body
uniform bool Pack;           // a shader pack has drawn the frame
uniform sampler2D ShadowShape; // the round shadow the game draws under a body: its picture,
uniform float ShadowSize;    // its radius in blocks, 0 for none,
uniform float ShadowWeight;  // and how dark it is: by the distance,
uniform float ShadowLight;   // and by the light of the place

float day; // 0 where the place is dark, 1 under the noon sun

float dayNow() {
    return clamp((dot(SunColor + Ambient, REALFX_LUMA) - 0.10) / 1.40, 0.0, 1.0);
}

// a front with a sharp side ahead and a long one behind
float front(float ahead, float sharp, float soft) {
    float q = ahead > 0.0 ? ahead / sharp : ahead / soft;
    return exp(-q * q);
}

// 1 on the body itself, 0 on the ground and the walls beside it
float onTheBody(vec3 p) {
    float halfWide = 0.5 * Extent.x;
    float side = max(abs(p.x), abs(p.z));
    return OwnEyes ? 0.0 : (1.0 - smoothstep(halfWide + 0.22, halfWide + 0.34, side)) * smoothstep(0.004, 0.02, p.y);
}

vec3 chestOf() {
    return vec3(0.0, 0.62 * Extent.y, 0.0);
}

// how much of the picture the game's round shadow has taken at a point of the ground, 0 to 1; as it draws it
float shadowAt(vec3 p) {
    if (ShadowSize <= 0.0 || p.y > 0.06) return 0.0;
    vec2 at = 0.5 - p.xz / (2.0 * ShadowSize);
    if (any(lessThan(at, vec2(0.0))) || any(greaterThan(at, vec2(1.0)))) return 0.0;
    return clamp((ShadowWeight + 0.5 * min(p.y, 0.0)) * ShadowLight, 0.0, 1.0) * textureLod(ShadowShape, at, 0.0).a;
}

// the slow and the fine noise at a point; it climbs, but on a block it stands still, for what the front has passed there
// has changed for good
vec2 noiseAt(vec3 p) {
    vec3 shift = vec3(Seed * 3.7, 0.0, Seed * 7.1);
    float climbs = OnBlock ? 0.0 : Age;
    return vec2(fbm2(p * 1.5 + shift - vec3(0.0, 0.045 * climbs, 0.0)),
            fbm3(p * 5.0 + shift * 1.7 - vec3(0.0, 0.07 * climbs, 0.0)));
}

// the surface at a pixel from Base; false where there is none, or the write does not reach it
bool surfaceOf(vec2 px, out vec3 p) {
    vec4 s = surfaceAt(DepthB, px);
    p = s.xyz - Base;
    // under a pack the hand is in this depth; the composite leaves everything nearer than this alone
    if (s.w <= 0.0 || dot(s.xyz, s.xyz) < 0.36) return false;
    vec3 wide = OnBlock ? vec3(0.45) : vec3(OwnEyes ? 5.0 * Reach : 1.15 * Reach);
    vec3 lo = OnBlock ? -wide : vec3(-wide.x, -0.45 * Reach - (OwnEyes ? Reach : 0.0), -wide.z);
    vec3 hi = OnBlock ? Extent + wide : vec3(wide.x, 1.2 * Extent.y + (OwnEyes ? Reach : 0.0), wide.z);
    return !any(lessThan(p, lo)) && !any(greaterThan(p, hi));
}

// what goes into the SURFACE layer: the composite adds it after saturating it, so this is the inverse of that. It also
// shows at 60 % what lies behind a surface nearer than depth copy A, and with Iris every body is one, for A is taken before
// the bodies are drawn; this light is on that nearer surface itself
vec4 toSurface(vec3 give, vec2 px) {
    vec3 ray = rayAt(px);
    bool behind = rayDist(ray, rawDepthAt(DepthB, px)) < rayDist(ray, rawDepthAt(DepthA, px)) - 0.05;
    float l = dot(give, REALFX_LUMA);
    return vec4((vec3(l) + (give - vec3(l)) / REALFX_EMIT_SATURATION) / (behind ? 0.6 : 1.0), 0.0);
}
