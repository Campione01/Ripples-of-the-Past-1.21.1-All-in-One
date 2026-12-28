#version 330 core
// A streak takes the scene behind it through a water cylinder, lightened toward the sky's light the water scatters, adds
// the sun's glint and a sky rim, fades at its ends (the exposure of a moving drop) and meets the ground softly; what
// stands in front hides it.
#include "rain_common.glsl"

const float REFRACT_PX = 2.5;
const float TRANSMISSION = 0.92;
const float SCATTER = 0.4;

in vec2 vLocal;
in vec3 vPos;
in vec3 vSide;
flat in vec2 vSideScreen;
flat in float vAlpha;
out vec4 fragColor;

void main() {
    vec2 px = gl_FragCoord.xy;
    vec3 view = normalize(vPos);
    float dist = length(vPos);
    float scene = rayDist(view, occluderRaw(px));
    if (dist > scene) discard;
    float soft = clamp((scene - dist) / 0.15, 0.0, 1.0);
    float s = clamp(vLocal.x, -1.0, 1.0);
    float t = vLocal.y;
    float profile = smoothstep(0.0, 0.15, t) * (1.0 - smoothstep(0.85, 1.0, t));
    vec2 offset = vSideScreen * (-s) * REFRACT_PX;
    vec3 behind = toLinear(textureLod(Copy, clamp((px + offset) / FullSize, 0.0, 1.0), 0.0).rgb);
    vec3 back = normalize(vec3(-view.x, 0.0, -view.z) + vec3(1.0e-5, 0.0, 0.0));
    vec3 n = normalize(vSide * s + back * sqrt(max(1.0 - s * s, 0.0)));
    float glint = pow(max(dot(reflect(view, n), SunDir), 0.0), 40.0) * 0.6;
    float rim = pow(1.0 - abs(dot(n, -view)), 5.0);
    vec3 sky = Ambient * 0.7 + SunColor * 0.2;
    vec3 lit = mix(behind * TRANSMISSION, sky, SCATTER) + SunColor * glint + Ambient * 0.35 * rim;
    float alpha = vAlpha * profile * soft;
    if (alpha <= 0.002) discard;
    fragColor = vec4(toDisplay(lit), alpha);
}
