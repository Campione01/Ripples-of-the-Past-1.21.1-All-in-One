package rotp.addons.tusk.client.act1;

/**
 * Layout of the ACT2-4 nail HUD on the 0.8.x atlas {@code textures/gui/act1_nail_hud.png} (owner, 12-03: every bar in
 * the textured style of the original Tusk bars). The nail cells are cut from the atlas's own bars: the dark groove
 * under them, a blue bar for a ready nail, a dark teal one for a recovering nail, a dark purple one for a slot the
 * arm-only stage cannot use; the charge is drawn with the atlas's thin blue and gold lines. Pure, so the frontend
 * contract checks what each nail shows without a client.
 */
public final class NailHud {
    public static final int WIDTH = 182;
    public static final int HEIGHT = 5;
    public static final int SLOTS = 10;
    public static final int CELL_PITCH = 18;
    public static final int CELL_WIDTH = 16;
    public static final int FULL_CHARGE_TICKS = 35;
    public static final int CHARGE_WIDTH = 180;
    /** The charge's top above the nail row, two texels high (the 0.8.x line). */
    public static final int CHARGE_OFFSET = 4;
    public static final int TEXT_COLOR = 0x80C2F9;

    /** Rows of the 0.8.x atlas. */
    public static final int V_EMPTY = 71;
    public static final int V_READY = 81;
    public static final int V_COOLING = 86;
    public static final int V_LOCKED = 97;
    public static final int V_CHARGE = 54;
    public static final int V_CHARGE_FULL = 59;

    public enum Kind { READY, COOLING, LOCKED }

    /** One nail's fill: {@code width} texels at x offset (and u) {@code x}, from row {@code v}. */
    public record Cell(Kind kind, int x, int width, int v) {}

    private NailHud() {}

    public static Cell cell(int slot, boolean available, int cooldown, int cooldownLength) {
        int x = slot * CELL_PITCH;
        if (!available) {
            return new Cell(Kind.LOCKED, x, CELL_WIDTH, V_LOCKED);
        }
        if (cooldown <= 0) {
            return new Cell(Kind.READY, x, CELL_WIDTH, V_READY);
        }
        int width = cooldownLength <= 0 ? 0 : Math.max(0, cooldownLength - cooldown) * CELL_WIDTH / cooldownLength;
        return new Cell(Kind.COOLING, x, width, V_COOLING);
    }

    public static String count(int ready, int capacity) {
        return ready + "/" + capacity;
    }

    /** Columns of the charge line, as 0.8.x measured it. */
    public static int chargeFill(int chargeTicks) {
        return (int) (Math.max(0, Math.min(FULL_CHARGE_TICKS, chargeTicks)) * CHARGE_WIDTH / (float) FULL_CHARGE_TICKS);
    }

    public static boolean chargeFull(int chargeTicks) {
        return chargeTicks >= FULL_CHARGE_TICKS;
    }
}
