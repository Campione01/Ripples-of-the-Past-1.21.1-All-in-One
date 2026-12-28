#version 150

// One triangle over the whole screen, no attributes: the time fields over a shader pack's picture (TimeFieldPackPass).

out vec2 texCoord;

void main() {
    texCoord = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    gl_Position = vec4(texCoord * 2.0 - 1.0, 0.0, 1.0);
}
