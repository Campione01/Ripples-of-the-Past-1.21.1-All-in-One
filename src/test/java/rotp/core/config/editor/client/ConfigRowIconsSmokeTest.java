package rotp.core.config.editor.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonPrimitive;

import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Kind;
import rotp.core.config.editor.ConfigEntry.Restart;
import rotp.core.config.editor.ConfigEntry.Side;

/**
 * The official screen's icons before a few rows' names: each on its row of the core's settings as they are built, a client
 * row and a server row alike, its picture in the resources, and both looks asking the one rule for it.
 */
final class ConfigRowIconsSmokeTest {
	// the official screen's rows with an icon, by the leaf of this port's key
	private static final Map<String, String> OFFICIAL = Map.of("abilitySelectionWheel", "ability_selection_wheel",
			"standAimMarker", "stand_aim_marker", "vampireGlowingEyes", "vampire_glowing_eyes",
			"standBreaksBlocks", "stands_break_blocks", "dropStandDisc", "stand_disc", "standStamina", "stand_stamina");
	private static final String PICTURES = "src/main/resources/assets/jojo_ripples/textures/gui/sprites/settings/";

	private ConfigRowIconsSmokeTest() {}

	static void run() {
		List<ConfigEntry> core = new ArrayList<>(CommonConfigEditor.entries());
		core.addAll(ClientConfigEditor.catalog());
		Map<String, List<String>> rows = new TreeMap<>();
		for (ConfigEntry entry : core) {
			String icon = ConfigWidgetRules.iconName(entry);
			if (icon != null) {
				rows.computeIfAbsent(icon, ignored -> new ArrayList<>()).add(entry.side() + " " + entry.key());
				check(icon.equals(OFFICIAL.get(ConfigWidgetRules.leaf(entry.key()))) && ConfigWidgetRules.isShown(entry),
						"the row " + entry.key() + " shows the icon " + icon + ", which is not its own, or is not shown");
			}
		}
		for (String icon : OFFICIAL.values()) {
			List<String> on = rows.getOrDefault(icon, List.of());
			check(on.size() == 1, "the icon " + icon + " is on " + on.size() + " rows, not on its one row: " + on);
			check(Files.isRegularFile(Path.of(PICTURES + icon + ".png")), "the icon " + icon + " has no picture");
		}

		// an add-on's setting of the same name is not the official row
		ConfigEntry addon = new ConfigEntry("rotp_test/Keep Powers After Death.dropStandDisc", "rotp_test/Keep Powers After Death",
				Side.SERVER, Kind.BOOLEAN, null, new JsonPrimitive(false), new JsonPrimitive(false), null, null, List.of(), Restart.NONE,
				false, null);
		check(ConfigWidgetRules.iconName(addon) == null, "an add-on's dropStandDisc takes the core row's icon");

		String classic = read("src/main/java/rotp/core/config/client/screen/ClassicConfigScreen.java");
		String paper = read("src/main/java/rotp/core/config/client/screen/ConfigRowList.java");
		check(classic.contains("String icon = ConfigWidgetRules.iconName(entry);") && !classic.contains("ICONS"),
				"the classic look does not ask the rule for a row's icon");
		check(paper.contains("String iconName = ConfigWidgetRules.iconName(entry);"),
				"the paper look does not ask the rule for a row's icon");
	}

	private static String read(String path) {
		try {
			return Files.readString(Path.of(path));
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
