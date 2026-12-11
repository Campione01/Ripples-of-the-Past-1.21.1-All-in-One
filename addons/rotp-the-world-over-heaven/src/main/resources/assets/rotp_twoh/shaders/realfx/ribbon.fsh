#version 330 core
// Lines of light (CANON-FX.md 12.3; realfx.ribbon). Per pixel the distance d between its ray and the segment, at the
// closest point (s along it): the core I e^-(d/w)^2 (w at least 0.7 pixel, the intensity scaled down instead), or the
// glow I / (1 + (d/gw)^2) windowed off from 1.5 to 3 gw (bloom carries the wide halo) with the coloured medium around
// it. Max-blended into the line layer and the medium layer; hidden behind the opaque scene.
#include "realfx_common.glsl"

flat in vec4 vA;
flat in vec4 vB;
flat in vec4 vWidths;
flat in vec3 vColor;
flat in vec3 vTint;

layout(location = 0) out vec4 outLine;
layout(location = 1) out vec4 outTint;

void main() {
    vec2 px = gl_FragCoord.xy;
    vec3 d = rayAt(px);
    vec3 u = vB.xyz - vA.xyz;
    vec3 w0 = -vA.xyz;
    float b = dot(d, u);
    float c = dot(u, u);
    float dd = dot(d, w0);
    float e = dot(u, w0);
    float den = c - b * b;
    float s = clamp(den > 1.0e-12 ? (e - b * dd) / den : 0.0, 0.0, 1.0);
    float t = max(b * s - dd, 0.05);
    float dist = length(d * t - (vA.xyz + u * s));
    float zc = t * dot(d, Fwd);
    if (zc >= sceneViewZ(px) + 0.05) discard;
    float pix = zc * PixelAngle;
    float inten = mix(vA.w, vB.w, s);
    if (vWidths.w < 0.5) {
        float cw = vWidths.x;
        float we = max(cw, 0.7 * pix);
        float core = (cw / we) * exp(-(dist / we) * (dist / we)) * inten;
        outLine = vec4(vColor * core, 0.0);
        outTint = vec4(0.0);
    } else {
        float gw0 = vWidths.y;
        float gw = max(gw0, 1.2 * pix);
        float window = 1.0 - smoothstep(1.5 * gw, 3.0 * gw, dist);
        float glow = (gw0 / gw) / (1.0 + (dist / gw) * (dist / gw)) * window * inten;
        float q = dist / (0.7 * gw);
        float ta = clamp(vWidths.z * (gw0 / gw) / (1.0 + q * q) * window * inten, 0.0, 0.85);
        outLine = vec4(vColor * glow, 0.0);
        outTint = vec4(vTint * ta, ta);
    }
}
