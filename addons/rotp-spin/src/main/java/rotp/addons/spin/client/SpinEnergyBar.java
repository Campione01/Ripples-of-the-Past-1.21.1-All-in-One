package rotp.addons.spin.client;

/**
 * The Spin energy bar (owner 12-03: every bar in the textured style of the 0.8.x Tusk bars). Its texture holds the
 * empty groove (rows 0-9) and the gold fill (rows 10-19), 92 x 10 each, in seven equal cells. Pure, so the HUD
 * contract checks it without a client.
 */
public final class SpinEnergyBar {
    public static final int WIDTH = 92;
    public static final int HEIGHT = 10;
    public static final String TEXTURE = "textures/gui/spin_energy_bar.png";
    public static final int TEXTURE_WIDTH = WIDTH;
    public static final int TEXTURE_HEIGHT = 2 * HEIGHT;
    public static final int V_EMPTY = 0;
    public static final int V_FILL = HEIGHT;
    public static final int LABEL_GAP = 4;
    public static final int PROGRESS_GAP = 18;

    private SpinEnergyBar() {}

    /** Columns of gold inside the frame (drawn from x + 1) for the energy there is of the most shown. */
    public static int fillWidth(float current, float max) {
        if (!(max > 0.0F)) {
            return 0;
        }
        return (int) Math.floor((WIDTH - 2) * Math.max(0.0F, Math.min(1.0F, current / max)));
    }

    public static int progressFillWidth(int width, float fraction) {
        return (int) Math.floor(width * Math.max(0.0F, Math.min(1.0F, fraction)));
    }
}
