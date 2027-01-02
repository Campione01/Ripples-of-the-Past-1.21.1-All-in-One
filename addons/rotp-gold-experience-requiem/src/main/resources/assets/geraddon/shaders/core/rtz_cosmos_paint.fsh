#version 330 core
// Return to Zero's cosmos over the final image of a shader pack that does not declare its marker (GerRtzVoidShell).
#moj_import <geraddon:rtz_cosmos.glsl>

uniform mat4 InvViewProj;
uniform float Time;
uniform float Alpha;
uniform float MaskDepth;
in vec2 texCoord;
out vec4 fragColor;

bool isMarked(float depth) {
    return abs(depth - MaskDepth) < 2.0e-7;
}

uniform sampler2D Sampler0;
uniform vec2 MaskSize;
uniform int UseMask;

#moj_import <jojo_ripples:cosmos_edge.glsl>

void main() {
    float coverage = voidCoverage(texCoord);
    vec4 beside = withoutTheWall(texCoord, coverage);
    if (coverage <= 0.0) {
        if (beside.a <= 0.0) discard;
        fragColor = beside;
        return;
    }
    vec4 far = InvViewProj * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0);
    vec3 cosmos = GerRtzCosmosFading(GerRtzCosmosDisplay(normalize(far.xyz / far.w), Time), clamp(Alpha, 0.0, 1.0));
    fragColor = beside.a > 0.0 ? vec4(mix(beside.rgb, cosmos, coverage), 1.0) : vec4(cosmos, coverage);
}
