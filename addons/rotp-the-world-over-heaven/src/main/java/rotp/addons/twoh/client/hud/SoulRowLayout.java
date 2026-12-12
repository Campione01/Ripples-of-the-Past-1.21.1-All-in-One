package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the soul row is drawn (owner via the coordinator, 2026-11-26): at its own place, unless the core shows a power's
 * energy bar there (Hamon, vampire, zombie, pillar man, and Spin's own: the row the soul counter shares with them). Then it moves down
 * below the bar, and below whatever else of the core's HUD would cover it there (the Stand toggles, the skill bar), so
 * both are seen whole. Without an energy bar in its way it never moves. Pure: the HUD passes the core elements' boxes.
 */
public final class SoulRowLayout {
    /** The space left between the row and what it moved below. */
    static final int GAP = 1;
    /** Enough steps for the core's default column of rows; a stack of anything taller is left as it is. */
    static final int MAX_STEPS = 6;
    /** The core's skill bar element (PowerHud's "controls"). */
    static final String SKILL_BAR = "controls";

    private SoulRowLayout() {}

    /** A rectangle in GUI pixels. */
    public record Box(int x, int y, int w, int h) {
        boolean overlaps(Box o) {
            return x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h;
        }

        int bottom() {
            return y + h;
        }
    }

    /** One of the core's HUD elements as drawn this frame. */
    public record Element(String name, Box box, boolean shown) {}

    /** What a core element covers, beyond its own box: a bar's 20 x 20 icon sits at (x - 4, y - 6) (core Bars users). */
    static Box covered(Element e) {
        Box b = e.box();
        if (isBar(e.name())) {
            int top = b.y() - 6;
            int bottom = Math.max(b.bottom(), b.y() + 14);
            return new Box(b.x() - 4, top, b.w() + 4, bottom - top);
        }
        return b;
    }

    static boolean isEnergy(String name) {
        return name.startsWith("energy_");
    }

    /** Spin's energy bar, a core HudElement of the Spin add-on at the same place as the energy bars (81, 28). */
    static final String SPIN_ENERGY = "rotp_spin_energy";
    /** Spin draws its "current / max" label this far right of the bar (SpinEnergyBar.LABEL_GAP). */
    static final int SPIN_LABEL_GAP = 4;

    static boolean isSpinEnergy(String name) {
        return SPIN_ENERGY.equals(name);
    }

    /** The bars the row moves below: the core's energy bars and Spin's. */
    static boolean blocksRow(String name) {
        return isEnergy(name) || isSpinEnergy(name);
    }

    /** Spin's drawn extent: its bar and the label to the bar's right, {@code labelWidth} pixels wide. */
    public static Box spinExtent(Box bar, int labelWidth) {
        return new Box(bar.x(), bar.y(), bar.w() + SPIN_LABEL_GAP + labelWidth, bar.h());
    }

    static boolean isBar(String name) {
        return isEnergy(name) || "stamina_bar".equals(name);
    }

    /** The others the row may have to clear once it has moved: the toggles and the skill bar under the bars. */
    static boolean isBelowBars(String name) {
        return "stand_toggles".equals(name) || SKILL_BAR.equals(name);
    }

    /**
     * The skill bar as the layout sees it: one element per row the core drew (PowerHudControlsElement.barBounds). The
     * element's own rectangle is never sized by the core (it stays 4, 44, -1, -1), so no row could ever overlap it.
     */
    public static List<Element> skillBar(boolean shown, List<Box> rows) {
        List<Element> bar = new ArrayList<>();
        for (Box row : rows) {
            bar.add(new Element(SKILL_BAR, row, shown));
        }
        return bar;
    }

    /** The row's top for this frame: its own {@code row.y()} unless an energy bar is shown in its way. */
    public static int rowY(Box row, List<Element> core) {
        boolean energyInWay = false;
        for (Element e : core) {
            if (e.shown() && blocksRow(e.name()) && row.overlaps(covered(e))) {
                energyInWay = true;
                break;
            }
        }
        if (!energyInWay) {
            return row.y();
        }
        int y = row.y();
        for (int step = 0; step < MAX_STEPS; step++) {
            Box at = new Box(row.x(), y, row.w(), row.h());
            int below = Integer.MIN_VALUE;
            for (Element e : core) {
                if (!e.shown() || !(blocksRow(e.name()) || isBelowBars(e.name()))) {
                    continue;
                }
                Box c = covered(e);
                if (at.overlaps(c)) {
                    below = Math.max(below, c.bottom());
                }
            }
            if (below == Integer.MIN_VALUE) {
                return y;
            }
            y = below + GAP;
        }
        return y;
    }
}
