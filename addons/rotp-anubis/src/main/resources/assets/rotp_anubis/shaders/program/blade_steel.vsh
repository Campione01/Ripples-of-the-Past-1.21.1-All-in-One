#version 330 core

// The sword's own texels once more, a hair before those the game has drawn.
#include "blade_place_light.glsl"

uniform mat4 ToView;      // from texels of the sword
uniform mat4 Projection;
uniform float Nearer;     // its distance from the camera, as a share of the real one

in vec3 Position;
in vec2 Straight;         // the same place on the flat side, with a bent blade laid out straight

out vec3 at;

void main() {
    at = vec3(Straight, Position.z);
    vec4 view = ToView * vec4(Position, 1.);
    lightOfPlace(length(ToView[3].xyz));
    gl_Position = Projection * vec4(view.xyz * Nearer, 1.);
}
