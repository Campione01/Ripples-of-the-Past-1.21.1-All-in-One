#version 150

// The part of an ability icon that still cools: its colours most of the way to their grey. CoolingIcon darkens it through
// ColorModulator, as it does what is drawn by the game's own shaders.

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

const vec3 LIGHT = vec3(0.3, 0.59, 0.11);
const float GREY = 0.65;

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a == 0.0) {
        discard;
    }
    color.rgb = mix(color.rgb, vec3(dot(color.rgb, LIGHT)), GREY);
    fragColor = color * vertexColor * ColorModulator;
}
