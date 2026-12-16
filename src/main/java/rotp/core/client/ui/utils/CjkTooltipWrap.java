package rotp.core.client.ui.utils;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/**
 * Vanilla's tooltip wrap ({@code Tooltip.splitTooltip}, Font.split at 170) for a text with Chinese, Japanese or Korean in it:
 * the line breaks of {@link CjkText}. Any other text is left to vanilla, so other mods' tooltips stay exactly as they were.
 */
public final class CjkTooltipWrap {
	public static final int WIDTH = 170;

	private CjkTooltipWrap() {}

	/** The lines of a tooltip with CJK in it, or null for any other: vanilla splits that one as ever. */
	@Nullable
	public static List<FormattedCharSequence> lines(Font font, FormattedText message) {
		return hasCjk(message) ? CjkText.split(font, message, WIDTH) : null;
	}

	public static boolean hasCjk(FormattedText text) {
		return text.visit(string -> string.codePoints().anyMatch(CjkTooltipWrap::isCjk) ? FormattedText.STOP_ITERATION : Optional.empty())
				.isPresent();
	}

	// not CjkWrap.isCjk: that one takes the general punctuation (curly quotes, dashes, the ellipsis) that Latin text uses too
	static boolean isCjk(int codePoint) {
		Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
		if (script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA || script == Character.UnicodeScript.KATAKANA
				|| script == Character.UnicodeScript.HANGUL || script == Character.UnicodeScript.BOPOMOFO) {
			return true;
		}
		Character.UnicodeBlock block = Character.UnicodeBlock.of(codePoint);
		return block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION || block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS
				|| block == Character.UnicodeBlock.CJK_COMPATIBILITY_FORMS || block == Character.UnicodeBlock.VERTICAL_FORMS
				|| block == Character.UnicodeBlock.KATAKANA;
	}
}
