package rotp.addons.tusk.client;

/** 0.8.0 ActWheelSelection: which ACT slot the pointer is on, from the screen centre. */
public final class ActWheelSelection {
    private static final double DEAD_ZONE_SQUARED = 14.0 * 14.0;

    private ActWheelSelection() {}

    /** The ACT at offset (dx, dy): up ACT1, right ACT2, left ACT3, down ACT4; the current ACT in the centre. */
    public static int at(double dx, double dy, int current) {
        if (dx * dx + dy * dy < DEAD_ZONE_SQUARED) {
            return current;
        }
        return Math.abs(dx) > Math.abs(dy) ? (dx > 0.0 ? 1 : 2) : (dy < 0.0 ? 0 : 3);
    }
}
