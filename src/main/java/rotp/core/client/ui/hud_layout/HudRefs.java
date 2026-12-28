package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

/** Vanilla's boxes from a frame's values, as Gui draws them (1.21.1). */
public final class HudRefs {
	public static final int HOTBAR_WIDTH = 182;
	public static final int CROSSHAIR = 15;
	/** Vanilla's first status row and its default height: one row of hearts above the hotbar. */
	public static final int STATUS_BASE = 39;
	/** Kept for a boss bar that a mod draws itself: the frames of the mods that do so are up to this wide. */
	private static final int OWN_BOSS_BAR_WIDTH = 280;
	private static final int EFFECT_STEP = 25;
	private static final int EFFECT_SIZE = 24;

	private HudRefs() {}

	public static HudBox box(HudFrameState frame, HudRef ref) {
		int width = frame.width();
		int height = frame.height();
		int centre = width / 2;
		return switch (ref) {
			case SCREEN -> new HudBox(0, 0, width, height);
			case HOTBAR -> new HudBox(centre - 91, height - 22, HOTBAR_WIDTH, 22);
			case HOTBAR_MAIN -> new HudBox(frame.mainArmRight() ? centre + 97 : centre - 113, height - 20, 18, 18);
			case HOTBAR_OFF -> new HudBox(frame.mainArmRight() ? centre - 120 : centre + 91, height - 23, 29, 24);
			case XP_SLOT -> new HudBox(centre - 91, height - 36, HOTBAR_WIDTH, 12);
			case STATUS_LEFT -> new HudBox(centre - 91, height - frame.leftHeight(), 81, 0);
			case STATUS_RIGHT -> new HudBox(centre + 10, height - frame.rightHeight(), 81, 0);
			case STATUS_TOP -> new HudBox(centre - 91, height - Math.max(frame.leftHeight(), frame.rightHeight()), HOTBAR_WIDTH, 0);
			case ACTION_BAR -> actionBar(width, height, frame.leftHeight(), frame.rightHeight());
			case CROSSHAIR -> new HudBox((width - CROSSHAIR) / 2, (height - CROSSHAIR) / 2, CROSSHAIR, CROSSHAIR);
			case EFFECTS -> effects(width, frame.beneficialEffects(), frame.harmfulEffects(), frame.demo());
			case BOSS_BARS -> frame.bossBars() != null ? frame.bossBars() : new HudBox(centre - 91, 3, HOTBAR_WIDTH, 0);
		};
	}

	/** Gui.renderOverlayMessage's box: the text 4 above the shifted line, with its 2-pixel backdrop. */
	public static HudBox actionBar(int width, int height, int leftHeight, int rightHeight) {
		int shift = Math.max(Math.max(leftHeight, rightHeight) + 9, 68);
		return new HudBox(width / 2 - 91, height - shift - 6, HOTBAR_WIDTH, 13);
	}

	/** Gui.renderEffects: beneficial icons on the first row from the right, harmful ones on the second; demo mode is lower. */
	public static HudBox effects(int width, int beneficial, int harmful, boolean demo) {
		int top = demo ? 16 : 1;
		HudBox rows = new HudBox(width, top, 0, 0);
		if (beneficial > 0) {
			rows = rows.union(new HudBox(width - EFFECT_STEP * beneficial, top, EFFECT_STEP * beneficial - 1, EFFECT_SIZE));
		}
		if (harmful > 0) {
			rows = rows.union(new HudBox(width - EFFECT_STEP * harmful, top + 26, EFFECT_STEP * harmful - 1, EFFECT_SIZE));
		}
		return rows;
	}

	/**
	 * The room of a boss bar that vanilla places at {@code x}, {@code y}: the bar and the name over it. Cancelled, a mod draws it
	 * instead, in a frame of its own that is known only by the rows it asks for before the next bar
	 * ({@code increment}); asking for none it draws nothing there, and the room is null.
	 */
	@Nullable
	public static HudBox bossBar(int x, int y, int nameWidth, boolean cancelled, int increment) {
		int centre = x + HOTBAR_WIDTH / 2;
		HudBox name = new HudBox(centre - nameWidth / 2, y - 9, nameWidth, 9);
		if (!cancelled) {
			return new HudBox(x, y, HOTBAR_WIDTH, 5).union(name);
		}
		return increment > 0 ? new HudBox(centre - OWN_BOSS_BAR_WIDTH / 2, y - 9, OWN_BOSS_BAR_WIDTH, 9 + increment).union(name) : null;
	}

	/** Vanilla's attack indicator under the crosshair (attackIndicator CROSSHAIR), at its largest. */
	public static HudBox crosshairIndicator(HudFrame frame) {
		return new HudBox(frame.width() / 2 - 8, frame.height() / 2 + 9, 16, 16);
	}
}
