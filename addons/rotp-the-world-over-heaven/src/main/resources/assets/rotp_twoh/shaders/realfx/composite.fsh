#version 330 core
// The realistic FX into the frame (CANON-FX.md 12.3; realfx.composite), inside the effects' screen box, after the
// shader pack's final image (or on the vanilla frame): the frame's copy read through the distortion; the scorch; the
// injected light (point lights on the surfaces rebuilt from the depth: the picture is already lit, so the light
// multiplies an estimate of the albedo); the surface light; the volume layer (upsampled with the depth as a guide); the
// coloured medium of the lines; then the lines, the free light and the bloom with the soft clip. Behind water or glass
// nearer than the scene the effects show at 60 %; the hand (a pack's depth copy B nearer than 0.6) hides them. With the
// pack's depth of field on, the effects blur by the pack's formula at their own distance, the surface light at the
// surface's. A pixel nothing reaches is left as it is.
#include "realfx_common.glsl"
#include "realfx_light.glsl"

uniform sampler2D Scene;      // the frame's copy (display values)
uniform sampler2D DepthB;     // with translucent surfaces (and the hand under a pack)
uniform sampler2D Distort;    // volume size: offset (frame pixels), scorch
uniform sampler2D Surface;    // frame size: surface light
uniform sampler2D Volume;     // volume size: premultiplied colour, coverage
uniform sampler2D Emit;       // frame size: free light
uniform sampler2D Lines;      // frame size: lines of light
uniform sampler2D Tint;       // frame size: the medium round the lines, premultiplied
uniform sampler2D Bloom0;     // 1/4: sigma 0.4 % of the height
uniform sampler2D Bloom1;     // 1/8: 1.3 %
uniform sampler2D Bloom2;     // 1/16: 4 %
uniform vec3 BloomWeights;
uniform vec2 VolumeSize;
uniform int Has;              // 1 distortion, 2 surface, 4 volume, 8 lines, 16 free light, 32 bloom, 64 point lights
uniform vec4 LightPos[16];    // relative position, r0
uniform vec4 LightCol[16];    // rgb x intensity, the radius where it ends
uniform int Lights;
uniform int DofKind;          // 0 off, 1 the iterationRP formula, 2 the MakeUp formula (BlackHoleDof)
uniform vec4 DofParams;       // as the black hole's composite
uniform sampler2D Focus;      // 1 x 1: the pack's focus distance
uniform sampler2D EffectDistance; // 1/8: the nearest effect's distance (1e4 where none)

out vec4 fragColor;

const float GOLDEN = 2.39996323;

float cocPx(float d) {
    float f = texelFetch(Focus, ivec2(0), 0).r;
    float rel = abs(d - f) / max(d * f, 1.0e-6);
    if (DofKind == 1) {
        return min(DofParams.x * DofParams.z * rel, DofParams.y) * FullSize.y;
    }
    if (DofKind == 2) {
        float x = max(DofParams.y * rel - 0.000075, 0.0) * DofParams.z;
        x = x * inversesqrt(0.1 + x * x) * DofParams.x;
        return 0.75 * min(x, 0.1) * FullSize.y;
    }
    return 0.0;
}

// the volume layer upsampled with the depth as a guide; the neighbours' distances are taken along this pixel's ray
// (only their likeness matters), and nothing is fetched from the depth where the four texels are empty
vec4 volumeAt(vec2 px, vec3 ray, float z) {
    vec2 scale = FullSize / VolumeSize;
    vec2 h = px / scale - 0.5;
    vec2 f = fract(h);
    ivec2 b = ivec2(floor(h));
    ivec2 top = ivec2(VolumeSize) - 1;
    vec4 t[4];
    float any4 = 0.0;
    for (int k = 0; k < 4; k++) {
        t[k] = texelFetch(Volume, clamp(b + ivec2(k & 1, k >> 1), ivec2(0), top), 0);
        any4 += t[k].a + t[k].r + t[k].g + t[k].b;
    }
    if (any4 <= 0.0) return vec4(0.0);
    vec4 acc = vec4(0.0);
    float wsum = 0.0;
    for (int j = 0; j < 2; j++) {
        for (int i = 0; i < 2; i++) {
            ivec2 q = clamp(b + ivec2(i, j), ivec2(0), top);
            float zq = rayDist(ray, rawDepthAt(DepthA, (vec2(q) + 0.5) * scale));
            float w = (i == 0 ? 1.0 - f.x : f.x) * (j == 0 ? 1.0 - f.y : f.y)
                    / (1.0e-3 + abs(min(zq, 1.0e4) - min(z, 1.0e4)) / max(min(z, 1.0e4), 1.0));
            acc += t[j * 2 + i] * w;
            wsum += w;
        }
    }
    return acc / max(wsum, 1.0e-9);
}

vec3 normalAt(vec2 px, vec3 p) {
    vec4 xf = surfaceAt(DepthA, px + vec2(1.0, 0.0));
    vec4 xb = surfaceAt(DepthA, px - vec2(1.0, 0.0));
    vec4 yf = surfaceAt(DepthA, px + vec2(0.0, 1.0));
    vec4 yb = surfaceAt(DepthA, px - vec2(0.0, 1.0));
    float z = dot(p, Fwd);
    vec3 dx = abs(dot(xf.xyz, Fwd) - z) < abs(z - dot(xb.xyz, Fwd)) ? xf.xyz - p : p - xb.xyz;
    vec3 dy = abs(dot(yf.xyz, Fwd) - z) < abs(z - dot(yb.xyz, Fwd)) ? yf.xyz - p : p - yb.xyz;
    vec3 n = cross(dy, dx);
    float l = length(n);
    if (l < 1.0e-9) return -normalize(p);
    n /= l;
    return dot(n, -p) < 0.0 ? -n : n;
}

