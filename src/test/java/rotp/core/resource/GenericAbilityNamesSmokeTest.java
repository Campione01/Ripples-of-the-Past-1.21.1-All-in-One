package rotp.core.resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * H1-D31: a key every Stand shares (jojo_ripples.ability.time_stop, a skill's name) carries no Stand's name: zh_cn named it
 * 『白金之星.世界』, which showed on the training row of every user of Time Stop. A Chinese text names a Stand only where
 * its key, or its English text, names that Stand too. The sources are read from {@code rotp.generic.names.root}
 * (the project directory by default), so that a mutant copy can be checked.
 */
public final class GenericAbilityNamesSmokeTest {
	private static final Path LANG = Path.of(System.getProperty("rotp.generic.names.root", ".")).resolve("src/main/resources/assets/jojo_ripples/lang");
	private static final Pattern STAND_KEY = Pattern.compile("stand\\.jojo_ripples\\.([a-z0-9_]+)");

	private GenericAbilityNamesSmokeTest() {}

	public static void main(String[] args) throws IOException {
		Map<String, String> english = read("en_us");
		List<String> stands = new ArrayList<>();
		for (String key : english.keySet()) {
			Matcher match = STAND_KEY.matcher(key);
			if (match.matches()) {
				stands.add(match.group(1));
			}
		}
		check(stands.size() >= 9, "the Stands are read: " + stands);
		List<String> problems = new ArrayList<>();
		int texts = 0;
		for (String locale : List.of("zh_cn", "zh_tw")) {
			Map<String, String> lang = read(locale);
			for (Map.Entry<String, String> entry : lang.entrySet()) {
				String key = entry.getKey();
				boolean name = key.startsWith("jojo_ripples.ability.")
						|| key.startsWith("jojo_ripples.skill.") && !key.endsWith(".desc") && !key.endsWith(".controls");
				if (!name) {
					continue;
				}
				texts++;
				for (String stand : stands) {
					String own = lang.get("stand.jojo_ripples." + stand);
					String englishStand = english.get("stand.jojo_ripples." + stand);
					if (own == null || englishStand == null) {
						continue;
					}
					String standName = strip(own);
					String englishName = strip(englishStand);
					if (standName.length() < 2 || !entry.getValue().contains(standName) || key.replace("_", "").contains(stand.replace("_", ""))
							|| english.getOrDefault(key, "").toLowerCase().contains(englishName.toLowerCase())) {
						continue;
					}
					problems.add(locale + " " + key + " = " + entry.getValue() + " names " + standName + ", but its English text does not");
				}
			}
		}
		check(texts > 500, "the names are read: " + texts);
		check(problems.isEmpty(), "a shared ability or skill names a Stand: " + problems);
		check("时间停止（%s 秒）".equals(read("zh_cn").get("jojo_ripples.ability.time_stop")), "zh_cn names Time Stop plainly");
		check(read("zh_tw").get("jojo_ripples.ability.star_platinum_time_stop").contains("白金之星"), "Star Platinum's own Time Stop keeps its name");
		System.out.println("GenericAbilityNamesSmokeTest passed");
	}

	private static String strip(String text) {
		return text.replaceAll("^[『」「』 ]+|[『」「』 ]+$", "");
	}

	private static Map<String, String> read(String locale) throws IOException {
		String text = Files.readString(LANG.resolve(locale + ".json"));
		JsonObject json = JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text).getAsJsonObject();
		Map<String, String> keys = new LinkedHashMap<>();
		json.entrySet().forEach(entry -> keys.put(entry.getKey(), entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : ""));
		return keys;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
