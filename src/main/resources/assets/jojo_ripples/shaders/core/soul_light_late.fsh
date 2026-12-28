#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform sampler2D SceneDepthSampler;
uniform sampler2D NearDepthSampler;
uniform sampler2D FormDepthSampler;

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

// How much of the light this pixel shows, by the scene's depth copies (SceneDepth) and the depth of the souls' own forms:
// none behind the opaque scene, a form or the hand, half behind water or glass, all in front of everything.
float lateCover() {
    ivec2 at = ivec2(gl_FragCoord.xy * DepthScale);
    if (gl_FragCoord.z > texelFetch(SceneDepthSampler, at, 0).r) {
        return 0.0;
    }
    if (gl_FragCoord.z > texelFetch(FormDepthSampler, at, 0).r) {
        return 0.0;
    }
    float front = texelFetch(NearDepthSampler, at, 0).r;
    if (gl_FragCoord.z <= front) {
        return 1.0;
    }
    return ProjMat[3][2] / (front * 2.0 - 1.0 + ProjMat[2][2]) < HAND ? 0.0 : 0.5;
}

void main() {
    float cover = lateCover();
    if (cover <= 0.0) {
        discard;
    }
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    fragColor = color * ColorModulator * linear_fog_fade(vertexDistance, FogStart, FogEnd) * cover;
}
