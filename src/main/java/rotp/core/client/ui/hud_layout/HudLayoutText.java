package rotp.core.client.ui.hud_layout;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** What the settings list and the layout editor call an element. */
public final class HudLayoutText {
	private HudLayoutText() {}

	/** Its name; an add-on's element that has none yet reads as its id's path. */
	public static Component name(HudSpec spec) {
		return Component.translatableWithFallback(spec.nameKey(), fallbackName(spec.id()));
	}

	/** Its one line of help (when it shows), or null. */
	@Nullable
	public static Component hint(HudSpec spec) {
		String key = spec.hintKey();
		return key != null && Language.getInstance().has(key) ? Component.translatable(key) : null;
	}

	/** {@code rotp_spin:rotp_spin_energy} reads Rotp spin energy. */
	public static String fallbackName(String id) {
		String path = id.substring(id.indexOf(':') + 1);
		int cut = Math.max(path.lastIndexOf('/'), path.lastIndexOf('.'));
		String leaf = path.substring(cut + 1).replace('_', ' ').replace('-', ' ').trim();
		if (leaf.isEmpty()) {
			return id;
		}
		return leaf.substring(0, 1).toUpperCase(Locale.ROOT) + leaf.substring(1);
	}

	/** The scale as drawn, {@code steps} / G, in whole percent: 7/6 reads 117. */
	public static int percent(int steps, int guiScale) {
		return Math.round(steps * 100F / Math.max(1, guiScale));
	}
}
