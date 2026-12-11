package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Small decisions of the vanilla-way HUD (owner, 2026-11-26), free of rendering so they can be checked on their own:
 * which side the targeted warning points to, where our icons join vanilla's effect icons, and which states written on
 * the player are new since the last look.
 */
public final class HudPlacement {
    /** The warning points left (-1), right (1), or nowhere (0: ahead or behind), as vanilla's subtitles do. */
    public static final int LEFT = -1, RIGHT = 1, NONE = 0;
    /** Vanilla's effect icons: 25 apart, beneficial on the top row, harmful 26 below it. */
    public static final int EFFECT_STEP = 25, EFFECT_ROW = 26;

    private HudPlacement() {}

    /**
     * The side of a caster at {@code relativeDegrees} from where the player looks (clockwise, -180 to 180): ahead within
     * 30 degrees and behind within 30 degrees point nowhere; everything else to its side.
     */
    public static int side(float relativeDegrees) {
        float a = relativeDegrees % 360F;
        if (a > 180F) {
            a -= 360F;
        }
        else if (a < -180F) {
            a += 360F;
        }
        if (Math.abs(a) <= 30F || Math.abs(a) >= 150F) {
            return NONE;
        }
        return a > 0 ? RIGHT : LEFT;
    }

    /**
     * The left edge of our {@code index}-th icon in a row of vanilla's effect icons, after the {@code vanillaInRow}
     * icons vanilla drew in that row (Gui.renderEffects counts from the right edge).
     */
    public static int effectX(int screenWidth, int vanillaInRow, int index) {
        return screenWidth - EFFECT_STEP * (vanillaInRow + index + 1);
    }

    /** The top of an effect row: 1, or 16 in a demo world, and 26 lower for the harmful row. */
    public static int effectY(boolean harmful, boolean demo) {
        return 1 + (demo ? 15 : 0) + (harmful ? EFFECT_ROW : 0);
    }

    /** How many icons fit before the row would leave the screen on the left. */
    public static int effectRoom(int screenWidth, int vanillaInRow) {
        return Math.max(0, screenWidth / EFFECT_STEP - vanillaInRow);
    }

    /** The keys in {@code now} that were not in {@code before}, in the order of {@code now}. */
    public static <K> List<K> added(Set<K> before, Collection<K> now) {
        List<K> out = new ArrayList<>();
        for (K k : now) {
            if (!before.contains(k)) {
                out.add(k);
            }
        }
        return out;
    }
}
