#version 330 core
// One screen-covering triangle, no attributes (CANON-FX.md 12.3): every full-target pass of the realistic FX.
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
