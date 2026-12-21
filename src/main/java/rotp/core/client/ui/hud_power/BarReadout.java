package rotp.core.client.ui.hud_power;

import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.HudBarNumbers;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The number beside a HUD bar: "cur/max", the value in its state's tone and "/max" in muted grey, in the vanilla font
 * with its shadow and no box; "INF" in resolve mode. It stands {@link #GAP} right of the bar, level with its top.
 */
public final class BarReadout {
	public enum Visibility { ON_CHANGE, ALWAYS, OFF }
	public enum Tone { NORMAL, REGEN, LOW, EMPTY, LOCKED, INFINITE }

	public static final int GAP = 4;
	public static final int ROW = 0;
	/** Under ON_CHANGE a full, still bar keeps its number this long, then fades out in three steps. */
	public static final int HOLD_TICKS = 60;
	public static final int FADE_STEP_TICKS = 5;
	public static final int REGEN_STAMINA = 0x8FF596;
	public static final int REGEN_SPIN = 0xFFE46B;
	static final int NORMAL_VALUE = 0xE8ECF0;
	static final int DENOMINATOR = 0x8E96A4;
	static final int LOW_VALUE = 0xFF6666;
	static final int LOW_DENOMINATOR = 0xC28E94;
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

	/** The number's opacity, 0..255: 0 draws nothing. */
	public static int alpha(Visibility visibility, boolean full, int stillTicks) {
		return switch (visibility) {
			case OFF -> 0;
			case ALWAYS -> 255;
			case ON_CHANGE -> {
				if (!full || stillTicks < HOLD_TICKS) {
					yield 255;
				}
				int step = (stillTicks - HOLD_TICKS) / FADE_STEP_TICKS;
				yield step == 0 ? 0xAA : step == 1 ? 0x55 : 0;
			}
		};
	}

	/** The state the number shows, the first that holds: resolve, locked, empty, low or draining, rising, normal. */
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

	public static int valueColor(Tone tone, int regenRgb) {
		return switch (tone) {
			case NORMAL -> NORMAL_VALUE;
			case REGEN -> regenRgb;
			case LOW -> LOW_VALUE;
			case EMPTY -> EMPTY_VALUE;
			case LOCKED -> LOCKED_VALUE;
			case INFINITE -> INFINITE_VALUE;
		};
	}

	public static int denominatorColor(Tone tone) {
		return switch (tone) {
			case LOW -> LOW_DENOMINATOR;
			case EMPTY -> EMPTY_DENOMINATOR;
			case LOCKED -> LOCKED_DENOMINATOR;
			default -> DENOMINATOR;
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

	/** Draws the number with its left end at {@code x}, top at {@code y}. */
	public static void render(GuiGraphics guiGraphics, Font font, int x, int y, Tone tone, float value, float max,
			int regenRgb, int alpha) {
		if (alpha <= 0) {
			return;
		}
		float opacity = alpha / 255.0F;
		if (tone == Tone.INFINITE) {
			guiGraphics.drawString(font, infinite(), x, y, ARGB.color(opacity, INFINITE_VALUE), true);
			return;
		}
		String number = value(value);
		guiGraphics.drawString(font, number, x, y, ARGB.color(opacity, valueColor(tone, regenRgb)), true);
		guiGraphics.drawString(font, denominator(max), x + font.width(number), y,
				ARGB.color(opacity, denominatorColor(tone)), true);
	}
}
