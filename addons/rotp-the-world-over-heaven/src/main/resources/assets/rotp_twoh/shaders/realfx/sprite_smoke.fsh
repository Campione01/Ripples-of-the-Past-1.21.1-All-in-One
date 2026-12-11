#version 330 core
// Smoke puffs and flakes into the volume layer (CANON-FX.md 12.3; realfx.sprite), premultiplied, drawn far to near.
// A puff's shape is one of the 16 baked puffs (the same fbm as the prototype), turned by the rotation; a flake is a
// square turned by it (ash). Both fade where they meet the scene over the softness; lit by the sky when asked.
#include "realfx_common.glsl"
#include "realfx_light.glsl"

uniform sampler2DArray PuffAtlas;   // 16 puffs of 64 x 64 over the sprite's disc ([-1, 1] each way)

flat in vec4 vColor;
flat in vec4 vParams;
flat in vec2 vCentre;
flat in vec2 vTrail;
flat in float vRadius;
flat in float vZ;
flat in float vLit;

out vec4 fragColor;

void main() {
    vec2 px = fullPx(gl_FragCoord.xy);
    // the prototype measures in image pixels, y down
    vec2 dxy = vec2(px.x - vCentre.x, vCentre.y - px.y);
    vec2 s = vec2(vTrail.x, -vTrail.y);
    float l2 = dot(s, s);
    if (l2 > 1.0e-6) {
        float k = clamp(dot(dxy, s) / l2, -1.0, 0.0);
        dxy -= k * s;
    }
    float ca = cos(vParams.z);
    float sa = sin(vParams.z);
    vec2 uv = vec2(dxy.x * ca + dxy.y * sa, -dxy.x * sa + dxy.y * ca) / vRadius;
    float shape;
    if (vParams.x < 0.5) {
        // stored divided by 1.3 (RealFxTables.PUFF_SCALE)
        shape = all(lessThan(abs(uv), vec2(1.0))) ? texture(PuffAtlas, vec3(uv * 0.5 + 0.5, vParams.y)).r * 1.3 : 0.0;
    } else {
        float r = max(abs(uv.x), abs(uv.y) * 1.6);
        shape = 1.0 - smoothstep(0.75, 1.0, r);
    }
    float fade = clamp((sceneViewZ(px) - vZ) / max(vParams.w, 1.0e-3), 0.0, 1.0);
    float a = clamp(vColor.a * shape * fade, 0.0, 1.0);
    if (a <= 1.0e-4) discard;
    vec3 col = vLit > 0.5 ? skyLit(vColor.rgb) : vColor.rgb;
    fragColor = vec4(col * a, a);
}
