#version 330 core

// The flame's window laid over the picture.

uniform vec4 Window;

out vec2 inWindow;

void main() {
    inWindow = vec2(gl_VertexID & 1, gl_VertexID >> 1);
    gl_Position = vec4((Window.xy + inWindow * Window.zw) * 2.0 - 1.0, 0.0, 1.0);
}
