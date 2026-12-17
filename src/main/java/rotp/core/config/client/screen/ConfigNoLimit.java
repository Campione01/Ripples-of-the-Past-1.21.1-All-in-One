package rotp.core.config.client.screen;

import com.google.gson.JsonElement;

import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.client.ConfigWidgetRules;

/**
 * A number no player would set: from a hundred million up, a setting's maximum is there only so that a sum or a
 * conversion cannot overflow (Integer.MAX_VALUE / 2, / 20), and a value that large reads "No limit" rather than its
 * digits (Cream's void ball lasted 107374182.35 s by default). The line is ConfigWidgetRules.noLimitValue, the one rule
 * the range line and the number boxes go by too. No client classes, so a smoke test can load it.
 */
final class ConfigNoLimit {
	static final String TEXT = "jojo_ripples.config.screen.no_limit";

	private ConfigNoLimit() {}

	/** Whether a value reads "No limit": a number of a setting with no upper limit, that large itself. */
	static boolean reads(ConfigEntry entry, JsonElement value) {
		return (entry.kind() == Kind.INTEGER || entry.kind() == Kind.DECIMAL) && value != null
				&& ConfigWidgetRules.noLimitValue(entry, value);
	}
}
