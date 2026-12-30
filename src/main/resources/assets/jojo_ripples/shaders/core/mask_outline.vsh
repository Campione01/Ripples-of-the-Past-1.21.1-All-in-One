#version 150

// One triangle over the viewport, which OutlineField has laid on the part it wants: nothing to upload for a pass.
void main() {
    gl_Position = vec4(
        float((gl_VertexID << 1) & 2) * 2.0 - 1.0,
        float(gl_VertexID & 2) * 2.0 - 1.0,
        0.0,
        1.0
    );
}
