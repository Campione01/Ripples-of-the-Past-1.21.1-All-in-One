package rotp.addons.twoh.client.canonfx.bend;

/**
 * The cells of the pixel fronts over written blocks in this frame: they neither turn nor are taken, so they stay whole while the
 * block under them bends, the old one on their one side and the new one on the other. Positions camera-relative, in blocks.
 *
 * @param sheet the texture they are on; {@code count}: how many boxes, at most {@link #MOST}
 * @param from  four numbers a box: its lowest corner, and where its place on the sheet begins, in texels from the left
 * @param size  four numbers a box: its size, and where its place begins from below
 * @param cells of a block's length; {@code face}: a face's place on the sheet, in texels; {@code lift}: how far the cells stand
 *              off the box
 */
public record BendKeep(int sheet, int count, float[] from, float[] size, float cells, float face, float lift) {
    /** bend_layer.fsh's KEEP_MOST; there are never more pixel fronts at once. */
    public static final int MOST = 24;
}
