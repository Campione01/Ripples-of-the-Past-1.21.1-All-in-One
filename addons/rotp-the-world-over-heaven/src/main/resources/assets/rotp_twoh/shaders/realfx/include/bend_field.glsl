// What the small passes over a bent body share (BendField): a field of texels over the body's part of the screen, coarser than
// its pixels. Lengths in blocks on the plane through the point the bending goes out from, turned to the eye; y goes up.

uniform vec2 Field;           // texels in use, from the lower left corner of the textures
uniform vec2 First;           // the first pixel of the body's part of the screen
uniform float TexelPixels;    // of a texel, each way
uniform float TexelBlocks;
uniform vec2 Origin;          // that point, in texels

ivec2 lastTexel() {
    return ivec2(Field) - 1;
}

// The texel's middle.
vec2 blocksAt(ivec2 texel) {
    return (vec2(texel) + 0.5 - Origin) * TexelBlocks;
}

ivec2 pixelAt(ivec2 texel) {
    return ivec2(First + (vec2(texel) + 0.5) * TexelPixels);
}

float smoothed(float from, float to, float x) {
    float t = clamp((x - from) / (to - from), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}
