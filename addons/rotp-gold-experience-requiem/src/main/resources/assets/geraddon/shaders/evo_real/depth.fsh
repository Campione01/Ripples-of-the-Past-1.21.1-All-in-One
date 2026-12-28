#version 330 core

// The world's depth as it is now, kept.

uniform sampler2D Source;

out vec4 fragColor;

void main() {
    fragColor = vec4(texelFetch(Source, ivec2(gl_FragCoord.xy), 0).r, 0.0, 0.0, 1.0);
}
