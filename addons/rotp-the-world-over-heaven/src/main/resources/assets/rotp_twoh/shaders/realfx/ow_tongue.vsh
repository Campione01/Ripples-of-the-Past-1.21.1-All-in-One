#version 330 core
// One tongue of the Stand's aura that stands in the room, from its root over a middle point to its tip, with a dark haze
// beside it where asked (Tongues): a rectangle of the picture round them.
#include "realfx_common.glsl"

in vec4 aRoot;  // camera-relative, the tongue's half width at the root in blocks
in vec4 aMid;   // camera-relative, 0 to 1: how much of it there is
in vec4 aTip;   // camera-relative, a number of its own
in vec4 aMore;  // the haze: its middle, camera-relative, and its radius (0: none)
in float aClock; // ticks: the frame's, or the own one of the body it stands on

flat out vec2 vRoot;    // all in blocks on the picture, at the root's distance
flat out vec2 vMid;
flat out vec2 vTip;
flat out vec2 vHaze;
flat out vec4 vShape;   // half width, how much, its number, the haze's radius
flat out float vPixel;  // a frame pixel in blocks
flat out float vZ;
flat out float vClock;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    float z = dot(aRoot.xyz, Fwd);
    vZ = z;
    vClock = aClock;
    vPixel = max(z, 0.1) * PixelAngle;
    vShape = vec4(aRoot.w, aMid.w, aTip.w, aMore.w);
    vec2 root = projectPx(aRoot.xyz);
    vec2 mid = projectPx(aMid.xyz);
    vec2 tip = projectPx(aTip.xyz);
    vec2 haze = projectPx(aMore.xyz);
    vRoot = root * vPixel;
    vMid = mid * vPixel;
    vTip = tip * vPixel;
    vHaze = haze * vPixel;
    if (z <= 0.1 || min(mid.x, tip.x) < -0.5 && min(dot(aMid.xyz, Fwd), dot(aTip.xyz, Fwd)) <= 0.1) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    float r = 1.6 * aRoot.w / vPixel + 2.0;
    float h = 1.2 * aMore.w / vPixel;
    vec2 low = min(min(root, mid), tip) - r;
    vec2 high = max(max(root, mid), tip) + r;
    low = min(low, haze - h);
    high = max(high, haze + h);
    gl_Position = vec4(mix(low, high, corner) / FullSize * 2.0 - 1.0, 0.0, 1.0);
}
