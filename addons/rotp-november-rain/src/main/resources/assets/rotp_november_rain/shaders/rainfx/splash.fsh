#version 330 core
// A droplet: a lit water sphere seen as a disc, taking the scene behind it, hidden by what stands in front.
#include "rain_common.glsl"

in vec2 vLocal;
in vec3 vPos;
flat in float vAlpha;
out vec4 fragColor;

void main() {
    float r2 = dot(vLocal, vLocal);
    if (r2 > 1.0) discard;
    vec2 px = gl_FragCoord.xy;
    vec3 view = normalize(vPos);
    float dist = length(vPos);
    float scene = rayDist(view, occluderRaw(px));
    if (dist > scene + 0.02) discard;
    vec3 n = normalize(CamRight * vLocal.x + CamUp * vLocal.y - view * sqrt(1.0 - r2));
    vec3 behind = toLinear(textureLod(Copy, clamp((px - vLocal * 2.0) / FullSize, 0.0, 1.0), 0.0).rgb);
    float glint = pow(max(dot(reflect(view, n), SunDir), 0.0), 40.0) * 0.6;
    vec3 lit = behind * 0.92 + SunColor * glint + Ambient * 0.15;
    fragColor = vec4(toDisplay(lit), vAlpha);
}
