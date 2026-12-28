package rotp.addons.twoh.client.canonfx.overwrite.real;

/**
 * The view of one who is written on and sees it with their own eyes: where the eyes are in the world, and the unit axes of
 * the view. What stands in it keeps to its edge.
 */
record OwnView(double x, double y, double z, double[] right, double[] up, double[] forward) {
    /** Nothing is drawn nearer to the middle of the view than this. */
    static final double CLEAR_DEGREES = 12.0;

    /**
     * A point of the view: {@code across} to the right and {@code above}, as tangents of the angle from its middle, at a
     * depth in blocks.
     */
    double[] at(double across, double above, double depth) {
        double[] p = {x, y, z};
        for (int i = 0; i < 3; i++) {
            p[i] += depth * (forward[i] + across * right[i] + above * up[i]);
        }
        return p;
    }
}
