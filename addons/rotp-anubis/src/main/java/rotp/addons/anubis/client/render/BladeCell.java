package rotp.addons.anubis.client.render;

import javax.annotation.Nullable;

import org.joml.Vector3f;

/**
 * One texel of a sword just as its model shows it, in the space of the model (blocks). Whatever the spirit does to a blade is
 * another colour or another light on some of these, so it always lies on the picture's own steps.
 *
 * @param corners four, in the order of the face it was cut from
 * @param atlasUs one for each corner, in the block atlas
 * @param rgb its colour in the picture
 * @param tintIndex of its face, -1 for none
 * @param stone which part of the red stone in the guard it is, or null
 * @param steel whether it belongs to the blade
 * @param flat whether it looks sideways, not to the edge, the back or the point
 * @param along 0 at the root of the blade, 1 at its point
 * @param row texels from the root
 * @param fromEdge texel rows from the cutting edge, 0 for the edge itself
 * @param fromBack the same from the back
 */
record BladeCell(Vector3f[] corners, float[] atlasUs, float[] atlasVs, Vector3f normal, int rgb, int tintIndex, @Nullable Stone stone,
        boolean steel, boolean flat, float along, float row, int fromEdge, int fromBack) {
    /** The three tones of the stone, from its light corner to its dark one. */
    enum Stone { LIGHT, BODY, DEEP }
}
