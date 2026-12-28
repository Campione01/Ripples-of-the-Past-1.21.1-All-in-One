#version 330 core

// The user's body in the flame's window, as it was drawn in this frame.

// from the eye
in vec3 Position;

uniform mat4 ViewProj;
uniform vec4 Window;

out vec3 at;

void main() {
    at = Position;
    vec4 clip = ViewProj * vec4(Position, 1.0);
    // from the picture's -1 to 1 to the window's
    vec2 middle = (Window.xy + 0.5 * Window.zw) * 2.0 - 1.0;
    clip.xy = (clip.xy - middle * clip.w) / Window.zw;
    gl_Position = clip;
}
