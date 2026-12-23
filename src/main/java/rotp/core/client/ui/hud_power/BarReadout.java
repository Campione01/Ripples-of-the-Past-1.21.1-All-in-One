package rotp.core.client.ui.hud_power;

import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import rotp.core.client.ui.UiLook;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.HudBarNumbers;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;

/**
 * The number beside a HUD bar: "cur/max", the value in its state's tone and "/max" in grey, in the vanilla font with a
 * shadow and no box; "INF" in resolve mode. In the R775 look the value is white, and red while a quarter or less is left;
 * where an add-on shows a number in the classic look too, it keeps the tones that also follow what the value does.
 */
public final class BarReadout {
	public enum Visibility { ON_CHANGE, ALWAYS, OFF }
	public enum Tone { NORMAL, REGEN, LOW, EMPTY, LOCKED, INFINITE }

	/** Between a bar's name and its number, where the two stand on one line. */
	public static final int GAP = 4;
	/** Under ON_CHANGE a bar at rest keeps its number this long, then fades out in three steps. */
	public static final int HOLD_TICKS = 60;
	public static final int FADE_STEP_TICKS = 5;
	public static final int REGEN_STAMINA = 0x8FF596;
	public static final int REGEN_SPIN = 0xFFE46B;
	static final int NORMAL_VALUE = 0xFFFFFF;
	static final int DENOMINATOR = 0xD0D4DC;
	/** ARGB, under the R775 look's numbers: the font's own shadow is too light for grey and gold on sand and a bright sky. */
	static final int SHADOW = 0xF214161E;
	/** The font's own distance from a shadow to its letters. */
	private static final float OVER_SHADOW = 0.03F;
	static final int CLASSIC_VALUE = 0xE8ECF0;
	static final int CLASSIC_DENOMINATOR = 0x8E96A4;
	static final int LOW_VALUE = 0xFF6666;
	static final int CLASSIC_LOW_DENOMINATOR = 0xC28E94;
	static final int EMPTY_VALUE = 0xB0BACB;
	static final int EMPTY_DENOMINATOR = 0x7D889C;
	static final int LOCKED_VALUE = 0x8D96AB;
	static final int LOCKED_DENOMINATOR = 0x636B7D;
	static final int INFINITE_VALUE = 0xDFC068;
	private static final String INFINITE_KEY = "ripples_hud.bar_readout.infinite";

	private BarReadout() {}

	/** The player's choice for the numbers beside the bars ({@code ClientModSettings.hudBarNumbers}). */
	public static Visibility visibility() {
		ClientModSettings settings = ClientModSettings.getInstance();
		return settings != null ? visibility(ClientModSettings.getSettingsReadOnly().hudBarNumbers) : Visibility.ON_CHANGE;
	}

	public static Visibility visibility(@Nullable HudBarNumbers numbers) {
		if (numbers == null) {
			return Visibility.ON_CHANGE;
		}
		return switch (numbers) {
			case ON_CHANGE -> Visibility.ON_CHANGE;
			case ALWAYS -> Visibility.ALWAYS;
			case OFF -> Visibility.OFF;
		};
	}

	/**
	 * The number's opacity, 0..255: 0 draws nothing.
	 *
	 * @param atRest     whether the number may go once it is still: a bar that fills by itself rests when it is full
	 * @param stillTicks how long the value has been the same ({@link BarMotion#stillTicks})
	 */
	public static int alpha(Visibility visibility, boolean atRest, int stillTicks) {
		return switch (visibility) {
			case OFF -> 0;
			case ALWAYS -> 255;
			case ON_CHANGE -> {
				if (!atRest || stillTicks < HOLD_TICKS) {
					yield 255;
				}
				int step = (stillTicks - HOLD_TICKS) / FADE_STEP_TICKS;
				yield step == 0 ? 0xAA : step == 1 ? 0x55 : 0;
			}
		};
	}

	/** The state the number shows in the R775 look, the first that holds: resolve, locked, low (nothing left too), normal. */
	public static Tone tone(boolean infinite, boolean locked, float value, float max) {
		if (infinite) {
			return Tone.INFINITE;
		}
		if (locked) {
			return Tone.LOCKED;
		}
		return value <= max * BarLook.LOW_SHARE ? Tone.LOW : Tone.NORMAL;
	}

	/** The one it shows in the classic look: resolve, locked, empty, low or draining, rising, normal. */
	public static Tone tone(boolean infinite, boolean locked, float value, boolean low, boolean draining, boolean rising) {
		if (infinite) {
			return Tone.INFINITE;
		}
		if (locked) {
			return Tone.LOCKED;
		}
		if (value <= 0) {
			return Tone.EMPTY;
		}
		if (low || draining) {
			return Tone.LOW;
		}
		return rising ? Tone.REGEN : Tone.NORMAL;
	}

