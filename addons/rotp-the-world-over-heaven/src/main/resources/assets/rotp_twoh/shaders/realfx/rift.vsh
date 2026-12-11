#version 330 core
// The realistic rifts (CANON-FX.md 12.4.7), one instance per element: the classic element's own quad (RiftQuads), given
// as its first corner and its two edges (the atlas's u and v directions), camera-relative. Modes 2 and 3 (the light and
// the shimmer on the ground round a crack) widen it by Margin blocks each way and skip shards and blotches.
#include "realfx_common.glsl"

in vec4 aC0;         // the corner at the sprite's (0, 0); w: kind (0 crack, 1 shard, 2 blotch)
in vec4 aU;          // the edge to the corner at (1, 0)
in vec4 aV;          // the edge to the corner at (0, 1)
in vec4 aCell;       // the sprite's atlas cell: x, y, w, h in texels
in vec4 aState;      // how open, the sheen's strength, the sprite's largest distance, the sprite's index

uniform int Mode;
uniform float Margin;

out vec2 vUv;
out vec3 vRel;
flat out vec4 vC0;
flat out vec3 vU;
flat out vec3 vV;
flat out vec4 vCell;
flat out vec4 vState;

void main() {
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    int kind = int(aC0.w + 0.5);
    vC0 = aC0;
    vU = aU.xyz;
    vV = aV.xyz;
    vCell = aCell;
    vState = aState;
    if (Mode >= 2 && kind != 0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        vUv = vec2(0.0);
        vRel = vec3(0.0);
        return;
    }
    vec2 grow = Mode >= 2 ? vec2(Margin / length(aU.xyz), Margin / length(aV.xyz)) : vec2(0.0);
    vec2 uv = mix(-grow, 1.0 + grow, corner);
    vec3 p = aC0.xyz + aU.xyz * uv.x + aV.xyz * uv.y;
    gl_Position = ViewProj * vec4(p, 1.0);
    vUv = uv;
    vRel = p;
}
