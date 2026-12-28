package rotp.addons.anubis.client.render;

/**
 * Where the spirit ends while it rises out of its mist, or dissolves from below: a height on the figure at rest over which it thins
 * out, a unit at a time and as its mist does.
 *
 * @param line up to where it is all there, in units; when it dissolves, up to where nothing is left of it
 * @param rises whether what is below is there, or what is above
 */
record Edge(float line, boolean rises) {
    /** From the end of its mist to the tips of its ears. */
    private static final float LOWEST_UNITS = 9;
    private static final float HIGHEST_UNITS = 40.5F;
    private static final float[] THINS_OUT = {0.76F, 0.52F, 0.30F, 0.12F};
    private static final float[] NO_STEPS = {};

    /** All of it is there. */
    static final Edge NONE = new Edge(Float.POSITIVE_INFINITY, true);

    /** @param share of the way it has gone, 0 to 1 */
    static Edge at(float share, boolean rises) {
        return new Edge(LOWEST_UNITS + (HIGHEST_UNITS - LOWEST_UNITS) * share, rises);
    }

    /** How much of it is to be seen at a height, 0 to 1. */
    float at(float height) {
        if (this == NONE) {
            return 1;
        }
        float over = rises ? height - line : line + THINS_OUT.length - height;
        return over <= 0 ? 1 : over >= THINS_OUT.length ? 0 : THINS_OUT[(int) over];
    }

    /** The heights at which that changes, from below. */
    float[] steps() {
        if (this == NONE) {
            return NO_STEPS;
        }
        float[] steps = new float[THINS_OUT.length + 1];
        for (int i = 0; i < steps.length; i++) {
            steps[i] = line + i;
        }
        return steps;
    }
}
