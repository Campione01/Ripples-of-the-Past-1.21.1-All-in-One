#version 330 core
// The Haze film, realistic (CANON-FX.md 12.4.4; realfx_items.haze_pass), drawn in the GUI under every HUD element:
// a scattering membrane over the eyes. Mode 0: its thickness at a quarter of the frame's size, a (0.65 + 0.7 cloud)
// (1 + 0.4 rim) at most 0.63, the cloud two smooth fbm layers drifting the classic film's opposite ways, warped. Mode 1:
// the frame in linear light (then its mip levels). Mode 2: a Gaussian across one direction (the diffusion, at half size;
// the glare, at a sixteenth, after Mode 3's bright pass). Mode 5: the thickness with its slope per frame pixel (image y
// down, as the prototype's gradient). Mode 4: the film: the frame bent where the thickness changes,
// diffused by it, the bright parts spread, and milky violet light scattered in, mixed in display values as the classic
// film is (0.72 x thickness, 8 % more for far things and 8 % less near, at most 0.6).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

uniform int Mode;
uniform float Alpha;          // the classic opacity: 0.45 x the setting, with its rise and fall
uniform float FilmTime;       // ticks
uniform sampler2D Src;        // Mode 1: the frame; Mode 2: the level blurred; Mode 3: the linear copy's 1/16 level
uniform vec2 SrcTexel;
uniform vec2 Direction;
uniform float Sigma;          // Mode 2, texels of this target
uniform sampler2D Lin;        // Mode 4: the linear copy (level 0)
uniform sampler2D Thick;      // Mode 4: the thickness and its slope (quarter size)
uniform sampler2D Blur;       // Mode 4: the diffused copy (half size)
uniform sampler2D Glare;      // Mode 4: the spread bright parts (1/16)
uniform int HasBlur;
uniform int HasDepth;

out vec4 fragColor;

const vec3 MILK = vec3(0.929412, 0.901961, 0.960784);   // #EDE6F5
const float CAP = 0.63;
const float REFRACT = 35.0;
const float GLARE = 0.3;
const float VEIL = 0.72;
const float DEEP = 0.08;

float thickness(vec2 px) {
    float H = FullSize.y;
    float W = FullSize.x;
    // the prototype's image coordinates: y down, pixel centres
    vec2 img = vec2(px.x, H - px.y);
    float u = img.x / H;
    float v = img.y / H;
    float g = 4.0 / 800.0;
    float t = FilmTime;
    vec3 l1 = vec3(u * 2.4 + t * 0.6 * g * 2.4, v * 2.4 - t * 0.6 * g * 2.4, 0.3);
    vec3 l2 = vec3(u * 1.7 - t * 1.0 * g * 1.7 + 3.7, v * 1.7 + t * 1.0 * g * 1.7 + 7.1, 2.1);
    float warp = fbm3(l1 * 0.7 + 11.0) - 0.5;
    float c1 = fbm3(l1 + warp * 0.8);
    float c2 = fbm3(l2 + warp * 0.6);
    float cloud = clamp((0.5 * c1 + 0.5 * c2 - 0.5) * 3.0 + 0.5, 0.0, 1.0);
    vec2 c = (img - 0.5 - vec2(W, H) * 0.5) / (vec2(W, H) * 0.5);
    float rim = clamp(dot(c, c), 0.0, 1.6) / 1.6;
    return clamp(Alpha * (0.65 + 0.7 * cloud) * (1.0 + 0.4 * rim), 0.0, CAP);
}

void main() {
    if (Mode == 0) {
        fragColor = vec4(thickness(fullPx(gl_FragCoord.xy)), 0.0, 0.0, 1.0);
        return;
    }
    if (Mode == 1) {
        fragColor = vec4(toLin(texelFetch(Src, ivec2(gl_FragCoord.xy), 0).rgb), 1.0);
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
    if (Mode == 5) {
        vec2 uv = gl_FragCoord.xy * SrcTexel;
        float t = texture(Src, uv).r;
        // one quarter texel is 4 frame pixels
        float gx = (texture(Src, uv + vec2(SrcTexel.x, 0.0)).r - texture(Src, uv - vec2(SrcTexel.x, 0.0)).r) / 8.0;
        float gy = -(texture(Src, uv + vec2(0.0, SrcTexel.y)).r - texture(Src, uv - vec2(0.0, SrcTexel.y)).r) / 8.0;
        fragColor = vec4(t, gx, gy, 1.0);
        return;
    }
    if (Mode == 3) {
        vec3 c = texture(Src, gl_FragCoord.xy * SrcTexel).rgb;
        fragColor = vec4(c * smoothstep(0.45, 1.0, dot(c, REALFX_LUMA)), 1.0);
        return;
    }
    // Mode 4: the film over the frame
    vec2 px = gl_FragCoord.xy;
    vec2 uv = px / FullSize;
    vec3 tg = texture(Thick, uv).rgb;
    float th = tg.r;
    float gx = tg.g;
    float gy = tg.b;
    float off = REFRACT * (FullSize.y / 800.0);
    vec2 bent = (px + vec2(gx, -gy) * off) / FullSize;
    vec3 lin = textureLod(Lin, bent, 0.0).rgb;
    float kb = clamp(th / CAP, 0.0, 1.0);
    vec3 blur = HasBlur != 0 ? texture(Blur, bent).rgb : lin;
    vec3 diff = mix(lin, blur, kb);
    vec3 glare = texture(Glare, uv).rgb * kb * GLARE;
    float dist = 400.0;
    if (HasDepth != 0) {
        float d = sceneDist(px);
        dist = d < 1.0e8 ? d : 400.0;
    }
    float deep = 1.0 - exp(-dist / 24.0);
    float veil = clamp(th * VEIL * (1.0 - DEEP + 2.0 * DEEP * deep), 0.0, 0.6);
    vec3 disp = toDisplay(diff + glare);
    fragColor = vec4(disp * (1.0 - veil) + MILK * veil, 1.0);
}
