package rotp.core.powersystem.standpower.entity;

import net.minecraft.network.chat.Component;

/**
 * The name a summoned Stand entity carries. A Stand's own name is written between 『』 where it is listed; the entity's name
 * is what a death message and a name tag show, and there the brackets are left off.
 */
public final class StandEntityName {
	private static final char OPEN = '\u300E';
	private static final char CLOSE = '\u300F';

	private StandEntityName() {}

	/**
	 * The name without the 『』 that wrap all of it, in the language the text resolves in here; any other name as it is.
	 * On a dedicated server that is the server's language, whose Stand names carry no brackets to begin with.
	 */
	public static Component of(Component standName) {
		String text = standName.getString();
		if (text.length() > 2 && text.charAt(0) == OPEN && text.charAt(text.length() - 1) == CLOSE) {
			String inside = text.substring(1, text.length() - 1);
			if (inside.indexOf(OPEN) < 0 && inside.indexOf(CLOSE) < 0) {
				return Component.literal(inside).withStyle(standName.getStyle());
			}
		}
		return standName;
	}
}
