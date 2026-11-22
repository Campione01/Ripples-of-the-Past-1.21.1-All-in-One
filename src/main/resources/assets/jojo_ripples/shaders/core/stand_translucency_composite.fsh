#version 150

uniform sampler2D StandColorSampler;
uniform sampler2D StandDepthSampler;
uniform sampler2D SceneDepthSampler;
uniform sampler2D TranslucentDepthSampler;
uniform float TranslucentCover;
uniform float DepthWriteAlpha;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 standColor = texture(StandColorSampler, texCoord);
    float standDepth = texture(StandDepthSampler, texCoord).r;
    float sceneDepth = texture(SceneDepthSampler, texCoord).r;
    if (standColor.a <= 0.0 || standDepth > sceneDepth + 0.000001) {
        discard;
    }
    // Late composite under a shader pack: translucent terrain lies between the camera and the Stand.
    if (standDepth > texture(TranslucentDepthSampler, texCoord).r + 0.000001) {
        standColor *= TranslucentCover;
    }
    fragColor = standColor;
    // Written only by the early composite; a faint texel leaves the world's depth as it was.
    gl_FragDepth = standColor.a >= DepthWriteAlpha ? standDepth : sceneDepth;
}
