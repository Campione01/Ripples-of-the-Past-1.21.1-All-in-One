package rotp.addons.d4c.client;

/**
 * The ten parts drawn as a body on the Stand info page, facing the player (the body's left on the right): ears over the
 * head, the eyes beside it, the arms beside the heart, then the thorax, the spine and the legs down the middle. Indexes
 * are those of {@code D4CSaintCorpse.parts()}.
 */
public final class D4CCorpseFigure {
    public static final int PIP = 7;
    public static final int STEP = 9;
    public static final int COLUMNS = 3;
    public static final int ROWS = 6;
    public static final int WIDTH = (COLUMNS - 1) * STEP + PIP;
    public static final int HEIGHT = (ROWS - 1) * STEP + PIP;
    /** Column and row of ears, left eye, right eye, head, heart, left arm, right arm, legs, thorax, spine. */
    private static final int[][] AT = {{1, 0}, {2, 1}, {0, 1}, {1, 1}, {1, 2}, {2, 2}, {0, 2}, {1, 5}, {1, 3}, {1, 4}};

    private D4CCorpseFigure() {}

    public static int count() {
        return AT.length;
    }

    public static int x(int part) {
        return AT[part][0] * STEP;
    }

    public static int y(int part) {
        return AT[part][1] * STEP;
    }

    /** The part under (dx, dy) from the figure's corner, or -1. */
    public static int at(int dx, int dy) {
        for (int part = 0; part < AT.length; part++) {
            if (dx >= x(part) && dx < x(part) + PIP && dy >= y(part) && dy < y(part) + PIP) {
                return part;
            }
        }
        return -1;
    }
}
