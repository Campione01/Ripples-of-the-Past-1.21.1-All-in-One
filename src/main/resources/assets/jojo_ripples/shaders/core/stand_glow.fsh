#version 150

#moj_import <fog.glsl>

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;

in float vertexDistance;
in vec4 vertexColor;

out vec4 fragColor;

// Vanilla's rendertype_lightning with its blend (source alpha, one) worked out here: the Stand queue composites by
// coverage and drops what has none, so the light goes in the colour over the least coverage its 8-bit targets hold.
void main() {
    vec4 color = vertexColor * ColorModulator * linear_fog_fade(vertexDistance, FogStart, FogEnd);
    fragColor = vec4(color.rgb * color.a, 1.0 / 255.0);
}
