#version 150

uniform sampler2D SceneDepthSampler;

out vec4 fragColor;

// The scratch and the drain's depth copy have the same size: texel for texel, no filtering.
void main() {
    gl_FragDepth = texelFetch(SceneDepthSampler, ivec2(gl_FragCoord.xy), 0).r;
    fragColor = vec4(0.0);
}
