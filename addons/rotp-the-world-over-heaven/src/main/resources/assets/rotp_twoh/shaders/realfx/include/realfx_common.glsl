// realfx_common: what every realistic-FX program shares (CANON-FX.md 12.3). Positions are camera-relative world space
// (the camera at the origin); CamPos puts them back in the world where something must stay fixed to it (noise).
// RealFxRenderer sets every uniform here for every program; a program that does not read one is fine.

uniform vec2 FullSize;      // the frame in pixels
uniform vec2 TargetSize;    // the target this pass writes (the frame, or the volume target)
uniform mat4 InvViewProj;   // clip space -> camera-relative world
uniform mat4 ViewProj;      // camera-relative world -> clip space
uniform vec3 CamPos;        // the camera in the world
uniform vec3 Fwd;           // the camera's forward
uniform vec3 CamRight;      // the camera's right
uniform vec3 CamUp;         // the camera's up
uniform vec2 DepthScale;    // the part of the depth copies a pack's upscaler filled (1, 1 with none)
uniform float PixelAngle;   // one frame pixel at one block: 2 / (P11 x height)
uniform float Time;         // ticks (the canon FX clock)
uniform sampler2D DepthA;   // the opaque scene: raw window depth (R32F copy)

// the centre of the frame pixels a texel of this target covers
vec2 fullPx(vec2 fragCoord) {
    return (floor(fragCoord) + 0.5) * (FullSize / TargetSize);
}

// the unit ray through a frame pixel
vec3 rayAt(vec2 px) {
    vec4 p = InvViewProj * vec4(px / FullSize * 2.0 - 1.0, 1.0, 1.0);
    return normalize(p.xyz / p.w);
}

float rawDepthAt(sampler2D t, vec2 px) {
    vec2 uv = clamp(px / FullSize, 0.0, 1.0) * DepthScale;
    return texelFetch(t, ivec2(min(uv * FullSize, FullSize - 1.0)), 0).r;
}

// camera-relative position of the surface a depth copy holds at a frame pixel; w = 0 for the sky
vec4 surfaceAt(sampler2D t, vec2 px) {
    float z = rawDepthAt(t, px);
    if (z >= 1.0) return vec4(0.0);
    vec4 v = InvViewProj * vec4(px / FullSize * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return vec4(v.xyz / v.w, 1.0);
}

// distance along a unit ray d (from the camera) to the surface a raw window depth puts on it, 1e9 for the sky: exact
// for any projection (the view bobbing is in it), one division instead of an unprojection
float rayDist(vec3 d, float raw) {
    if (raw >= 1.0) return 1.0e9;
    float zn = raw * 2.0 - 1.0;
    vec4 r2 = vec4(ViewProj[0][2], ViewProj[1][2], ViewProj[2][2], ViewProj[3][2]);
    vec4 r3 = vec4(ViewProj[0][3], ViewProj[1][3], ViewProj[2][3], ViewProj[3][3]);
    return (r2.w - zn * r3.w) / (zn * dot(r3.xyz, d) - dot(r2.xyz, d));
}

// distance along the pixel's ray to the opaque scene, 1e9 for the sky
float sceneDist(vec2 px) {
    vec4 s = surfaceAt(DepthA, px);
    return s.w > 0.0 ? length(s.xyz) : 1.0e9;
}

// view depth (along the forward axis) of the opaque scene, 1e9 for the sky
float sceneViewZ(vec2 px) {
    vec4 s = surfaceAt(DepthA, px);
    return s.w > 0.0 ? dot(s.xyz, Fwd) : 1.0e9;
}

// camera-relative point -> frame pixel; x < -0.5 when it is behind the camera
vec2 projectPx(vec3 p) {
    vec4 c = ViewProj * vec4(p, 1.0);
    if (c.w <= 1.0e-4) return vec2(-1.0);
    return (c.xy / c.w * 0.5 + 0.5) * FullSize;
}

// enter and exit of a ray from the camera with an upright cylinder (c: the centre of its base, relative); t0 >= t1: none
vec2 cylinderHit(vec3 d, vec3 c, float r, float h0, float h1) {
    vec2 oc = -c.xz;
    float a = max(dot(d.xz, d.xz), 1.0e-9);
    float b = 2.0 * dot(oc, d.xz);
    float cc = dot(oc, oc) - r * r;
    float disc = b * b - 4.0 * a * cc;
    if (disc <= 0.0) return vec2(1.0, 0.0);
    float sq = sqrt(disc);
    float ta = (-b - sq) / (2.0 * a);
    float tb = (-b + sq) / (2.0 * a);
    float ty0 = -1.0e9;
    float ty1 = 1.0e9;
    if (abs(d.y) > 1.0e-9) {
        float ya = (c.y + h0) / d.y;
        float yb = (c.y + h1) / d.y;
        ty0 = min(ya, yb);
        ty1 = max(ya, yb);
    } else if (0.0 < c.y + h0 || 0.0 > c.y + h1) {
        return vec2(1.0, 0.0);
    }
    return vec2(max(max(ta, ty0), 0.05), min(tb, ty1));
}
