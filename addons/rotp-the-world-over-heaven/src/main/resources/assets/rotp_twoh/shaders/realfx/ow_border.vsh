#version 330 core
// One stretch of a place's border, along the ground or up a step of it: a strip that lies across the border, wide enough for
// the breath of light beside the line.
#include "realfx_common.glsl"

in vec4 aFrom;    // camera-relative; how far along the border it is, in blocks
in vec4 aTo;      // camera-relative; the same at this end
in vec4 aAcross;  // the unit vector across the border; how much of the line there is

uniform float HalfWide;

out vec2 vAt;     // along the border, and across it, in blocks
out vec3 vPlace;
flat out float vMuch;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vec3 on = mix(aFrom.xyz, aTo.xyz, corner.x);
    // from afar the ground is foreshortened: as wide as three pixels at least
    float far = length(on);
    float wide = max(HalfWide, min(3.0 * far * PixelAngle * far / max(abs(on.y), 0.5), 4.0));
    float side = (corner.y * 2.0 - 1.0) * wide;
    vPlace = on + aAcross.xyz * side;
    vAt = vec2(mix(aFrom.w, aTo.w, corner.x), side);
    vMuch = aAcross.w;
    gl_Position = ViewProj * vec4(vPlace, 1.0);
}
