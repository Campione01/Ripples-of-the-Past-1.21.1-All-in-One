package rotp.core.config.client.screen;

import com.google.gson.JsonElement;

import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;

/**
 * A number no player would set: from a hundred million up, a setting's maximum is there only so that a sum or a
 * conversion cannot overflow (Integer.MAX_VALUE / 2, / 20), and a value that large reads "No limit" rather than its
 * digits (Cream's void ball lasted 107374182.35 s by default). No client classes, so a smoke test can load it.
 */
final class ConfigNoLimit {
	// the threshold of the range line's ConfigWidgetRules.noUpperLimit; the two rules are one (SHARED-FILES)
	static final double FROM = 1e8;
	static final String TEXT = "jojo_ripples.config.screen.no_limit";

	private ConfigNoLimit() {}

	/** Whether the setting's maximum is none a player would set. */
	static boolean noUpperLimit(ConfigEntry entry) {
		return entry.bounds() != null && entry.bounds().maximum() >= FROM;
	}

	/** Whether a value reads "No limit": a number of a setting with no upper limit, that large itself. */
	static boolean reads(ConfigEntry entry, JsonElement value) {
		return (entry.kind() == Kind.INTEGER || entry.kind() == Kind.DECIMAL) && noUpperLimit(entry) && value != null
				&& value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() && value.getAsDouble() >= FROM;
	}
}
