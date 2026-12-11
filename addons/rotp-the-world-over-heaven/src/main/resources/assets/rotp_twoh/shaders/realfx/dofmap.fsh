#version 330 core
// The nearest effect's distance (min-blended; cleared to 1e4).
flat in float vDistance;
out vec4 fragColor;

void main() {
    fragColor = vec4(vDistance, 0.0, 0.0, 1.0);
}
