package rotp.core.client.ui.utils;

import java.util.Optional;

import rotp.core.client.ui.hamonkit.HamonColors;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Coloured text on paper, such as a Stand's or a skin's name in its skin colour: the colour itself where it reads on the
 * paper, else the same hue darkened until it does (paper draws no text shadows, so a light colour cannot lean on one).
 * No client classes here, so the smoke test can load it.
 */
public final class PaperInk {
	/** WCAG AA for body text: every coloured piece of text on paper reads at least this well. */
	public static final double FLOOR = 4.5;
	/** The JoJo menu window's paper (the skins tab, the Stand info page). */
	public static final int[] WINDOW = {0xEEF0F2};
	/** The opaque paper tooltip, {@code TooltipParams.paperStyle(1)}. */
	public static final int[] TOOLTIP = {0xFFFFFF};
	/** The 75 % paper tooltip, {@code TooltipParams.paperStyle()}: white, and its darkest over black. */
	public static final int[] SHEER_TOOLTIP = {0xFFFFFF, 0xC0C0C0};

	private PaperInk() {}

	/** The colour (0xRRGGBB, any alpha kept) as it is drawn on these papers. */
	public static int ink(int color, int[] papers) {
		return color & 0xFF000000 | HamonColors.reach(color & 0xFFFFFF, papers, FLOOR, true);
	}

	/**
	 * The text as one flat line with the same pieces and styles, each colour as {@link #ink(int, int[])} draws it; a piece
	 * that names no colour keeps the ink it is drawn with.
	 */
	public static MutableComponent ink(Component text, int[] papers) {
		MutableComponent line = Component.empty().withStyle(ink(text.getStyle(), papers));
		text.visit((style, piece) -> {
			line.append(Component.literal(piece).withStyle(ink(style, papers)));
			return Optional.empty();
		}, Style.EMPTY);
		return line;
	}

	private static Style ink(Style style, int[] papers) {
		TextColor color = style.getColor();
		if (color == null) {
			return style;
		}
		int inked = ink(color.getValue(), papers);
		return inked == color.getValue() ? style : style.withColor(inked);
	}
}
