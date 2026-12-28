package rotp.addons.anubis.client.render;

import java.util.List;

import org.joml.Vector3f;

/**
 * A sword as its model has it: all its texels, how the blade lies in it and where the fist is. Everything in the space of the
 * model, in blocks. The three directions stand at right angles to one another and are one long; {@code across} is
 * {@code toPoint x toEdge}, so a positive turn about it brings the point toward the edge.
 *
 * @param grip the middle of the fist
 * @param point the end of the blade
 * @param toEdge the side that cuts: the lower one when the sword is held forward
 * @param texelBlocks how long one is, or several together where the picture is finer than most
 * @param rows how many of them the blade is long
 * @param brightRow which texel row from the edge shines: the first, or the second where the picture has a dark outline
 * @param ridge the texel row between edge and back, counted from the edge
 * @param cuttingLine the edge from the root to the point, {@link #LINE_POINTS} places at equal distances
 * @param halfThickBlocks how far the thickest part of it stands out to either side
 * @param sizeInHand how many blocks a block of the model is in somebody's hand
 */
record BladeShape(List<BladeCell> cells, Vector3f grip, Vector3f point, Vector3f toPoint, Vector3f toEdge, Vector3f across,
        float texelBlocks, float rows, int brightRow, int ridge,
        List<Vector3f> cuttingLine, float halfThickBlocks, float sizeInHand) implements ShadeForm.Sword {
    static final int LINE_POINTS = 9;

    /** Between edge and back. @param share of the way from the root to the point */
    Vector3f middle(float share) {
        float place = share * (LINE_POINTS - 1);
        int before = Math.min((int) place, LINE_POINTS - 2);
        return new Vector3f(cuttingLine.get(before)).lerp(cuttingLine.get(before + 1), place - before)
                .sub(new Vector3f(toEdge).mul(ridge * texelBlocks));
    }
}
