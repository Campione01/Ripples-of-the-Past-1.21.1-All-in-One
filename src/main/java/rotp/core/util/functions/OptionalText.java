package rotp.core.util.functions;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Small print that is there only while the language files have words for it: hovers, second lines, descriptions. A text
 * that leaves the language files leaves the screen, and neither its key nor a gap stays in its place. Goes by the
 * language of the side that asks.
 */
public final class OptionalText {
	private OptionalText() {}

	/** Whether the line is more than a key that has neither an entry nor a fallback. A blank line is known. */
	public static boolean known(Component line) {
		return !(line.getContents() instanceof TranslatableContents text)
				|| text.getFallback() != null || Language.getInstance().has(text.getKey());
	}

	/** Whether the line has words: not null, not blank and {@link #known}. */
	public static boolean says(@Nullable Component line) {
		return line != null && known(line) && !line.getString().isBlank();
	}

	/** Adds the line when it has words. */
	public static void add(List<Component> lines, @Nullable Component line) {
		if (says(line)) {
			lines.add(line);
		}
	}
}
