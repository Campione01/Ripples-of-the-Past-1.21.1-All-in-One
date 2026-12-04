package rotp.core.resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The core's Traditional Chinese text has every key its Simplified Chinese and English text has, so that no zh_tw screen
 * falls back to English. The lang files of the mod's namespaces count together (a key is global in the game), and each
 * Stand skin's own lang folder counts by itself. The sources are read from {@code rotp.lang.root} (the project directory by
 * default), so that a mutant copy can be checked.
 */
public final class ZhTwLangParitySmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.lang.root", "."));
	private static final Path ASSETS = ROOT.resolve("src/main/resources/assets");
	private static final List<String> NAMESPACES = List.of("jojo_ripples", "technical", "jojo_rotp_clothes");

	private ZhTwLangParitySmokeTest() {}

	public static void main(String[] args) throws IOException {
		List<String> problems = new ArrayList<>();
		List<List<Path>> groups = new ArrayList<>();
		groups.add(NAMESPACES.stream().map(namespace -> ASSETS.resolve(namespace).resolve("lang")).toList());
		Path skins = ASSETS.resolve("jojo_ripples/stand_skins");
		if (Files.isDirectory(skins)) {
			try (Stream<Path> walk = Files.walk(skins)) {
				walk.filter(path -> path.getFileName().toString().equals("lang") && Files.isDirectory(path)).forEach(path -> groups.add(List.of(path)));
			}
		}
		int keys = 0;
		for (List<Path> group : groups) {
			Map<String, String> english = merged(group, "en_us");
			Map<String, String> simplified = merged(group, "zh_cn");
			Map<String, String> traditional = merged(group, "zh_tw");
			if (traditional.isEmpty() && english.isEmpty() && simplified.isEmpty()) {
				continue;
			}
			for (Map<String, String> other : List.of(simplified, english)) {
				for (String key : other.keySet()) {
					String own = traditional.get(key);
					if (own == null) {
						problems.add(group.getFirst() + ": zh_tw lacks " + key);
					}
					else if (own.isBlank() && !other.get(key).isBlank()) {
						problems.add(group.getFirst() + ": zh_tw has an empty " + key);
					}
					keys++;
				}
			}
		}
		check(keys > 5000, "the lang files are read: " + keys + " keys compared");
		// settings that said nothing of what they do, and the give messages that read badly in zh_cn
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			Map<String, String> lang = merged(List.of(ASSETS.resolve("jojo_ripples/lang")), locale);
			for (String setting : List.of("soulAscension", "endermenBeyondTimeSpace", "powerAbilityGuards")) {
				String text = lang.get("jojo.config." + setting + ".tooltip");
				check(text != null && text.strip().length() > 20, locale + " explains " + setting + ": \"" + text + "\"");
			}
		}
		Map<String, String> simplified = merged(List.of(ASSETS.resolve("jojo_ripples/lang")), "zh_cn");
		for (String key : List.of("rotp.commands.stand.give.success.single", "rotp.commands.non_stand.give.success.single")) {
			check("已将 %s 给予 %s".equals(simplified.get(key)), "zh_cn " + key + " reads: " + simplified.get(key));
		}
		for (String key : List.of("rotp.commands.stand.give.success.multiple", "rotp.commands.non_stand.give.success.multiple")) {
			check("已将 %s 给予 %s 名玩家".equals(simplified.get(key)), "zh_cn " + key + " reads: " + simplified.get(key));
		}
		check(problems.isEmpty(), problems.size() + " keys are missing from zh_tw: " + problems.subList(0, Math.min(problems.size(), 20)));
		System.out.println("ZhTwLangParitySmokeTest passed");
	}

	private static Map<String, String> merged(List<Path> directories, String locale) throws IOException {
		Map<String, String> keys = new LinkedHashMap<>();
		for (Path directory : directories) {
			Path file = directory.resolve(locale + ".json");
			if (Files.exists(file)) {
				String text = Files.readString(file);
				if (text.startsWith("\uFEFF")) {
					text = text.substring(1);
				}
				JsonObject json = JsonParser.parseString(text).getAsJsonObject();
				for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
					keys.put(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : "");
				}
			}
		}
		return keys;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
