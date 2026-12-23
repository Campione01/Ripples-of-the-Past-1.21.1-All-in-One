package rotp.core.resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Six kinds of explaining texts of ours are gone by the owner's word (2026-12-23) and stay out of every language and skin:
 * a setting's hover text, a skill's numbers, a HUD element's hint, a key binding's description (the official mod's own seven
 * stay), an effect's description, and the rule window of a screen. The sources are read from {@code rotp.lang.root} (the
 * project directory by default), so that a mutant copy can be checked.
 */
public final class ConfigHoverLayoutSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.lang.root", "."));
	private static final Path ASSETS = ROOT.resolve("src/main/resources/assets");
	private static final Pattern KINDS = Pattern.compile("\\.hover$|\\.tip$|\\.(skill|ability|action)\\..+\\.stats$"
			+ "|\\.hud_layout\\.element\\..+\\.hint$|^effect\\..+\\.description$|(^|\\.)key\\..+\\.desc$");
	private static final Set<String> OFFICIAL_KEY_DESCRIPTIONS = Set.of("ability_hotbar", "disable_hotbars", "jojo_menu",
			"non_stand_mode", "stand_mode", "toggle_stand", "use_special_ability");
	private static final Set<String> WINDOWS = Set.of("jojo_ripples.stand_skills.stats_hint",
			"jojo_ripples.stand_skills.train.creative_only", "jojo_ripples.stand_toggles.pin_hint",
			"jojo_ripples.config.screen.search.mod_hint", "jojo_ripples.hud_layout.search.mod_hint", "jojo_ripples.hud_layout.all.hint",
			"jojo_ripples.choose_lifeform.search_tip", "jojo_ripples.birth_orders.variant_hint");

	private ConfigHoverLayoutSmokeTest() {}

	public static void main(String[] args) throws IOException {
		List<Path> files;
		try (Stream<Path> found = Files.walk(ASSETS)) {
			files = found.filter(path -> path.getFileName().toString().endsWith(".json")
					&& path.getParent().getFileName().toString().equals("lang")).sorted().toList();
		}
		check(files.contains(ASSETS.resolve("jojo_ripples/lang/en_us.json")) && files.stream().anyMatch(path -> path.toString().contains("stand_skins")),
				"the language files of the core and of its skins are found: " + files.size());
		List<String> problems = new ArrayList<>();
		for (Path file : files) {
			for (String key : read(file).keySet()) {
				if (WINDOWS.contains(key) || KINDS.matcher(key).find() && !isOfficial(key)) {
					problems.add(ASSETS.relativize(file) + " " + key);
				}
			}
		}
		for (String problem : problems) {
			System.err.println("a kind of text that was ordered away: " + problem);
		}
		check(problems.isEmpty(), problems.size() + " texts of a kind that was ordered away, for example " + problems.subList(0, Math.min(problems.size(), 5)));
		Map<String, String> english = read(ASSETS.resolve("jojo_ripples/lang/en_us.json"));
		for (String key : OFFICIAL_KEY_DESCRIPTIONS) {
			check(!english.getOrDefault("jojo_ripples.key." + key + ".desc", "").isBlank(), "the official description of " + key + " stays");
		}
		System.out.println("ConfigHoverLayoutSmokeTest passed: none of the six kinds in " + files.size() + " language files");
	}

	private static boolean isOfficial(String key) {
		String prefix = "jojo_ripples.key.";
		return key.startsWith(prefix) && OFFICIAL_KEY_DESCRIPTIONS.contains(key.substring(prefix.length(), key.length() - ".desc".length()));
	}

	private static Map<String, String> read(Path file) throws IOException {
		Map<String, String> keys = new LinkedHashMap<>();
		String text = Files.readString(file);
		if (text.startsWith("\uFEFF")) {
			text = text.substring(1);
		}
		for (Map.Entry<String, JsonElement> entry : JsonParser.parseString(text).getAsJsonObject().entrySet()) {
			keys.put(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : "");
		}
		return keys;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
