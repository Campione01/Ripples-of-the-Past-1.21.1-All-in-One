#version 330 core
// The dark fog on the affected player's own screen, realistic (ADDENDUM-54 section 3; darkfog_screen.real_overlay),
// drawn in the GUI under every HUD element, over the finished frame. Mode 1: the frame in linear light at a quarter of
// its size (4 x 4 texels averaged). Mode 2: a Gaussian across one direction at that size (the blur under the fog). Mode 3: the
// fog: the frame mixed with its blur by 1 - (1 - b1)(1 - b2) (b = density x 0.9 x weight x setting of the fog and of the
// wisps), back to display values, then the fog and the wisps over it in display values (as the classic GUI layer), each
// black-violet with lighter violet filaments along a spiral turning about the centre, times the light at the eye.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform int Mode;
uniform sampler2D Src;        // Mode 1: the frame's copy; Mode 2: the quarter-size copy or its first blur
uniform vec2 SrcTexel;
uniform vec2 Direction;
uniform float Sigma;          // Mode 2, texels of the quarter-size target
uniform sampler2D Frame;      // Mode 3: the frame (display values)
uniform sampler2D Blur;       // Mode 3: its blur, linear, a quarter of its size
uniform int HasBlur;
uniform vec4 FogLayer;        // r0, r1, a, weight of the fog (breathed); weight 0: none
uniform vec4 WispLayer;       // the same for the wisps
uniform float FogTime;        // seconds since the fog showed
uniform float WispTime;
uniform float Setting;        // darknessEffectScale
uniform vec3 EyeLight;        // the light map's colour at the eye (display values)

out vec4 fragColor;

const vec3 FOG = vec3(0.030, 0.020, 0.042);
const vec3 FILAMENT = vec3(0.164706, 0.070588, 0.219608);   // #2A1238
const float FILAMENT_MIX = 0.55;
const float BLUR_MIX = 0.9;

float smoothUnit(float k) {
    float x = clamp(k, 0.0, 1.0);
    return x * x * (3.0 - 2.0 * x);
}

// density and filaments of one layer at image coordinates (y down, pixel centres)
vec2 field(vec2 img, vec4 layer, float t) {
    vec2 size = FullSize;
    vec2 uv = img / size;
    vec2 c = (uv - 0.5) * 2.0;
    float re = length(c) / sqrt(2.0);
    vec2 p = vec2(c.x * size.x / size.y, c.y);
    float rho = length(p);
    float th = atan(p.y, p.x);
    float phi = th + 0.35 * t / (0.25 + rho) + 1.6 * rho;
    vec3 q = vec3(cos(phi) * rho * 2.2, sin(phi) * rho * 2.2, t * 0.08 + 0.5 * rho);
    float n = fbm3(q);
    float n2 = fbm3(q * vec3(2.3, 2.3, 1.0) + 5.1);
    float ridge = 1.0 - abs(2.0 * n2 - 1.0);
    float fil = smoothUnit((ridge - 0.62) / 0.33);
    float edge = re + 0.17 * (n - 0.5);
    float d = smoothUnit((edge - layer.x) / (layer.y - layer.x));
    float reach = smoothUnit((edge - (layer.x - 0.10)) / 0.30);
    float dens = clamp(d * (0.97 + 0.25 * (n - 0.5)) + 0.30 * fil * reach * (1.0 - d), 0.0, 1.0);
    return vec2(dens, fil * reach);
}

void main() {
    if (Mode == 1) {
        ivec2 b = ivec2(gl_FragCoord.xy) * 4;
        ivec2 last = textureSize(Src, 0) - 1;
        vec3 s = vec3(0.0);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                s += toLin(texelFetch(Src, min(b + ivec2(x, y), last), 0).rgb);
            }
        }
        fragColor = vec4(s * 0.0625, 1.0);
        return;
    }
    if (Mode == 2) {
        vec2 uv = gl_FragCoord.xy * SrcTexel;
        int radius = int(ceil(Sigma * 3.0));
        vec3 sum = vec3(0.0);
        float wsum = 0.0;
        for (int i = -radius; i <= radius; i++) {
            float w = exp(-0.5 * float(i * i) / (Sigma * Sigma));
            sum += texture(Src, uv + Direction * float(i) * SrcTexel).rgb * w;
            wsum += w;
        }
        fragColor = vec4(sum / wsum, 1.0);
        return;
    }
    vec2 px = floor(gl_FragCoord.xy) + 0.5;
    vec2 img = vec2(px.x, FullSize.y - px.y);
    vec3 frame = texelFetch(Frame, ivec2(gl_FragCoord.xy), 0).rgb;
    vec2 fog = FogLayer.w > 0.0 ? field(img, FogLayer, FogTime) : vec2(0.0);
    vec2 wisp = WispLayer.w > 0.0 ? field(img, WispLayer, WispTime) : vec2(0.0);
    float keep = (1.0 - clamp(fog.x * BLUR_MIX * FogLayer.w * Setting, 0.0, 1.0))
            * (1.0 - clamp(wisp.x * BLUR_MIX * WispLayer.w * Setting, 0.0, 1.0));
    vec3 c = frame;
    if (HasBlur == 1 && keep < 1.0) {
        vec3 blur = texture(Blur, px / FullSize).rgb;
        c = toDisplay(toLin(frame) * keep + blur * (1.0 - keep));
    }
    float af = clamp(fog.x * FogLayer.z * FogLayer.w * Setting, 0.0, 1.0);
    c = mix(c, (FOG + FILAMENT * FILAMENT_MIX * fog.y) * EyeLight, af);
    float aw = clamp(wisp.x * WispLayer.z * WispLayer.w * Setting, 0.0, 1.0);
    c = mix(c, (FOG + FILAMENT * FILAMENT_MIX * wisp.y) * EyeLight, aw);
    fragColor = vec4(c, 1.0);
}
