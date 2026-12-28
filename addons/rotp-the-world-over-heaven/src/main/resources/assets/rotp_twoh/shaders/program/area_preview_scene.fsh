#version 150

// The scene's depth, taken over into the preview's own (PreviewPass).

uniform sampler2D Scene;
// the part of the texture that an upscaler has filled
uniform vec2 Filled;

void main() {
    gl_FragDepth = texelFetch(Scene, ivec2(gl_FragCoord.xy * Filled), 0).r;
}
