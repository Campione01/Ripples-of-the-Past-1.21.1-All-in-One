// The window the flame is worked out in: a part of the picture round the two, of its own fixed size, so that the flame costs
// the same and is as fine whether they stand near or far. Blocks are measured on the plane through their middle that faces
// the eye, x to the right and y as near to the world's up as that plane allows.

// the window in the picture (0 to 1): its lowest corner and its size
uniform vec4 Window;
// where their middle is in the window, and how much of the window one block to the right and one block up takes
uniform vec2 MiddleAt;
uniform vec4 Steps;

vec2 picture(vec2 inWindow) {
    return Window.xy + inWindow * Window.zw;
}

vec2 blocks(vec2 inWindow) {
    vec2 d = inWindow - MiddleAt;
    float det = Steps.x * Steps.w - Steps.y * Steps.z;
    return vec2(d.x * Steps.w - d.y * Steps.z, d.y * Steps.x - d.x * Steps.y) / det;
}

vec2 window(vec2 inBlocks) {
    return MiddleAt + Steps.xy * inBlocks.x + Steps.zw * inBlocks.y;
}
