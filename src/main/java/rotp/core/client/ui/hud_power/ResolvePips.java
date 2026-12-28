package rotp.core.client.ui.hud_power;

import javax.annotation.Nullable;

/**
 * Which of the official version's Resolve pip sprites (textures/hud/stand_resolve) show a 1.16 Resolve state. The
 * official drew its own four Resolve stages with them; here the stages are the Resolve levels.
 */
public final class ResolvePips {
	public static final int PIPS = 4;

	/** Counts of pips, each 0 to 4: filled for the level, outlined for the highest level reached, or the Resolve mode's level. */
	public record Shown(int filled, int outlined, int modeLevel) {}

	/** The empty row alone. */
	public static final Shown NONE = new Shown(0, 0, 0);

	private ResolvePips() {}

	/**
	 * Null when the Stand's level count is not four, which the pips cannot show: the strip shows it instead.
	 * {@code resolveEffectLevel} is the Resolve effect's amplifier, -1 without one.
	 */
	public static @Nullable Shown of(int level, int highestLevel, int maxLevel, int resolveEffectLevel) {
		if (maxLevel != PIPS) {
			return null;
		}
		if (resolveEffectLevel >= 0) {
			// the effect's amplifier is the level the mode started at, and the mode raises it by one
			return new Shown(0, 0, clamp(resolveEffectLevel + 1));
		}
		int filled = clamp(level);
		return new Shown(filled, Math.max(filled, clamp(highestLevel)), 0);
	}

	private static int clamp(int pips) {
		return Math.max(0, Math.min(PIPS, pips));
	}

	// the R775 look draws each pip from one 6 x 6 cell of hud/v1/resolve/pips.png, where the official sprites have them

	public static final int CELL = 6;
	public static final int CELL_EMPTY = 0;
	/** A level reached once and lost since: a bronze rim round an empty bed. */
	public static final int CELL_REACHED = 1;
	public static final int CELL_FILLED = 2;
	public static final int CELL_MODE = 3;
	public static final int CELLS = 4;
	/** The pips' top under the bar's box, as in the official 32 x 16 sprites. */
	public static final int Y = 2;

	/** How many pips stand: the Resolve mode's level, or all four. */
	public static int count(Shown shown) {
		return shown.modeLevel() > 0 ? shown.modeLevel() : PIPS;
	}

	/** Pip {@code index}'s x under the bar, as the official sprites have it: 8 apart from 1, fewer than four centred. */
	public static int x(int index, int count) {
		return 1 + 4 * (PIPS - count) + 8 * index;
	}

	/** The cell pip {@code index} takes. */
	public static int cell(Shown shown, int index) {
		if (shown.modeLevel() > 0) {
			return CELL_MODE;
		}
		return index < shown.filled() ? CELL_FILLED : index < shown.outlined() ? CELL_REACHED : CELL_EMPTY;
	}
}
