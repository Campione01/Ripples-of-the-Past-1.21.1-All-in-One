#version 330 core
// Distortion into the volume-size distortion layer (offsets in frame pixels, x right, y up; added), with the ring's
// faint vapour into the volume layer (premultiplied, over) (CANON-FX.md 12.3). Kind 0 is the smoke lane's realfx_ring
// (proposal-shared/realfx_ring.fsh, checked against realfx_items.draw_wind): the lens at the end of the segment, its
// vapour, and the cone of turbulent air along the segment behind it, each part off at strength 0. Kind 1 is the heat
// over a box's screen rectangle (realfx_items._shimmer_box). Hidden behind the opaque scene, except the heat.
#include "realfx_common.glsl"
#include "realfx_noise.glsl"
#include "realfx_light.glsl"

flat in vec4 vCentre;
flat in vec4 vAxis;
flat in vec4 vShape;
flat in vec4 vWindow;
flat in vec4 vDrift;
flat in vec4 vExtra;
flat in vec4 vRect;

layout(location = 0) out vec4 outDistort;
layout(location = 1) out vec4 outVolume;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    vec3 d = rayAt(px);
    float sceneZ = sceneViewZ(px);
    float fz = dot(d, Fwd);
    int kind = int(vCentre.w + 0.5);
    vec2 off = vec2(0.0);
    vec4 vol = vec4(0.0);
    if (kind == 0) {
        vec3 o = vCentre.xyz;
        vec3 a = vAxis.xyz;
        float len = vAxis.w;
        if (vShape.z > 0.0 || vShape.w > 0.0) {
            // the lens: offset along the ring's radial direction by the slope of its Gaussian profile
            vec3 p0 = o + a * len;
            float dn = dot(d, a);
            float tpl = dot(p0, a) / (abs(dn) > 1.0e-6 ? dn : 1.0e-6);
            float zc = tpl * fz;
            if (abs(dn) > 1.0e-6 && tpl > 0.0 && zc < sceneZ) {
                vec3 q = d * tpl - p0;
                float rq = length(q);
                float w = vShape.y;
                float x = (rq - vShape.x) / w;
                float T = exp(-x * x);
                float dT = -2.0 * x / w * T;
                vec3 ur = q / max(rq, 1.0e-6);
                float amp = 0.024 * vShape.z / (max(zc, 0.1) * PixelAngle);
                off += vec2(dot(ur, CamRight), dot(ur, CamUp)) * dT * amp;
                float mist = vShape.w * vShape.z * T * (0.35 + 0.9 * fbm3((CamPos + d * tpl) * 3.0 + vExtra.w));
                if (mist > 1.0e-3) {
                    vec3 col = toLin(vec3(0.93, 0.95, 0.97)) * (Ambient + SunColor * 0.55);
                    vol = vec4(col * mist, mist);
                }
            }
        }
        if (vExtra.z > 0.0) {
            // the cone behind the front: the ray's closest approach to the segment, a radius growing along it, a window
            float b = dot(d, a);
            float dd = dot(d, -o);
            float e = dot(a, -o);
            float sax = clamp((e - b * dd) / max(1.0 - b * b, 1.0e-9), 0.0, len);
            float tr = b * sax - dd;
            vec3 pa = o + a * sax;
            float delta = length(d * tr - pa);
            float spread = vExtra.x + vExtra.y * sax;
            float window = smoothstep(vWindow.x, vWindow.y, sax) * (1.0 - vWindow.w * smoothstep(vWindow.z, len, sax));
            float cone = exp(-(delta / spread) * (delta / spread)) * window * (tr * fz < sceneZ ? 1.0 : 0.0);
            if (cone > 1.0e-3) {
                vec3 q2 = (CamPos + pa) * vDrift.w + vDrift.xyz;
                float amp = vExtra.z * (FullSize.y / 800.0);
                off += vec2(fbm3(q2) - 0.5, -(fbm3(q2 + 19.7) - 0.5)) * 2.0 * amp * cone;
            }
        }
    } else {
        // heat over a box's rectangle: screen-space noise (image pixels, y down) under a sine envelope
        vec2 lo = vRect.xy;
        vec2 hi = vRect.zw;
        vec2 img = vec2(px.x, FullSize.y - px.y);
        vec2 imgLo = vec2(lo.x, FullSize.y - hi.y);
        vec2 size = max(hi - lo, vec2(1.0));
        vec2 uv = (img - imgLo) / size;
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) discard;
        float env = sin(REALFX_PI * uv.x) * sqrt(max(sin(REALFX_PI * uv.y), 0.0));
        vec3 q = vec3(img.x / FullSize.y * 9.0, img.y / FullSize.y * 9.0, 0.0) + vDrift.xyz;
        float amp = vShape.x * (FullSize.y / 800.0) * env;
        off = vec2(fbm3(q) - 0.5, -(fbm3(q + 9.1) - 0.5)) * 2.0 * amp;
    }
    if (abs(off.x) + abs(off.y) < 1.0e-5 && vol.a < 1.0e-4) discard;
    outDistort = vec4(off, 0.0, 0.0);
    outVolume = vol;
}
