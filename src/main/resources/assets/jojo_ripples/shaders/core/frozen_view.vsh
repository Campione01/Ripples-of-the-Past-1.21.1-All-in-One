#version 150

// Its own vertex stage: a resource pack that replaces vanilla's blit shaders (iterationRP) does not reach this pass.

in vec3 Position;
in vec2 UV0;

out vec2 texCoord;

void main() {
    gl_Position = vec4(Position, 1.0);
    texCoord = UV0;
}
