#version 330 core

// Red: here is one of the two. Green: one through how far the user is from the eye there; the nearest wins.

in vec3 at;
out vec4 fragColor;

void main() {
    fragColor = vec4(1.0, 1.0 / max(length(at), 0.05), 0.0, 1.0);
}
