// Whether a pixel shows the body. The file that includes it declares GroupDepth, SceneDepth, DepthRange, Edge and Hidden:
// so much nearer than the body, x blocks and y more for each block it is away, is what hides it; and z, unless it is below 0,
// is how much farther the picture may be there: a block that is no longer there does not hide what one sees in its place.

// A shader pack smooths outlines: so near to one a pixel of the body has the colour of what lies beside it in it, too. By the
// picture's height, for a pack may draw a large picture out of a smaller one.
float edgePixels() {
    return max(Edge * float(textureSize(GroupDepth, 0).y), 2.0);
}

float ahead(float depth) {
    return DepthRange.x / ((1.0 - depth) + depth * DepthRange.y);
}

bool isSeen(ivec2 px) {
    float own = texelFetch(GroupDepth, px, 0).r;
    if (own >= 1.0) return false;
    float body = ahead(own);
    float nearer = body - ahead(texelFetch(SceneDepth, px, 0).r);
    float hidden = Hidden.x + Hidden.y * body;
    return nearer <= hidden && (Hidden.z < 0.0 || -nearer <= Hidden.z + hidden);
}

const vec2 ROUND[8] = vec2[8](vec2(-1.0, 0.0), vec2(1.0, 0.0), vec2(0.0, -1.0), vec2(0.0, 1.0),
    vec2(-0.7, -0.7), vec2(0.7, -0.7), vec2(-0.7, 0.7), vec2(0.7, 0.7));

// Whether the body is seen so far to every side, and half as far, for what stands before it may be narrower than that.
bool isWithin(ivec2 px) {
    for (int k = 0; k < 16; k++) {
        vec2 off = ROUND[k & 7] * edgePixels() * (k < 8 ? 1.0 : 0.5);
        if (!isSeen(clamp(px + ivec2(sign(off) * floor(abs(off) + 0.5)), ivec2(0), textureSize(GroupDepth, 0) - 1))) return false;
    }
    return true;
}
