#version 330 core
// One screen-covering triangle for the black hole's passes (BLACKHOLE-FX.md 6.2).

in vec3 Position;

void main() {
    gl_Position = vec4(Position.xy, 0.0, 1.0);
}
