package rotp.core.client.ui.hud_misc;

import java.util.ArrayList;
import java.util.List;

/**
 * Where and when the HUD draws a user's oxygen reserve (StandOxygenTank): a row of ten bubbles right above the vanilla air
 * bubbles (the right column's next row, so vehicle hearts push it up as they push the air), counted and burst as vanilla
 * counts its own, while a reserve is active and its user is under water, short of air, or the reserve is not full. The
 * bubbles are the vanilla bubble with its light and shade kept, in the reserve's colour; no frame, no text.
 */
public final class StandOxygenTankHudLayout {
	public static final int BUBBLES = 10;
	public static final int SIZE = 9;
	public static final int STEP = 8;
	public static final int ROW_HEIGHT = 10;

	public record Bubble(int x, int y, boolean bursting) {}

	private StandOxygenTankHudLayout() {}

	public static boolean shows(boolean active, boolean eyesInWater, int air, int maxAir, int tank, int maxTank) {
		return active && maxTank > 0 && (eyesInWater || Math.min(air, maxAir) < maxAir || tank < maxTank);
	}

	/** The bubbles of the row at the right column's height {@code rightHeight} (Gui.rightHeight before the row). */
	public static List<Bubble> bubbles(int guiWidth, int guiHeight, int rightHeight, int tank, int maxTank) {
		List<Bubble> bubbles = new ArrayList<>(BUBBLES);
		if (maxTank <= 0) {
			return bubbles;
		}
		int amount = Math.clamp(tank, 0, maxTank);
		int full = (int) Math.ceil((amount - 2) * (double) BUBBLES / maxTank);
		int bursting = (int) Math.ceil(amount * (double) BUBBLES / maxTank) - full;
		int right = guiWidth / 2 + 91;
		int y = guiHeight - rightHeight;
		for (int i = 0; i < full + bursting; i++) {
			bubbles.add(new Bubble(right - i * STEP - SIZE, y, i >= full));
		}
		return bubbles;
	}

	/** A vanilla bubble pixel (ARGB) in the reserve's colour (RGB): its hue becomes the colour's, its lightness, saturation and alpha stay. */
	public static int recolor(int argb, int themeRgb) {
		int alpha = argb >>> 24;
		float[] pixel = hsl((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
		float hue = hsl((themeRgb >> 16) & 0xFF, (themeRgb >> 8) & 0xFF, themeRgb & 0xFF)[0];
		return alpha << 24 | rgb(hue, pixel[1], pixel[2]);
	}

	private static float[] hsl(int r, int g, int b) {
		float rf = r / 255.0F, gf = g / 255.0F, bf = b / 255.0F;
		float max = Math.max(rf, Math.max(gf, bf));
		float min = Math.min(rf, Math.min(gf, bf));
		float l = (max + min) / 2.0F;
		if (max == min) {
			return new float[] { 0.0F, 0.0F, l };
		}
		float d = max - min;
		float s = l > 0.5F ? d / (2.0F - max - min) : d / (max + min);
		float h;
		if (max == rf) {
			h = (gf - bf) / d + (gf < bf ? 6.0F : 0.0F);
		}
		else if (max == gf) {
			h = (bf - rf) / d + 2.0F;
		}
		else {
			h = (rf - gf) / d + 4.0F;
		}
		return new float[] { h / 6.0F, s, l };
	}

	private static int rgb(float h, float s, float l) {
		if (s == 0.0F) {
			int v = Math.round(l * 255.0F);
			return v << 16 | v << 8 | v;
		}
		float q = l < 0.5F ? l * (1.0F + s) : l + s - l * s;
		float p = 2.0F * l - q;
		return channel(p, q, h + 1.0F / 3.0F) << 16 | channel(p, q, h) << 8 | channel(p, q, h - 1.0F / 3.0F);
	}

	private static int channel(float p, float q, float t) {
		if (t < 0.0F) t += 1.0F;
		if (t > 1.0F) t -= 1.0F;
		float v;
		if (t < 1.0F / 6.0F) v = p + (q - p) * 6.0F * t;
		else if (t < 0.5F) v = q;
		else if (t < 2.0F / 3.0F) v = p + (q - p) * (2.0F / 3.0F - t) * 6.0F;
		else v = p;
		return Math.clamp(Math.round(v * 255.0F), 0, 255);
	}
}
