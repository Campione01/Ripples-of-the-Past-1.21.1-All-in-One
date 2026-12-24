package rotp.core.config.client.screen;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Bounds;
import rotp.core.config.editor.CoreConfigPresets;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.util.functions.OptionalText;

/** The lines of a setting's tooltip and hover box, and the limits of its value. */
final class ConfigTooltips {
	private static final String TEXT = "jojo_ripples.config.screen.";
	private static final double ABOVE_ZERO_BELOW = 1e-100;

	private ConfigTooltips() {}

	/** The row's small text: what the setting does, in one line; empty for none. */
	static String smallText(ConfigEntry entry) {
		return Language.getInstance().getOrDefault(ConfigWidgetRules.tooltipKey(entry), "");
	}

	/** The tooltip of a row reached with the keyboard: its name, its small text and its state. */
	static List<Component> forEntry(ConfigEntry entry, ConfigStore store) {
		List<Component> lines = new ArrayList<>();
		lines.add(PaperUi.label(entry).copy().withStyle(ChatFormatting.BOLD));
		String description = smallText(entry);
		if (!description.isBlank()) {
			lines.add(Component.literal(description));
		}
		addState(lines, entry, store);
		return lines;
	}

	/** The hover box of a row: only what the row itself cannot show, a name or small text it had to cut and its state. */
	static List<Component> forHover(ConfigEntry entry, ConfigStore store, boolean nameCut, boolean smallTextCut) {
		List<Component> lines = new ArrayList<>();
		if (nameCut) {
			lines.add(PaperUi.label(entry));
		}
		String description = smallText(entry);
		if (smallTextCut && !description.isBlank()) {
			lines.add(Component.literal(description));
		}
		addState(lines, entry, store);
		return lines;
	}

	// the switch a dimmed row waits for, and the restart its mark stands for
	private static void addState(List<Component> lines, ConfigEntry entry, ConfigStore store) {
		String needs = ConfigWidgetRules.enabledBy(entry.key());
		ConfigEntry needed = needs != null ? store.entry(needs) : null;
		if (needed != null && needed.kind() == ConfigEntry.Kind.BOOLEAN && !needed.value().getAsBoolean()) {
			OptionalText.add(lines, Component.translatable(TEXT + "needs", PaperUi.label(needed)));
		}
		switch (entry.restart()) {
			case WORLD -> OptionalText.add(lines, Component.translatable(TEXT + "flag.restart_world"));
			case GAME -> OptionalText.add(lines, Component.translatable(TEXT + "flag.restart_game"));
			case NONE -> {}
		}
	}

	/** The limits of a setting's value, or of a list's items, as its row shows its numbers; null for none. */
	@Nullable
	static Component rangeOf(ConfigEntry entry) {
		// a colour's range is every colour: its default line says which one it starts as
		if (entry.bounds() == null || ConfigWidgetRules.isColor(entry)) {
			return null;
		}
		ConfigEntry.Kind kind = entry.kind() == ConfigEntry.Kind.LIST ? entry.elementKind() : entry.kind();
		if (kind != ConfigEntry.Kind.INTEGER && kind != ConfigEntry.Kind.DECIMAL) {
			return null;
		}
		if (ConfigWidgetRules.isPercent(entry)) {
			return Component.translatable(TEXT + "range", number(entry, kind, entry.bounds().minimum()) + "%",
					number(entry, kind, entry.bounds().maximum()) + "%");
		}
		Bounds bounds = entry.bounds();
		if (bounds.minimum() > 0 && bounds.minimum() < ABOVE_ZERO_BELOW) {
			return Component.translatable(TEXT + "range_above_zero");
		}
		String minimum = number(entry, kind, bounds.minimum());
		if (ConfigWidgetRules.noUpperLimit(entry)) {
			return Component.translatable(TEXT + "range_from", minimum);
		}
		return Component.translatable(TEXT + "range", minimum, number(entry, kind, bounds.maximum()));
	}

	// in the unit the row shows: a time kept in ticks reads in seconds, with the unit's word
	private static String number(ConfigEntry entry, ConfigEntry.Kind kind, double value) {
		com.google.gson.JsonPrimitive raw = new com.google.gson.JsonPrimitive(
				kind == ConfigEntry.Kind.INTEGER ? (Number) (int) value : (Number) value);
		return PaperUi.withUnit(entry, ConfigWidgetRules.fieldNumber(entry, kind, raw));
	}

	static Component presetName(CoreConfigPresets.Preset preset) {
		return Component.translatableWithFallback("jojo_ripples.config.preset." + preset.id(), preset.name());
	}

	/** A preset button's text; {@code named} puts its name first, for the keyboard's tooltip (the button shows it to the mouse). */
	static List<Component> forPreset(CoreConfigPresets.Preset preset, boolean editable, boolean named) {
		List<Component> lines = new ArrayList<>();
		if (named) {
			lines.add(presetName(preset).copy().withStyle(ChatFormatting.BOLD));
		}
		String description = Language.getInstance().getOrDefault("jojo_ripples.config.preset." + preset.id() + ".desc", "");
		if (!description.isBlank()) {
			lines.add(Component.literal(description));
		}
		addReadOnly(lines, editable);
		return lines;
	}

	static List<Component> forPresetDefaults(boolean editable, boolean named) {
		List<Component> lines = new ArrayList<>();
		if (named) {
			lines.add(Component.translatable("jojo_ripples.config.preset.defaults").withStyle(ChatFormatting.BOLD));
		}
		OptionalText.add(lines, Component.translatable("jojo_ripples.config.preset.defaults.desc"));
		addReadOnly(lines, editable);
		return lines;
	}

	private static void addReadOnly(List<Component> lines, boolean editable) {
		if (!editable) {
			OptionalText.add(lines, Component.translatable(TEXT + "preset_read_only"));
		}
	}
}
