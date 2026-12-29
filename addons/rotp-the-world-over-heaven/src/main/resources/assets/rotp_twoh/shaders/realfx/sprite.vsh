#version 330 core
// Soft sprites (CANON-FX.md 12.3; realfx.sprite), one instance each: a screen-aligned quad around the projected centre,
// 1.2 times the sprite's radius in pixels (never under 0.6) plus its trail: a turned flake's corners reach 1.18 times
// it, a turned puff's edge 1.175 times; a glowing point's halo is drawn out to 4 times it, where it has faded. Kinds: 0 a smoke puff, 1 a square flake
// (both into the volume layer), 2 a glowing point, 3 a glowing flake, 4 a ball of light (all into the emission layer).
#include "realfx_common.glsl"

in vec4 aPos;        // camera-relative centre, radius in blocks
in vec4 aColor;      // smoke and flakes: albedo (linear) and opacity; glows: rgb x intensity, 1
in vec4 aParams;     // kind, atlas slice, rotation (radians), depth softness in blocks
in vec4 aTrail;      // a world-space trail behind the sprite (it smears back along it), 1 when lit by the sky

flat out vec4 vColor;
flat out vec4 vParams;
flat out vec2 vCentre;   // frame pixels
flat out vec2 vTrail;    // frame pixels, the screen projection of the trail
flat out float vRadius;  // frame pixels
flat out float vZ;       // view depth of the centre
flat out float vLit;
flat out float vSize;   // the radius in blocks

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    float zc = dot(aPos.xyz, Fwd);
    vZ = zc;
    vColor = aColor;
    vParams = aParams;
    vLit = aTrail.w;
    vSize = aPos.w;
    if (zc <= 0.1) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vCentre = vec2(0.0);
        vTrail = vec2(0.0);
        vRadius = 1.0;
        return;
    }
    vec2 c = projectPx(aPos.xyz);
    vec2 tail = dot(aTrail.xyz, aTrail.xyz) > 0.0 ? projectPx(aPos.xyz - aTrail.xyz) : c;
    vec2 trail = tail.x < -0.5 ? vec2(0.0) : c - tail;
    float rp = max(aPos.w / (zc * PixelAngle), 0.6);
    float ext = (abs(aParams.x - 2.0) < 0.5 ? 4.0 : 1.2) * rp + abs(trail.x) + abs(trail.y) + 1.0;
    vCentre = c;
    vTrail = trail;
    vRadius = rp;
    vec2 p = c + corner * ext;
    gl_Position = vec4(p / FullSize * 2.0 - 1.0, 0.0, 1.0);
}
