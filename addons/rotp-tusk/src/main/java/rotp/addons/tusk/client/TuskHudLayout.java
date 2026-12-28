package rotp.addons.tusk.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.act1.NailHud;
import rotp.core.client.ui.hud_layout.CoreHudLayout;
import rotp.core.client.ui.hud_layout.HudBox;
import rotp.core.client.ui.hud_layout.HudFrame;
import rotp.core.client.ui.hud_layout.HudRef;
import rotp.core.client.ui.hud_layout.HudStack;
import rotp.core.client.ui.hud_power.BarReadout;
import rotp.core.config.client.StandToggle;

/**
 * Where the Tusk bars sit above the vanilla status bars (0.8.0 TuskHudLayout), where the hole hint's lines go, and their
 * ids in the core's HUD layout. A bar the player moved no longer reserves its rows over the status bars.
 */
public final class TuskHudLayout {
    public static final String NAIL_BAR = "rotp_t:nail_bar";
    public static final String CAVALRY_SPIN = "rotp_t:cavalry_spin";
    public static final String HOLE_HINT = "rotp_t:hole_hint";
    public static final Component COUNT_SAMPLE = Component.literal("20/20");
    /**
     * As wide as the hole hint gets on one line in any language Tusk ships, with some room for longer key names: where so
     * wide a line would reach the Stand toggles' row, every hint stands under the row.
     */
    public static final int HINT_WIDEST = 800;
    private static final int HINT_TOP = 8;
    private static final int HINT_GAP = HudStack.TOP_CENTRE.gap();
    /** Under the toggles' row: less than the gap, or the five lines of a 480x270 screen reach the crosshair. */
    private static final int HINT_UNDER_ROW = 2;
    /** With less room than this beside the core's bars the hint takes the Stand icons' columns too, then the bars'. */
    private static final int HINT_MIN_ROOM = 120;
    /** The Stand's effect icons of one row that the hint leaves room for. */
    private static final int STAND_ICONS = 3;
    /** The crosshair's area, from the screen's middle: the core packs nothing onto it. */
    private static final int CROSSHAIR_AREA = 16;

    public static int x(int width) {
        return width / 2 - 91;
    }

    public static int nailsY(Gui gui, int height) {
        return nailsY(height, gui.leftHeight, gui.rightHeight);
    }

    public static int nailsY(int height, int leftHeight, int rightHeight) {
        return Math.max(20, height - Math.max(49, Math.max(leftHeight, rightHeight)) - 9);
    }

    /**
     * The bar (182), the count right of it (x + 187, a line from y - 1), the charge line over it; the bar alone with no
     * room for a count ({@link #countWidth}).
     */
    public static HudBox nailBox(int x, int y, int countWidth, int lineHeight) {
        if (countWidth <= 0) {
            return new HudBox(x, y - NailHud.CHARGE_OFFSET, NailHud.WIDTH, NailHud.CHARGE_OFFSET + NailHud.HEIGHT);
        }
        return new HudBox(x, y - NailHud.CHARGE_OFFSET, 187 + countWidth,
                NailHud.CHARGE_OFFSET + Math.max(NailHud.HEIGHT, lineHeight - 1));
    }

    /** The count's room: the sample's width, none while the player turned the bar numbers off. */
    public static int countWidth(BarReadout.Visibility numbers, int sampleWidth) {
        return numbers == BarReadout.Visibility.OFF ? 0 : sampleWidth;
    }

    public static HudBox spinBox(int x, int y) {
        return new HudBox(x, y, 182, 5);
    }

    /** Whoever can ever see a Tusk bar: a Tusk user, at any ACT. */
    public static boolean tuskUser() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && TuskAddon.isTuskUser(player);
    }

    public static void reserve(Gui gui, int height, int top) {
        int reserved = height - top + 5;
        gui.leftHeight = Math.max(gui.leftHeight, reserved);
        gui.rightHeight = Math.max(gui.rightHeight, reserved);
    }

    /**
     * Where the hole hint's lines go: their middle, the first one's top and the width none of them passes; and where they
     * start instead when they reach down to the crosshair's area, as long as they end on the screen.
     */
    public record HintPlace(int centre, int top, int room, int crosshairTop, int besideCrosshair, int screen) {
        private static HintPlace of(HudFrame frame, int centre, int top, int room) {
            return new HintPlace(centre, top, room, frame.height() / 2 - CROSSHAIR_AREA,
                    frame.width() / 2 + CROSSHAIR_AREA + HINT_GAP, frame.width());
        }
    }

    /**
     * The classic look: 0.8.0's one line, centred at y 8. The R775 look: under the Stand toggles' row, shown or not,
     * because the row comes for two seconds when a toggle flips; and between the core's bars and the Stand's effect icons,
     * shown or not, where the widest line, centred, would lie on the bars: no language's hint goes down under either.
     */
    public static HintPlace hintPlace(HudFrame frame, boolean classic) {
        int centre = frame.width() / 2;
        if (classic) {
            return HintPlace.of(frame, centre, HINT_TOP, Integer.MAX_VALUE);
        }
        HudBox toggles = togglesRow(frame);
        int widestLeft = centre - HINT_WIDEST / 2;
        int top = widestLeft < toggles.right() + HINT_GAP ? toggles.bottom() + HINT_UNDER_ROW : HINT_TOP;
        int left = CoreHudLayout.SKILL_BAR_X + CoreHudLayout.SKILL_BAR_BAND + HINT_GAP;
        if (widestLeft >= left) {
            return HintPlace.of(frame, centre, top, 2 * (centre - left));
        }
        int right = CoreHudLayout.standEffects(frame.width(), STAND_ICONS, 0, false).x() - HINT_GAP;
        if (right - left < HINT_MIN_ROOM) {
            right = frame.width() - HINT_GAP;
        }
        if (right - left < HINT_MIN_ROOM) {
            return HintPlace.of(frame, centre, top, right - HINT_GAP);
        }
        return HintPlace.of(frame, (left + right) / 2, top, right - left);
    }

    /** The R775 look's row with every toggle shown, under the boss bars and the effect icons it would lie on. */
    private static HudBox togglesRow(HudFrame frame) {
        HudBox row = CoreHudLayout.standToggles(StandToggle.values().length, false, frame.width());
        for (HudRef above : new HudRef[] {HudRef.BOSS_BARS, HudRef.EFFECTS, HudRef.BOSS_BARS}) {
            HudBox box = frame.ref(above);
            if (row.overlaps(box)) {
                row = row.at(row.x(), box.bottom() + HudStack.TOP_LEFT.gap());
            }
        }
        return row;
    }

    /** The box of the hint's lines, the widest {@code textWidth}. */
    public static HudBox hintBox(HintPlace place, int textWidth, int lines, int lineHeight) {
        HudBox box = new HudBox(place.centre() - textWidth / 2, place.top(), textWidth, lines * lineHeight);
        boolean aside = box.bottom() > place.crosshairTop() && box.x() < place.besideCrosshair()
                && place.besideCrosshair() + textWidth <= place.screen();
        return aside ? box.at(place.besideCrosshair(), box.y()) : box;
    }

    public static int spinY(Gui gui, int height) {
        return nailsY(gui, height) - 13;
    }

    public static int spinY(int height, int leftHeight, int rightHeight) {
        return nailsY(height, leftHeight, rightHeight) - 13;
    }

    private TuskHudLayout() {}
}
