// How far an effect round a mask reaches in this direction, away from the mask, as a multiple of its usual reach: more where
// `trail` points, by the share of it that lies in the direction, and on the side in front TRAIL_FRONT of that less.
// OutlineField takes for the nearest pixel the one whose distance over this is the smallest, and what is drawn after it has to
// measure alike. With the plainly nearest pixel the reach would jump half way between two limbs, where the one behind gives
// its short side and the one ahead its long one.
const float TRAIL_FRONT = 0.6;

float stretchToward(vec2 outward, vec2 trail) {
    float along = dot(outward, trail) / max(length(outward), 0.5);
    return 1.0 + (along > 0.0 ? along : along * TRAIL_FRONT);
}
