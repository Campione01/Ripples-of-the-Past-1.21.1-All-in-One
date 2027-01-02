#version 330 core
// The bloom of every emission (CANON-FX.md 12.3; the black hole's): mode 0 takes the saturated surface light and the
// saturated free and line light (realfx.composite saturates E + L together) down to a quarter, two by two; mode 1 a
// Gaussian across one direction at a level.
#include "realfx_light.glsl"

uniform int Mode;
uniform sampler2D Src;       // mode 1: the level being blurred
uniform sampler2D Emit;      // mode 0: free emission (frame size)
uniform sampler2D Lines;     // mode 0: lines of light (frame size)
uniform sampler2D Surface;   // mode 0: surface light (frame size)
uniform vec2 SrcTexel;
uniform vec2 Direction;
uniform float Sigma;
uniform int Radius;          // mode 1: texels each way (RealFxBloom, which reckons by it what part of each level is needed)
uniform float Factor;        // mode 0: frame pixels per texel of this level

out vec4 fragColor;

void main() {
    if (Mode == 0) {
        vec2 base = floor(gl_FragCoord.xy) * Factor;
        vec3 sum = vec3(0.0);
        for (int j = 0; j < 2; j++) {
            for (int i = 0; i < 2; i++) {
                vec2 uv = (base + vec2(float(i), float(j)) * (Factor * 0.5) + Factor * 0.25) * SrcTexel;
                sum += saturateEmission(texture(Emit, uv).rgb + texture(Lines, uv).rgb)
                        + saturateEmission(texture(Surface, uv).rgb);
            }
        }
        fragColor = vec4(sum * 0.25, 1.0);
        return;
    }
    vec2 uv = gl_FragCoord.xy * SrcTexel;
    vec3 sum = vec3(0.0);
    float wsum = 0.0;
    for (int i = -Radius; i <= Radius; i++) {
        float w = exp(-0.5 * float(i * i) / (Sigma * Sigma));
        sum += texture(Src, uv + Direction * float(i) * SrcTexel).rgb * w;
        wsum += w;
    }
    fragColor = vec4(sum / wsum, 1.0);
}
