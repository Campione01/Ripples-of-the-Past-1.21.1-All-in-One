#version 330 core
// A write on whoever looks, on their own hand before their eyes: a pass over the finished frame, after the hand. What goes
// out multiplies the picture (a half leaves it as it is), so that skin, sleeve and whatever is held take the light by their
// own colour and as bright as the place, or a pack, has made them. A core of darkness wells up from below with a torn violet
// fringe, and the hand stands in the lavender light of the tongues in the picture's lower corners (AuraFlare).
#include "realfx_common.glsl"
#include "realfx_noise.glsl"

uniform sampler2D DepthB; // with no pack the hand alone is in it; under one the hand is what is nearer than 0.6
uniform bool Pack;
uniform float Age;        // ticks
uniform float Seed;
uniform float Strength;   // 0 to 1: what the light on the palm that wrote leaves to it

out vec4 fragColor;

void main() {
    vec2 px = gl_FragCoord.xy;
    float raw = rawDepthAt(DepthB, px);
    if (raw >= 1.0 || Pack && rayDist(rayAt(px), raw) >= 0.6) discard;
    // in heights of the picture, from its lower edge
    vec2 at = px / FullSize.y;
    float n1 = fbm2(vec3(at * 2.3 - vec2(0.0, 0.03 * Age), Seed * 7.1));
    float n2 = fbm3(vec3(at * 6.5 - vec2(0.0, 0.06 * Age), Seed * 3.7 + 4.3));
    float y = at.y + 0.16 * (n1 - 0.5);
    float life = smoothstep(0.0, 1.2, Age) * (1.0 - smoothstep(8.5, 18.5, Age));
    // ragged and torn, or it would be a stripe painted across the hand
    float ahead = y - 0.62 * smoothstep(-0.5, 8.5, Age) + 0.14 * (n2 - 0.5) + 0.10 * (n1 - 0.5);
    float torn = smoothstep(0.36, 0.66, fbm2(vec3(at * 4.1 - vec2(0.0, 0.05 * Age), Seed * 9.7 + 2.3)));
    float dark = exp(-ahead * ahead / (ahead > 0.0 ? 0.0016 : 0.030));
    float wake = smoothstep(0.0, -0.08, ahead) * exp(-max(-ahead, 0.0) / 0.25) * (0.5 + n2);
    float width = 0.022 * (0.4 + 1.5 * n2);
    float lead = (ahead - 0.040) / width;
    float trail = (ahead + 0.21) / (1.7 * width);
    float fringe = clamp((exp(-lead * lead) + 0.6 * exp(-trail * trail)) * (0.10 + 0.85 * torn), 0.0, 1.0);
    float left = pow(1.0 - clamp(0.70 * dark + 0.28 * wake, 0.0, 0.72), 1.0 / 2.2);
    // skin has twice as much red as blue: violet on it needs the red gone, or it is pink
    // (its blue is the tongues' light, below: both together would run into the most there is, a flat blue patch)
    vec3 times = left * mix(vec3(1.0), vec3(0.72, 0.66, 1.0), fringe);
    times = mix(vec3(1.0), times, life * mix(0.35, 1.0, Strength));
    // what is near the tongues is in their light, the far side dark
    // (told from the picture's middle, from which a hand is equally far in every window)
    float outwards = abs(at.x - 0.5 * FullSize.x / FullSize.y) + 0.25 * (0.25 - at.y) + 0.12 * (n1 - 0.5);
    float lit = smoothstep(0.24, 0.48, outwards);
    times *= mix(vec3(1.0), mix(vec3(0.54, 0.56, 0.78), vec3(0.78, 1.00, 2.0), lit), life);
    fragColor = vec4(0.5 * times, 1.0);
}
