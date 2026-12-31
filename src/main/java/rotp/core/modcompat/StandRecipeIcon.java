package rotp.core.modcompat;

import java.util.List;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.crafting.StandUserShapedRecipe;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;

/** The icon of the Stand a recipe asks for, as a recipe viewer draws it above the arrow: the place and pace of 1.16.5. Client side. */
public final class StandRecipeIcon {
	/** Its corner in the crafting layout of JEI, whose grid and arrow EMI has in the same places. */
	public static final int X = 62;
	public static final int Y = 2;
	public static final int SIZE = 16;
	private static final long CYCLE_MS = 1000;

	private long shownAtMs;

	/** Several Stands take turns; nothing is drawn for a recipe of any Stand's user or of unknown Stands. */
	public void draw(GuiGraphics graphics, StandUserShapedRecipe recipe, int x, int y) {
		List<StandType> stands = recipe.getStandTypes();
		if (stands.isEmpty()) {
			return;
		}
		// the clock of JEI's own cycling items, so that they change together; Shift holds the icon, as in 1.16.5
		if (!Screen.hasShiftDown()) {
			shownAtMs = System.currentTimeMillis();
		}
		StandType stand = stands.get((int) (shownAtMs / CYCLE_MS % stands.size()));
		StandSkin skin = StandSkinsLoader.getInstance().getDefaultSkin(stand.getId());
		if (skin != null) {
			skin.getStandIcon().render(graphics.pose(), x, y);
		}
	}
}
