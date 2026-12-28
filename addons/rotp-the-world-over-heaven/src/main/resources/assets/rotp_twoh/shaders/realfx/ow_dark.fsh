#version 330 core
// What is written, on the surfaces. On a body it is the black foot of the tongues in which the Stand's aura flares up
// (ow_flame.fsh): it passes outwards from the breast with them, frayed upwards like a flame, and on the ground lies a soft
// dark by the feet with the light of the tongues in its middle. Over a block goes a front of the same darkness with a torn
// violet fringe, in which the old block gives way to the new one (BlockFront). Two passes: Shade into the frame before its
// copy is taken, which multiplies it by twice this colour (a half leaves it); then the light, for the SURFACE layer.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"
#include "overwrite_body.glsl"

uniform bool Shade;
uniform vec3 MidGlow;     // the aura's
uniform vec3 LiteGlow;
uniform vec3 Touch;       // a block: where the front comes on, from Base
uniform vec3 Way;         // a block: the unit direction it goes
uniform vec4 FrontShape;  // a block: what the way, the distance from the touch, slow and fine noise count
uniform float FrontAt;    // a block: how far the front has come

out vec4 fragColor;

// how much of the light a surface takes: what is dark takes little, and the more light there is the less of it is seen
float takesOf(vec2 px, out float lum) {
    lum = dot(toLin(texelFetch(FrameCopy, ivec2(px), 0).rgb), REALFX_LUMA);
    return clamp(lum / (lum + mix(0.020, 0.09, smoothstep(0.0, 0.6, day))), 0.0, 1.0);
}

void onBlock(vec2 px, vec3 p, float n1, float n2) {
    float size = max(Extent.x, max(Extent.y, Extent.z));
    float gap = length(max(max(-p, p - Extent), vec3(0.0)));
    float on = 1.0 - smoothstep(0.015, 0.05, gap);
    vec3 from = (p - Touch) / size;
    // (the old block is drawn before it: BlockFront.lies is this same sum)
    float ahead = FrontShape.x * dot(from, Way) + FrontShape.y * length(from) + FrontShape.z * (n1 - 0.5)
            + FrontShape.w * (n2 - 0.5) - FrontAt;
    float life = smoothstep(0.0, 0.7, Age) * (1.0 - smoothstep(7.5, 10.0, Age));
    // here broad and there thin, or it would be a line drawn on the block
    float some = smoothstep(0.30, 0.70, fbm2(p * 1.6 + vec3(Seed * 8.5 + 4.1, 4.1, Seed * 16.3 + 4.1)));
    float dark = front(ahead, 0.075, 0.14 + 0.16 * some);
    float wake = smoothstep(0.0, -0.12, ahead) * exp(-max(-ahead, 0.0) / 0.35);
    float width = 0.045 * (0.3 + 1.7 * n2);
    float lead = (ahead - 0.055) / width;
    float trail = (ahead + 0.19 + 0.10 * some) / (1.7 * width);
    float torn = smoothstep(0.38, 0.66, fbm2(p * 3.4 + vec3(Seed * 6.1, Seed * 4.3, Seed * 2.3)));
    float glow = 0.75 * life * on * (exp(-lead * lead) + 0.5 * exp(-trail * trail)) * (0.08 + 0.92 * torn);
    if (Shade) {
        float around = (1.0 - on) * exp(-gap / 0.17) * (1.0 - smoothstep(0.26, 0.42, gap + 0.2 * (n1 - 0.5)));
        float left = 1.0 - life * (on * clamp(0.78 * dark + 0.24 * wake * (0.5 + n2), 0.0, 0.80) + 0.35 * around * (dark + 0.5 * wake));
        vec3 tint = mix(vec3(1.0), vec3(0.60, 0.60, 0.96), clamp(0.9 * glow, 0.0, 1.0));
        fragColor = vec4(0.5 * pow(clamp(left, 0.05, 1.0), 1.0 / 2.2) * tint, 1.0);
        return;
    }
    if (glow <= 1.0e-3) discard;
    float lum;
    float takes = takesOf(px, lum);
    fragColor = toSurface(mix(MidGlow, LiteGlow, 0.6) * glow * (0.09 + 0.26 * takes) * mix(0.70, 1.35, day), px);
}