	/**
	 * The one of a number that shows in both looks and that nothing locks, in the look of now: in the classic one it reads
	 * low under {@code classicLowShare} of {@code max} and follows what {@code motion} saw.
	 */
	public static Tone tone(float value, float max, float classicLowShare, BarMotion motion) {
		return UiLook.classic()
				? tone(false, false, value, value < classicLowShare * max, motion.draining(), motion.rising())
				: tone(false, false, value, max);
	}

	static int valueColor(Tone tone, int regenRgb, boolean classic) {
		return switch (tone) {
			case NORMAL -> classic ? CLASSIC_VALUE : NORMAL_VALUE;
			case REGEN -> regenRgb;
			case LOW -> LOW_VALUE;
			case EMPTY -> EMPTY_VALUE;
			case LOCKED -> LOCKED_VALUE;
			case INFINITE -> INFINITE_VALUE;
		};
	}

	static int denominatorColor(Tone tone, boolean classic) {
		return switch (tone) {
			case LOW -> classic ? CLASSIC_LOW_DENOMINATOR : DENOMINATOR;
			case EMPTY -> EMPTY_DENOMINATOR;
			case LOCKED -> LOCKED_DENOMINATOR;
			default -> classic ? CLASSIC_DENOMINATOR : DENOMINATOR;
		};
	}

	/** Whole units, as the bar's tooltip counts them. */
	public static String value(float value) {
		return String.valueOf((int) value);
	}

	public static String denominator(float max) {
		return "/" + (int) max;
	}

	/** The widest the number gets for this maximum, so what packs beside it never moves as the digits change. */
	public static int width(Font font, float max) {
		return Math.max(numberWidth(font::width, max), font.width(infinite()));
	}

	/** Every digit as wide as the font's widest: a resource pack's font need not draw them all alike. */
	static int numberWidth(ToIntFunction<String> width, float max) {
		int widest = 0;
		for (char digit = '0'; digit <= '9'; digit++) {
			widest = Math.max(widest, width.applyAsInt(String.valueOf(digit)));
		}
		return 2 * String.valueOf((int) max).length() * widest + width.applyAsInt("/");
	}

	public static Component infinite() {
		return Component.translatableWithFallback(INFINITE_KEY, "INF");
	}

	/** Draws the number with its left end at {@code x}, top at {@code y}; {@code alpha}: 0..255. */
	public static void render(GuiGraphics guiGraphics, Font font, int x, int y, Tone tone, float value, float max, int alpha) {
		render(guiGraphics, font, x, y, tone, value, max, REGEN_STAMINA, alpha);
	}

	/** The same with the colour of a rising value ({@link Tone#REGEN}), which only the classic look shows. */
	public static void render(GuiGraphics guiGraphics, Font font, int x, int y, Tone tone, float value, float max,
			int regenRgb, int alpha) {
		if (alpha <= 0) {
			return;
		}
		float opacity = alpha / 255.0F;
		boolean classic = UiLook.classic();
		if (tone == Tone.INFINITE) {
			draw(guiGraphics, font, infinite(), x, y, INFINITE_VALUE, opacity, classic);
			return;
		}
		String number = value(value);
		draw(guiGraphics, font, Component.literal(number), x, y, valueColor(tone, regenRgb, classic), opacity, classic);
		draw(guiGraphics, font, Component.literal(denominator(max)), x + font.width(number), y,
				denominatorColor(tone, classic), opacity, classic);
	}

	private static void draw(GuiGraphics guiGraphics, Font font, Component text, int x, int y, int rgb, float opacity,
			boolean classic) {
		if (classic) {
			guiGraphics.drawString(font, text, x, y, ARGB.color(opacity, rgb), true);
			return;
		}
		// the font darkens a shadow to a quarter of the colour it is given
		Font.StringRenderOutput shadow = font.new StringRenderOutput(guiGraphics.bufferSource(), x, y,
				ARGB.color(opacity * (SHADOW >>> 24) / 255.0F, (SHADOW & 0xFFFFFF) * 4), true,
				guiGraphics.pose().last().pose(), Font.DisplayMode.NORMAL, LightTexture.FULL_BRIGHT);
		text.getVisualOrderText().accept(shadow);
		shadow.finish(0, x);
		guiGraphics.pose().pushPose();
		guiGraphics.pose().translate(0, 0, OVER_SHADOW);
		guiGraphics.drawString(font, text, x, y, ARGB.color(opacity, rgb), false);
		guiGraphics.pose().popPose();
	}
}
