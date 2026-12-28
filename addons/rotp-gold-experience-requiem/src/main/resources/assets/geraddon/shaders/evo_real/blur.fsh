#version 330 core

// One direction of a wide soft blur.

uniform sampler2D Source;
uniform vec2 Along;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec3 c = texture(Source, uv).rgb * 0.1964826;
    c += (texture(Source, uv + Along * 1.4117647).rgb + texture(Source, uv - Along * 1.4117647).rgb) * 0.2969069;
    c += (texture(Source, uv + Along * 3.2941176).rgb + texture(Source, uv - Along * 3.2941176).rgb) * 0.0944704;
    c += (texture(Source, uv + Along * 5.1764706).rgb + texture(Source, uv - Along * 5.1764706).rgb) * 0.0103814;
    fragColor = vec4(c, 1.0);
}
