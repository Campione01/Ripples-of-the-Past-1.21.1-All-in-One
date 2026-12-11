#version 330 core
// The effects' distances for the depth of field (CANON-FX.md 12.3): one instance per effect, its screen rectangle.
#include "realfx_common.glsl"

in vec4 aRect;       // frame pixels: x0, y0, x1, y1
in float aDistance;  // the effect's distance from the camera

flat out float vDistance;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vec2 p = mix(aRect.xy, aRect.zw, corner);
    gl_Position = vec4(p / FullSize * 2.0 - 1.0, 0.0, 1.0);
    vDistance = aDistance;
}
