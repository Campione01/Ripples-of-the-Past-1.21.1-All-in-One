package rotp.core.powersystem.standpower.client_screens;

import rotp.core.api.client.StandInfoBlocks;

/**
 * The Stand info page's Eject Stand Disc button, the same in either look: when it shows and where. It sits at the bottom
 * right of the add-ons' block area, which then ends above it, and the Stand's model moves left as for the blocks. No
 * client classes here, so a smoke test can load it.
 */
public final class StandEjectButton {
	public static final String TEXT = "jojo_ripples.stand_eject.";
	public static final int HEIGHT = 18;
	static final int MIN_WIDTH = 60;
	private static final int PADDING = 12;

	private StandEjectButton() {}

	/** {@code allowed}: the server's playersCanEjectStandDisc; {@code ownStand}: the page shows the player's own Stand. */
	public static boolean shown(boolean allowed, boolean hasStand, boolean ownStand) {
		return allowed && hasStand && ownStand;
	}

	/** x, y, width and height on a page at windowX, windowY, for a label that wide; a longer label scrolls in it. */
	public static int[] bounds(int windowX, int windowY, int labelWidth) {
		int width = Math.min(StandInfoBlocks.WIDTH, Math.max(MIN_WIDTH, labelWidth + PADDING));
		return new int[] { windowX + StandInfoBlocks.X + StandInfoBlocks.WIDTH - width,
				windowY + StandInfoBlocks.Y + StandInfoBlocks.HEIGHT - HEIGHT, width, HEIGHT };
	}

	/** How tall the add-ons' blocks may draw. */
	public static int blocksHeight(boolean shown) {
		return shown ? StandInfoBlocks.HEIGHT - HEIGHT - StandInfoBlocks.GAP : StandInfoBlocks.HEIGHT;
	}
}
