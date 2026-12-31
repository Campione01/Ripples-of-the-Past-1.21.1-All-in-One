#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform sampler2D NearDepthSampler;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform mat4 ProjMat;
uniform vec2 DepthScale;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;

out vec4 fragColor;

// a nearer surface within this many blocks of the eye is the hand
const float HAND = 0.8;

// The flash lies over all of the scene (whether it is seen at all is asked before it is drawn), but not over the hand, which
// the game draws after it.
void main() {
    float front = texelFetch(NearDepthSampler, ivec2(gl_FragCoord.xy * DepthScale), 0).r;
    if (ProjMat[3][2] / (front * 2.0 - 1.0 + ProjMat[2][2]) < HAND) {
        discard;
    }
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    fragColor = color * ColorModulator * linear_fog_fade(vertexDistance, FogStart, FogEnd);
}