void main() {
    vec2 px = gl_FragCoord.xy;
    vec2 uv = px / FullSize;
    vec3 ray = rayAt(px);
    float dB = rayDist(ray, rawDepthAt(DepthB, px));
    if (dB < 0.6) discard;
    float dA = rayDist(ray, rawDepthAt(DepthA, px));

    vec4 dist = (Has & 1) != 0 ? texture(Distort, uv) : vec4(0.0);
    vec3 S = (Has & 2) != 0 ? texelFetch(Surface, ivec2(px), 0).rgb : vec3(0.0);
    vec4 V = (Has & 4) != 0 ? volumeAt(px, ray, dA) : vec4(0.0);
    vec3 L = (Has & 8) != 0 ? texelFetch(Lines, ivec2(px), 0).rgb : vec3(0.0);
    vec4 T = (Has & 8) != 0 ? texelFetch(Tint, ivec2(px), 0) : vec4(0.0);
    vec3 E = (Has & 16) != 0 ? texelFetch(Emit, ivec2(px), 0).rgb : vec3(0.0);

    if (DofKind != 0) {
        // where no effect's rectangle is (1e4) there is nothing of the effects to blur
        float ed = texelFetch(EffectDistance, ivec2(px / 8.0), 0).r;
        float r = ed < 5.0e3 ? cocPx(ed) : 0.0;
        if (r >= 0.75) {
            vec3 se = vec3(0.0);
            vec3 sl = vec3(0.0);
            vec4 st = vec4(0.0);
            vec4 sv = vec4(0.0);
            for (int i = 0; i < 16; i++) {
                float a = float(i) * GOLDEN;
                vec2 o = vec2(cos(a), sin(a)) * sqrt((float(i) + 0.5) / 16.0) * r;
                vec2 q = clamp(px + o, vec2(0.5), FullSize - 0.5);
                if ((Has & 16) != 0) se += texture(Emit, q / FullSize).rgb;
                if ((Has & 8) != 0) {
                    sl += texture(Lines, q / FullSize).rgb;
                    st += texture(Tint, q / FullSize);
                }
                if ((Has & 4) != 0) sv += texture(Volume, q / FullSize);
            }
            E = se / 16.0;
            L = sl / 16.0;
            T = st / 16.0;
            if ((Has & 4) != 0) V = sv / 16.0;
        }
        if ((Has & 2) != 0) {
            float rs = cocPx(min(dA, 1.0e4));
            if (rs >= 0.75) {
                vec3 ss = vec3(0.0);
                for (int i = 0; i < 16; i++) {
                    float a = float(i) * GOLDEN;
                    vec2 o = vec2(cos(a), sin(a)) * sqrt((float(i) + 0.5) / 16.0) * rs;
                    ss += texture(Surface, clamp(px + o, vec2(0.5), FullSize - 0.5) / FullSize).rgb;
                }
                S = ss / 16.0;
            }
        }
    }

    vec3 J = vec3(0.0);
    vec3 p = ray * dA;
    bool lit = false;
    if ((Has & 64) != 0 && dA < 1.0e8) {
        for (int i = 0; i < 16; i++) {
            if (i >= Lights) break;
            lit = lit || length(LightPos[i].xyz - p) < LightCol[i].w;
        }
    }
    if (lit) {
        // the normal only where some light reaches
        vec3 n = normalAt(px, p);
        for (int i = 0; i < 16; i++) {
            if (i >= Lights) break;
            vec3 lv = LightPos[i].xyz - p;
            float dl = length(lv);
            float rmax = LightCol[i].w;
            if (dl >= rmax) continue;
            float ndl = clamp((dot(n, lv / max(dl, 1.0e-6)) + 0.25) / 1.25, 0.0, 1.0);
            float q = dl / LightPos[i].w;
            J += LightCol[i].rgb * (1.0 / (1.0 + q * q)) * (1.0 - smoothstep(rmax * 0.6, rmax, dl)) * ndl;
        }
    }

    vec3 eAll = saturateEmission(E + L);
    vec3 sAll = saturateEmission(S);
    vec3 bloom = vec3(0.0);
    if ((Has & 32) != 0) {
        bloom = BloomWeights.x * texture(Bloom0, uv).rgb + BloomWeights.y * texture(Bloom1, uv).rgb
                + BloomWeights.z * texture(Bloom2, uv).rgb;
    }
    float reach = abs(dist.x) + abs(dist.y) + dist.z + max(J.r, max(J.g, J.b)) + max(sAll.r, max(sAll.g, sAll.b))
            + V.a + T.a + max(eAll.r, max(eAll.g, eAll.b)) + max(bloom.r, max(bloom.g, bloom.b));
    if (reach < 1.0e-4) discard;

    vec3 original = toLin(texelFetch(Scene, ivec2(px), 0).rgb);
    vec3 lin = toLin(texture(Scene, (px + dist.xy) / FullSize).rgb);
    lin *= 1.0 - clamp(dist.z, 0.0, 0.85);
    if (max(J.r, max(J.g, J.b)) > 0.0) {
        float lum = dot(lin, REALFX_LUMA);
        lin += clamp(lin / (lum + 0.08) * 0.42, 0.0, 1.0) * J;
    }
    lin = softAdd(lin, sAll);
    vec3 c = lin * (1.0 - V.a) + V.rgb;
    c = c * (1.0 - T.a) + T.rgb;
    c = softAdd(c, eAll + bloom);
    if (dB < dA - 0.05) {
        c = mix(original, c, 0.6);
    }
    fragColor = vec4(toDisplay(c), 1.0);
}