void main() {
    vec2 px = gl_FragCoord.xy;
    vec3 p;
    if (!surfaceOf(px, p)) discard;
    day = dayNow();
    vec2 noise = noiseAt(p);
    float n1 = noise.x;
    float n2 = noise.y;
    if (OnBlock) {
        onBlock(px, p, n1, n2);
        return;
    }
    float h = Extent.y;
    float r = length(p.xz);
    float body = onTheBody(p);
    vec3 chest = chestOf();
    // long and narrow, as flames are; it runs the way they do
    float lick = fbm2(vec3(p.x * 6.5 + Seed * 7.3, p.y * 1.3 - 0.11 * Age, p.z * 6.5 + Seed * 3.1));
    float life = 0.75 * Strength * smoothstep(0.0, 0.9, Age) * (1.0 - smoothstep(6.0, 14.0, Age));
    float ahead = length((p - chest) / vec3(Reach, 0.64 * h, Reach)) - 1.55 * smoothstep(-0.5, 8.5, Age)
            + 1.42 * (n1 - 0.5) + 1.2 * (lick - 0.5) - 0.22 * (p.y - chest.y) / h;
    float dark = front(ahead, 0.16, 0.26);
    float where = 0.6 * smoothstep(1.0, 5.0, Age);  // how much of it is at the ground
    float ground = (1.0 - body) * (1.0 - smoothstep(0.35 * h, 0.7 * h, p.y));
    vec2 dir = p.xz / max(r, 1.0e-3);
    float streak = fbm2(vec3(dir * 3.4 + Seed * 5.0, r * 1.1 - 0.13 * Age));
    float out1 = max(r / (0.75 * Reach) * (1.0 + 1.1 * (streak - 0.5)) + 0.35 * (n1 - 0.5), 0.0);
    float pool = exp(-2.6 * out1 * out1) * (1.0 - smoothstep(0.85, 1.15, r / Reach));
    // one's own view: the ground in front, from under one's feet outwards
    float d = length(p - chest) / Reach;
    float near = (1.0 - smoothstep(1.4, 4.0, d + 2.2 * (n1 - 0.5))) * (0.55 + 0.9 * n2);
    float middle = OwnEyes ? 0.22 * life * near * n2 * (1.0 - smoothstep(0.2, 4.2, d + 2.0 * (n1 - 0.5)))
            : 0.45 * life * where * ground * exp(-5.0 * out1 * out1) * (0.4 + 1.2 * streak);

    if (Shade) {
        float left;
        if (OwnEyes) {
            left = 1.0 - life * 0.50 * near;
        } else {
            left = 1.0 - life * body * 0.80 * dark;
            left *= 1.0 - life * where * ground * pool * 0.45 * (0.6 + 0.8 * streak);
        }
        // the frame holds display values; the round shadow under the pool goes into it, or its rim would be a ring there
        float times = pow(left, 1.0 / 2.2);
        float under = OwnEyes ? 0.0 : min(shadowAt(p), 0.9) * clamp(1.2 * life * where * pool * ground, 0.0, 1.0);
        times = min(times / (1.0 - under), 2.0);
        // where violet light falls, the red and green of the place go: added alone it would be grey on grass
        vec3 tint = mix(vec3(1.0), vec3(0.66, 0.60, 0.96), clamp(0.8 * middle, 0.0, 1.0));
        if (abs(times - 1.0) < 0.002 && tint.r > 0.998) discard;
        fragColor = vec4(0.5 * times * tint, 1.0);
        return;
    }

    if (middle <= 1.0e-3) discard;
    float lum;
    float takes = takesOf(px, lum);
    vec3 give = mix(MidGlow, LiteGlow, 0.8) * middle * (0.10 + 0.32 * takes) * mix(0.70, 1.35, day);
    if (Pack) give *= clamp(lum / 0.13, 1.0, 1.7);
    fragColor = toSurface(give, px);
}
