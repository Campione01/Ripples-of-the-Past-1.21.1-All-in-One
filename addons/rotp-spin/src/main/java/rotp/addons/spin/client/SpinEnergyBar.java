package rotp.addons.spin.client;

import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.client.ui.hud_power.BarSprites;

/**
 * Where the Spin's energy bar stands: in the row of the core's energy bars, {@code rowY} (PowerHud.AbilityHud#energyRowY),
 * in the R775 look (owner, 12-22) as the core's slim bar, in the classic look as the core's classic bar. The number of both
 * is the core's BarReadout. All coordinates are GUI units, x and y an element's upper left corner. Pure, so the HUD contract
 * checks it without a client.
 */
public final class SpinEnergyBar {
    public static final int LABEL_GAP = 4;
    /** Under this share of the most shown the classic look's number reads low. */
    public static final float LOW_SHARE = 0.35F;

    private SpinEnergyBar() {}

    /** The element at its default place, on a screen {@code screenWidth} wide. */
    public static HudBox place(boolean classic, int screenWidth, int rowY) {
        return classic
                ? new HudBox(CoreHudLayout.BAR_X, rowY,
                        CoreHudLayout.SHAFT_X + CoreHudLayout.CLASSIC_BAR_LENGTH, CoreHudLayout.CLASSIC_BAR_HEIGHT)
                : new HudBox(CoreHudLayout.BAR_X, rowY,
                        CoreHudLayout.SHAFT_X + BarSprites.Shaft.of(true, screenWidth).length, BarSprites.SLIM_ROWS);
    }

    /** What the bar covers, without its number. */
    public static HudBox bar(int x, int y, boolean classic, int screenWidth) {
        return classic
                ? new HudBox(x + CoreHudLayout.SHAFT_X, y, CoreHudLayout.CLASSIC_BAR_LENGTH, CoreHudLayout.CLASSIC_BAR_HEIGHT)
                : CoreHudLayout.slimBar(x, y, screenWidth);
    }

    /** The number, {@code numberWidth} wide: in the classic look {@link #LABEL_GAP} after the bar, level with its top. */
    public static HudBox number(int x, int y, boolean classic, int screenWidth, int numberWidth, int lineHeight) {
        return classic
                ? new HudBox(bar(x, y, true, screenWidth).right() + LABEL_GAP, y, numberWidth, lineHeight)
                : CoreHudLayout.slimReadout(x, y, numberWidth, screenWidth);
    }

    /**
     * What packing keeps free for the bar and its number, as wide as the widest number for the most shown: the bar alone
     * while the player turned the numbers off.
     */
    public static HudBox reserved(int x, int y, boolean classic, int screenWidth, BarReadout.Visibility numbers,
            int numberWidth, int lineHeight) {
        HudBox bar = bar(x, y, classic, screenWidth);
        return numbers == BarReadout.Visibility.OFF ? bar
                : bar.union(number(x, y, classic, screenWidth, numberWidth, lineHeight));
    }
}
