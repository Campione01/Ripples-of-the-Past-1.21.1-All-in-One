#version 330 core
// The bloom of the black hole's own light (BLACKHOLE-FX.md 4.5): the pass is drawn after any pack's bloom, so it brings
// its own. Mode 0 averages Factor x Factor source texels (4: four bilinear taps; 2: one); Mode 1 is one direction of a
// Gaussian of Sigma source texels, tap pairs merged into bilinear taps.

uniform int Mode;
uniform float Factor;
uniform vec2 SrcTexel;      // 1 / the source's size
uniform vec2 Direction;     // mode 1: (1, 0) or (0, 1)
uniform float Sigma;        // mode 1, in source texels

uniform sampler2D Sampler0;

out vec4 fragColor;

float gauss(float x) {
    return exp(-0.5 * x * x / (Sigma * Sigma));
}

void main() {
    if (Mode == 0) {
        vec2 c = gl_FragCoord.xy * Factor * SrcTexel;
        if (Factor > 2.5) {
            vec3 s = texture(Sampler0, c + vec2(-1.0, -1.0) * SrcTexel).rgb
                    + texture(Sampler0, c + vec2(1.0, -1.0) * SrcTexel).rgb
                    + texture(Sampler0, c + vec2(-1.0, 1.0) * SrcTexel).rgb
                    + texture(Sampler0, c + vec2(1.0, 1.0) * SrcTexel).rgb;
            fragColor = vec4(s * 0.25, 1.0);
        } else {
            fragColor = vec4(texture(Sampler0, c).rgb, 1.0);
        }
        return;
    }
    vec2 uv = gl_FragCoord.xy * SrcTexel;
    int r = min(int(ceil(3.0 * Sigma)), 64);
    vec3 sum = texture(Sampler0, uv).rgb;
    float wsum = 1.0;
    for (int i = 1; i <= r; i += 2) {
        float w1 = gauss(float(i));
        float w2 = gauss(float(i + 1));
        float w = w1 + w2;
        vec2 off = Direction * SrcTexel * ((float(i) * w1 + float(i + 1) * w2) / w);
        sum += (texture(Sampler0, uv + off).rgb + texture(Sampler0, uv - off).rgb) * w;
        wsum += 2.0 * w;
    }
    fragColor = vec4(sum / wsum, 1.0);
}
