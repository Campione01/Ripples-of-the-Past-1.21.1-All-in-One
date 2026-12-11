#version 330 core
// The black hole's layer into the frame (BLACKHOLE-FX.md 4.5, 6.4): the depth of field, only when the shader pack's own
// is on and sized by the pack's formula; the bloom; then the soft clip of the emission into the room the image leaves.
// Pixels the hole does not reach are left as they are; the layer is empty there and the frame's copy stands in for it.

uniform vec2 OutSize;
uniform vec4 Bloom;          // the weights of the three blurs (0.4, 1.3, 4 % of the height), 0
uniform int Dof;             // 0 off, 1 the iterationRP formula, 2 the MakeUp formula
uniform vec4 DofParams;      // 1: DOF_BLUR, DOF_MAX_COC, P11 (twice under DOF_BLUR_REFERENCE), 0
                             // 2: DOF_STRENGTH, the near plane, 1 / the vertical field of view, 0
uniform float HoleDistance;  // the nearest hole's distance

uniform sampler2D Sampler0; // the layer: background term, region
uniform sampler2D Sampler1; // the emission, and 1 where the scene is in front
uniform sampler2D Sampler2; // bloom at 1/4
uniform sampler2D Sampler3; // bloom at 1/8
uniform sampler2D Sampler4; // bloom at 1/16
uniform sampler2D Sampler5; // the focus distance, 1 x 1
uniform sampler2D Sampler6; // the frame, linear (where the hole did not draw: the layer is empty there)

out vec4 fragColor;

const float GOLDEN = 2.39996323;

float cocPx() {
    float f = texelFetch(Sampler5, ivec2(0), 0).r;
    float d = HoleDistance;
    float rel = abs(d - f) / max(d * f, 1.0e-6);
    if (Dof == 1) {
        return min(DofParams.x * DofParams.z * rel, DofParams.y) * OutSize.y;
    }
    if (Dof == 2) {
        float x = max(DofParams.y * rel - 0.000075, 0.0) * DofParams.z;
        x = x * inversesqrt(0.1 + x * x) * DofParams.x;
        return 0.75 * min(x, 0.1) * OutSize.y;
    }
    return 0.0;
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec2 uv = gl_FragCoord.xy / OutSize;
    vec4 layer = texelFetch(Sampler0, p, 0);
    vec4 emit = texelFetch(Sampler1, p, 0);
    vec3 bloom = Bloom.x * texture(Sampler2, uv).rgb + Bloom.y * texture(Sampler3, uv).rgb
            + Bloom.z * texture(Sampler4, uv).rgb;
    vec3 E = emit.rgb;
    vec3 lit = E + bloom;
    if (layer.a <= 0.0 && max(lit.r, max(lit.g, lit.b)) < 1.0e-4) discard;
    vec3 bg = layer.a > 0.0 ? layer.rgb : texelFetch(Sampler6, p, 0).rgb;
    if (Dof != 0 && layer.a > 0.0) {
        float r = cocPx();
        if (r >= 0.75) {
            bool keep = emit.a > 0.5;
            vec3 sb = vec3(0.0);
            vec3 se = vec3(0.0);
            for (int i = 0; i < 16; i++) {
                float a = float(i) * GOLDEN;
                vec2 off = vec2(cos(a), sin(a)) * sqrt((float(i) + 0.5) / 16.0) * r / OutSize;
                vec4 l = textureLod(Sampler0, uv + off, 0.0);
                sb += l.a > 0.0 ? l.rgb : textureLod(Sampler6, uv + off, 0.0).rgb;
                se += textureLod(Sampler1, uv + off, 0.0).rgb;
            }
            if (!keep) {
                bg = mix(bg, sb / 16.0, layer.a);
                E = se / 16.0;
            }
        }
    }
    E += bloom;
    vec3 a = clamp(bg, 0.0, 1.0);
    vec3 o = a + (1.0 - a) * (1.0 - exp(-E / max(1.0 - a, vec3(1.0e-4))));
    fragColor = vec4(pow(o, vec3(1.0 / 2.2)), 1.0);
}
