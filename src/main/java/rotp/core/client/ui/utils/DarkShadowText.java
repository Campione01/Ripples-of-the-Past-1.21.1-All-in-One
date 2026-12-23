package rotp.core.client.ui.utils;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FastColor.ARGB32;

/**
 * The R775 look's numbers over the bare world: the game's own font with a darker shadow than it gives, by which grey, gold and
 * white are read on snow, on sand and on a bright sky. Client side.
 */
public final class DarkShadowText {
	/** ARGB, the shadow under letters at full opacity. */
	public static final int SHADOW = 0xF214161E;
	/** The font's own distance from a shadow to its letters. */
	private static final float OVER_SHADOW = 0.03F;

	private DarkShadowText() {}

	/** Its left end at {@code x}, its top at {@code y}; {@code argb}: the letters; {@code opacity}: 0 to 1, theirs and the shadow's. */
	public static void draw(GuiGraphics guiGraphics, Font font, Component text, int x, int y, int argb, float opacity) {
		// the font darkens a shadow to a quarter of the colour it is given
		Font.StringRenderOutput shadow = font.new StringRenderOutput(guiGraphics.bufferSource(), x, y,
				ARGB32.color(Math.round(ARGB32.alpha(SHADOW) * opacity), (SHADOW & 0xFFFFFF) * 4), true,
				guiGraphics.pose().last().pose(), Font.DisplayMode.NORMAL, LightTexture.FULL_BRIGHT);
		text.getVisualOrderText().accept(shadow);
		shadow.finish(0, x);
		guiGraphics.pose().pushPose();
		guiGraphics.pose().translate(0, 0, OVER_SHADOW);
		guiGraphics.drawString(font, text, x, y, ARGB32.color(Math.round(ARGB32.alpha(argb) * opacity), argb), false);
		guiGraphics.pose().popPose();
	}
}
