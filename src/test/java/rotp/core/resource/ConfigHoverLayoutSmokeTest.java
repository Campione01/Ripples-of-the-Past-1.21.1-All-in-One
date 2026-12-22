package rotp.core.resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Every config option that has a detail text ({@code .hover}) in English has one in each locale kept complete, so that none
 * of them keeps the old layout of one long tooltip cut short under the option. The sources are read from
 * {@code rotp.lang.root} (the project directory by default), so that a mutant copy can be checked.
 */
public final class ConfigHoverLayoutSmokeTest {
	private static final Path ROOT = Path.of(System.getProperty("rotp.lang.root", "."));
	private static final Path LANG = ROOT.resolve("src/main/resources/assets/jojo_ripples/lang");
	private static final List<String> LOCALES = List.of("ja_jp", "ko_kr", "fr_fr", "de_de", "es_es", "ru_ru", "uk_ua", "zh_cn", "zh_tw");
	private static final List<String> PREFIXES = List.of("jojo.config.", "jojo_ripples.config.");

	private ConfigHoverLayoutSmokeTest() {}

	public static void main(String[] args) throws IOException {
		Map<String, String> english = read("en_us");
		List<String> hoverKeys = new ArrayList<>();
		for (Map.Entry<String, String> entry : english.entrySet()) {
			String key = entry.getKey();
			if (key.endsWith(".hover") && PREFIXES.stream().anyMatch(key::startsWith) && !entry.getValue().isBlank()) {
				hoverKeys.add(key);
			}
		}
		check(hoverKeys.size() >= 58, "en_us has the config hover texts: " + hoverKeys.size());
		List<String> problems = new ArrayList<>();
		for (String locale : LOCALES) {
			Map<String, String> lang = read(locale);
			for (String key : hoverKeys) {
				String text = lang.get(key);
				if (text == null || text.isBlank()) {
					problems.add(locale + " " + key);
				}
			}
		}
		// es_ve is not kept complete: a hover it lacks shows in English, one it holds empty would show nothing
		Map<String, String> partial = read("es_ve");
		for (String key : hoverKeys) {
			if (partial.containsKey(key) && partial.get(key).isBlank()) {
				problems.add("es_ve " + key);
			}
		}
		for (String problem : problems) {
			System.err.println("empty config hover: " + problem);
		}
		check(problems.isEmpty(), problems.size() + " config hover texts are missing or empty, for example " + problems.subList(0, Math.min(problems.size(), 5)));
		System.out.println("ConfigHoverLayoutSmokeTest passed: " + hoverKeys.size() + " hover texts in " + LOCALES.size() + " locales");
	}

	private static Map<String, String> read(String locale) throws IOException {
		Map<String, String> keys = new LinkedHashMap<>();
		String text = Files.readString(LANG.resolve(locale + ".json"));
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
