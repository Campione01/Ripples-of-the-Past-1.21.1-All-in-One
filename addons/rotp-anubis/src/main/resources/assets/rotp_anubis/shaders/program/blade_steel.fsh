#version 330 core

// What the second blade does to the steel it leans on, next to its back only: its shadow, and a little of the light that comes through it.
#include "blade_glass_field.glsl"

in vec3 at;

layout(location = 0, index = 0) out vec4 added;
layout(location = 0, index = 1) out vec4 left;  // the share of the picture that stays

void main() {
    if (isBehindPicture()) discard;
    float s = along(at.xy), c = across(at.xy);
    float back = smoothstep(-1.1, 1.5, c) * smoothstep(-5.6, -3., s) * (1. - smoothstep(Until - .5, Until + .5, s)) * shown;
    if (back <= 0.) discard;
    float m;
    stir(vec3(at.xy, 0.), m);
    left = vec4(mix(vec3(1.), vec3(.40, .37, .45), clamp(back * (.40 + .70 * m), 0., .80) * mix(1., .70, Eye)), 1.);
    vec3 amber = vec3(.95, .66, .27) * mix(1., .20, night()) * (.02 + .115 * Eye) * smoothstep(.1, 1.7, c) * smoothstep(-3.6, -.6, s)
            * smoothstep(7.5, 3., s) * smoothstep(.35, .70, noise(vec3(s * .42 - Seconds * .25, 1., 4.)));
    added = vec4(amber * placeLight * shown, 0.);
}
