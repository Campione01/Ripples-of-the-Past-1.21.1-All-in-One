package rotp.core.client.ui.hud_power;

import net.minecraft.util.Mth;

/**
 * The sign of the arms' mode (owner, R778 #808 「丙」): the mouse beside the rows the Stand's arms have taken is in the
 * Stand's colour. Its pressed button stays red and its outline black, so a colour too near to either is made paler. Kept free
 * of client classes for the tests.
 */
final class ArmsModeMouse {
	/** Past the left edge of its sprite, where the picture in the text begins (IconSymbols#LMB_CLICK_LARGE). */
	static final int SPRITE_X = -3;
	/** Above the text's line, as IconGlyphInfo centres the picture on it. */
	static final float SPRITE_Y = -4.5F;
	/** How much brighter red may be than green and blue before it hides the red button. */
	private static final float RED_LEAD = 0.25F;
	private static final float RED_TO_WHITE = 0.6F;
	private static final float LEAST_LUMA = 0.45F;

	private ArmsModeMouse() {}

	/** @return the Stand's colour as the mouse shows it, 0xRRGGBB */
	static int tint(int standColor) {
		float r = (standColor >> 16 & 0xFF) / 255.0F;
		float g = (standColor >> 8 & 0xFF) / 255.0F;
		float b = (standColor & 0xFF) / 255.0F;
		float white = r - Math.max(g, b) > RED_LEAD ? RED_TO_WHITE : 0.0F;
		float luma = Mth.lerp(white, 0.2126F * r + 0.7152F * g + 0.0722F * b, 1.0F);
		if (luma < LEAST_LUMA) {
			white += (1.0F - white) * (LEAST_LUMA - luma) / (1.0F - luma);
		}
		return channel(r, white) << 16 | channel(g, white) << 8 | channel(b, white);
	}

	private static int channel(float value, float white) {
		return Math.round(Mth.lerp(white, value, 1.0F) * 255.0F);
	}
}
