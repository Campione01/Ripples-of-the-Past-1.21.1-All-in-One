#version 330 core

// One slice of the second blade, side by side with the sword: a rectangle along the blade, two triangles with no vertex buffer. Behind a
// bent blade it is a strip of several, laid out straight for whoever paints it and bent only where it is seen.
#include "blade_place_light.glsl"

uniform mat4 ToView;      // from texels of the sword
uniform mat4 Projection;
uniform vec2 Along;
uniform vec2 Across;
uniform vec2 Middle;
uniform vec4 Bounds;      // from where to where along, then across, from the middle
uniform float Depths;     // before (or behind) the middle of the steel
uniform float Pieces;     // of the strip, 1 for a straight blade
uniform vec3 Bow;         // how far the middle of the blade lies across at a way along: what goes with its square, with itself, and the rest

out vec3 at;

const vec2 PLACES[6] = vec2[6](vec2(0., 0.), vec2(1., 0.), vec2(1., 1.), vec2(0., 0.), vec2(1., 1.), vec2(0., 1.));
const float MIDDLE_DEEP = 8.;

void main() {
    vec2 place = PLACES[gl_VertexID % 6];
    float way = mix(Bounds.x, Bounds.y, (float(gl_VertexID / 6) + place.x) / Pieces);
    at = vec3(Middle + Along * way + Across * mix(Bounds.z, Bounds.w, place.y), Depths);
    vec2 seen = at.xy + Across * ((Bow.x * way + Bow.y) * way + Bow.z);
    lightOfPlace(length((ToView * vec4(Middle, MIDDLE_DEEP, 1.)).xyz));
    gl_Position = Projection * ToView * vec4(seen, MIDDLE_DEEP + at.z, 1.);
}
