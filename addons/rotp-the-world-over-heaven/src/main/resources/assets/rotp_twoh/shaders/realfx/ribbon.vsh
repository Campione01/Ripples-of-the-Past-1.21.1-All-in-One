#version 330 core
// Lines of light (CANON-FX.md 12.3; realfx.ribbon), one instance per segment: a camera-facing quad around the segment
// as wide as the line can reach (3 core widths, or 3 glow widths; never under 0.7 / 1.2 pixel).
#include "realfx_common.glsl"

in vec4 aA;          // camera-relative start, intensity there
in vec4 aB;          // camera-relative end, intensity there
in vec4 aWidths;     // core width, glow width, the medium's opacity, mode (0 core, 1 glow and medium)
in vec3 aColor;      // core: rgb x core intensity; glow: rgb x glow intensity
in vec3 aTint;       // the medium's colour (linear)

flat out vec4 vA;
flat out vec4 vB;
flat out vec4 vWidths;
flat out vec3 vColor;
flat out vec3 vTint;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vec3 a = aA.xyz;
    vec3 b = aB.xyz;
    vec3 p = mix(a, b, corner.x);
    vec3 along = b - a;
    float len = length(along);
    along = len > 1.0e-6 ? along / len : vec3(0.0, 1.0, 0.0);
    vec3 side = cross(along, normalize(p));
    side = length(side) > 1.0e-6 ? normalize(side) : vec3(1.0, 0.0, 0.0);
    float px = max(dot(p, Fwd), 0.05) * PixelAngle;
    float ext = aWidths.w < 0.5 ? 3.0 * max(aWidths.x, 0.7 * px) : 3.0 * max(aWidths.y, 1.2 * px);
    p += side * (corner.y * 2.0 - 1.0) * ext + along * (corner.x * 2.0 - 1.0) * ext;
    gl_Position = ViewProj * vec4(p, 1.0);
    vA = aA;
    vB = aB;
    vWidths = aWidths;
    vColor = aColor;
    vTint = aTint;
}
