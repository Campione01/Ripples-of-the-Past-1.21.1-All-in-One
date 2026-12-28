// rain_common: what every pass of November Rain's own rain shares. Positions are camera-relative (the camera at the
// origin). OwnRainPass sets every uniform here for every program; a program that does not read one is fine.

uniform vec2 FullSize;      // the frame in pixels
uniform mat4 InvViewProj;   // clip space -> camera-relative world
uniform mat4 ViewProj;      // camera-relative world -> clip space
uniform vec3 CamRight;      // the camera's right
uniform vec3 CamUp;         // the camera's up
uniform vec2 DepthScale;    // the part of the depth copies an upscaler filled (1, 1 with none)
uniform float PixelAngle;   // one frame pixel at one block
uniform float Seconds;      // the drop clock (stops with stopped time)
uniform sampler2D DepthA;   // the opaque scene: raw window depth
uniform sampler2D DepthB;   // with translucent surfaces and the hand
uniform int HasB;           // 0: no copy B this frame, A stands in
uniform sampler2D Copy;     // the final image before this pass
uniform vec3 SunDir;
uniform vec3 SunColor;
uniform vec3 Ambient;

const float RADIUS = 3.0;
const float FAR_START = 48.0;
const float FAR_END = 64.0;

vec3 rayAt(vec2 px) {
    vec4 p = InvViewProj * vec4(px / FullSize * 2.0 - 1.0, 1.0, 1.0);
    return normalize(p.xyz / p.w);
}

float rawDepthAt(sampler2D t, vec2 px) {
    vec2 uv = clamp(px / FullSize, 0.0, 1.0) * DepthScale;
    return texelFetch(t, ivec2(min(uv * FullSize, FullSize - 1.0)), 0).r;
}

// the camera-relative surface a depth copy holds at a frame pixel; w = 0 for the sky
vec4 surfaceAt(sampler2D t, vec2 px) {
    float z = rawDepthAt(t, px);
    if (z >= 1.0) return vec4(0.0);
    vec4 v = InvViewProj * vec4(px / FullSize * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    return vec4(v.xyz / v.w, 1.0);
}

// distance along a unit ray from the camera to the surface a raw window depth puts on it, 1e9 for the sky
float rayDist(vec3 d, float raw) {
    if (raw >= 1.0) return 1.0e9;
    float zn = raw * 2.0 - 1.0;
    vec4 r2 = vec4(ViewProj[0][2], ViewProj[1][2], ViewProj[2][2], ViewProj[3][2]);
    vec4 r3 = vec4(ViewProj[0][3], ViewProj[1][3], ViewProj[2][3], ViewProj[3][3]);
    return (r2.w - zn * r3.w) / (zn * dot(r3.xyz, d) - dot(r2.xyz, d));
}

// what hides the rain at a pixel: depth B (translucent surfaces and the hand), else A
float occluderRaw(vec2 px) {
    if (HasB != 0) return rawDepthAt(DepthB, px);
    return rawDepthAt(DepthA, px);
}

// camera-relative point -> frame pixel; x < -0.5 behind the camera
vec2 projectPx(vec3 p) {
    vec4 c = ViewProj * vec4(p, 1.0);
    if (c.w <= 1.0e-4) return vec2(-1.0);
    return (c.xy / c.w * 0.5 + 0.5) * FullSize;
}

float farFade(float dist) {
    return clamp((FAR_END - dist) / (FAR_END - FAR_START), 0.0, 1.0);
}

vec3 toLinear(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(2.2));
}

vec3 toDisplay(vec3 c) {
    return pow(max(c, vec3(0.0)), vec3(1.0 / 2.2));
}
