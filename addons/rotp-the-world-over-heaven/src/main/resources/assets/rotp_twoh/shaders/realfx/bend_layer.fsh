#version 330 core
// A body taken out of the picture (BodyLayer), a layer of its own. Its colours are those of its visible pixels; where something
// hides it, along its outline and all round it, those of the nearest one within that edge, so that nothing drawn into its middle
// comes from beside it. A part so thin that it is all edge keeps its own.
// The cells of the pixel fronts over written blocks (BendKeep) are no part of it and stay as they are; the old block on their
// one side and the new one on the other are told apart, so that neither is drawn into the other.
#include "bend_field.glsl"

uniform sampler2D Found;            // bend_outline.fsh
uniform sampler2D GroupDepth;
uniform sampler2D SceneDepth;
uniform sampler2D SceneColor;
uniform vec2 DepthRange;
uniform vec3 Hidden;                // BendField.Body.hidden
uniform float Edge;                 // BendField.EDGE_SHARE
uniform float ScreenPixels;         // of the screen, to one of the layer's: BodyLayer

const int KEEP_MOST = 24;             // BendKeep.MOST
uniform int KeepCount;
uniform sampler2D KeepSheet;          // the cells of every front; an empty one has no alpha, and is white where the front has passed
uniform vec4 KeepFrom[KEEP_MOST];     // the box's lowest corner, camera-relative; w: its place on the sheet, right
uniform vec4 KeepSize[KEEP_MOST];     // its size in blocks; w: its place on the sheet, up
uniform vec3 KeepCells;               // cells of a block, cells of a face's place, how far the cells stand off the box
uniform vec3 Eye;                     // BendView.Rays: a pixel at x, y of -1 to 1, so many blocks ahead, is Eye + (Ahead + x Across + y Upwards) times that
uniform vec3 Ahead;
uniform vec3 Across;
uniform vec3 Upwards;

layout(location = 0) out vec4 fragColor;     // alpha: whether the body is there
layout(location = 1) out vec4 lies;          // how many blocks ahead it is, 0 where it is not; which side of a front, 0 for no front

#include "bend_seen.glsl"

const float ON_THE_BOX = 0.02;        // so near to where the cells stand a surface is theirs, in blocks
const int ELSEWHERE = 0;
const int BEFORE = 1;                 // the old block, which the front has not reached
const int PASSED = 2;                 // the new block
const int FRONT = 3;

// What of a written block a pixel shows. A front's place holds its faces as PixelBlocks has them, from left to right down, up,
// north and over them south, west, east; a row runs along x, on the faces west and east along z, and the rows lie over one
// another along y, on the faces down and up along z.
int part(ivec2 px) {
    if (KeepCount == 0) return ELSEWHERE;
    vec2 screen = (vec2(px) + 0.5) / vec2(textureSize(SceneDepth, 0)) * 2.0 - 1.0;
    vec3 place = Eye + (Ahead + screen.x * Across + screen.y * Upwards) * ahead(texelFetch(SceneDepth, px, 0).r);
    for (int i = 0; i < KeepCount; i++) {
        vec3 size = KeepSize[i].xyz;
        vec3 at = place - KeepFrom[i].xyz;
        vec3 low = -at - KeepCells.z;          // how far beyond where the cells stand, for the lower face of each axis
        vec3 high = at - size - KeepCells.z;
        vec3 beyond = max(low, high);
        float most = max(beyond.x, max(beyond.y, beyond.z));
        if (abs(most) > ON_THE_BOX) continue;
        int axis = beyond.y == most ? 1 : beyond.z == most ? 2 : 0;
        int face = (axis == 1 ? 0 : axis == 2 ? 2 : 4) + (high[axis] > low[axis] ? 1 : 0);
        int row = axis == 0 ? 2 : 0;
        int rows = axis == 1 ? 2 : 1;
        vec2 cells = clamp(floor(vec2(size[row], size[rows]) * KeepCells.x + 0.5), 1.0, KeepCells.y);
        vec2 cell = clamp(floor(vec2(at[row] / size[row], at[rows] / size[rows]) * cells), vec2(0.0), cells - 1.0);
        ivec2 texel = ivec2(KeepFrom[i].w, KeepSize[i].w) + ivec2(face % 3, face / 3) * int(KeepCells.y) + ivec2(cell);
        vec4 colour = texelFetch(KeepSheet, texel, 0);
        return colour.a > 0.5 ? FRONT : colour.r > 0.5 ? PASSED : BEFORE;
    }
    return ELSEWHERE;
}

void main() {
    vec2 inPart = gl_FragCoord.xy * ScreenPixels;
    ivec2 px = min(ivec2(First) + ivec2(inPart), textureSize(SceneDepth, 0) - 1);
    float own = texelFetch(GroupDepth, px, 0).r;
    int side = part(px);
    bool seen = isSeen(px) && side != FRONT;
    bool there = side != FRONT && own < 1.0
        && (seen || Hidden.z < 0.0 || ahead(texelFetch(SceneDepth, px, 0).r) < ahead(own));
    lies = vec4(there ? ahead(own) : 0.0, float(side), 0.0, 0.0);
    ivec2 texel = clamp(ivec2(inPart / TexelPixels), ivec2(0), lastTexel());
    vec4 found = texelFetch(Found, texel, 0);
    float farther = (distance(found.zw, vec2(texel)) - distance(found.xy, vec2(texel))) * TexelPixels;
    // a little within its edge may lie the block on the other side of a front
    bool edged = KeepCount == 0 && found.z >= 0.0 && farther <= 2.0 * edgePixels() + TexelPixels;
    if (seen && (!edged || isWithin(px))) {
        fragColor = vec4(texelFetch(SceneColor, px, 0).rgb, 1.0);
        return;
    }
    vec2 near = edged ? found.zw : found.xy;
    ivec2 from = clamp(pixelAt(ivec2(near)), ivec2(0), textureSize(SceneColor, 0) - 1);
    vec3 colour = near.x < 0.0 ? vec3(0.0) : texelFetch(SceneColor, from, 0).rgb;
    fragColor = vec4(colour, seen || there && near.x >= 0.0 ? 1.0 : 0.0);
}
