#version 150
// The universe's end, S1 (DESIGN B.1): bright light engulfs everything living and its colours drain. Drain takes the
// image towards its own grey, Light towards a warm white; both 0 leave it as it is.

uniform sampler2D DiffuseSampler;
uniform float Drain;
uniform float Light;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    vec3 drained = mix(color, vec3(luma), clamp(Drain, 0.0, 1.0));
    fragColor = vec4(mix(drained, vec3(1.0, 0.96, 0.90), clamp(Light, 0.0, 1.0)), 1.0);
}
