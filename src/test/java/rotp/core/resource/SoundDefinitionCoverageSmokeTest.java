package rotp.core.resource;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.core.JojoMod;
import rotp.core.util.sound.SoundDefinitionCoverage;

import net.minecraft.resources.ResourceLocation;

/**
 * Every sound event the core registers has a sounds.json entry, so the client logs no "Missing sound for event" for
 * jojo_ripples at load, and every jojo_ripples file an entry names exists. The resources root can be given with
 * -Drotp.resourcesRoot (a mutant run points it at a changed copy). Vanilla events an entry plays are not checked here:
 * their registry needs the game; SoundDefinitionGameTests checks them.
 */
public final class SoundDefinitionCoverageSmokeTest {
	private SoundDefinitionCoverageSmokeTest() {}

	public static void main(String[] args) {
		checkTheCheck();
		Path resources = Path.of(System.getProperty("rotp.resourcesRoot",
				Path.of(System.getProperty("user.dir")).resolve("src/main/resources").toString()));
		Path assets = resources.resolve("assets").resolve(JojoMod.MOD_ID);
		JsonObject sounds = read(assets.resolve("sounds.json"));
		List<ResourceLocation> registered = registeredInSource(Path.of(System.getProperty("user.dir")).resolve("src/main/java"));
		check(registered.size() > 300, "the core's sound events were not all found: " + registered.size());
		List<String> problems = SoundDefinitionCoverage.problems(JojoMod.MOD_ID, registered, sounds,
				sound -> Files.isRegularFile(assets.resolve("sounds").resolve(sound.getPath() + ".ogg")),
				event -> !JojoMod.MOD_ID.equals(event.getNamespace()));
		check(problems.isEmpty(), problems.size() + " sound definition problems: " + problems);
		System.out.println("SoundDefinitionCoverageSmokeTest: " + registered.size() + " events covered");
	}

	// the check itself, on a made-up file: each kind of problem is found, and a resource pack's empty entry is fine
	private static void checkTheCheck() {
		JsonObject sounds = JsonParser.parseString("""
				{"plays_a_file": {"sounds": ["jojo_ripples:here"]},
				 "pack_brings_it": {"sounds": []},
				 "names_a_missing_file": {"sounds": [{"name": "jojo_ripples:gone", "stream": true}]},
				 "plays_vanilla": {"sounds": [{"name": "minecraft:block.anvil.land", "type": "event"}]},
				 "plays_its_neighbour": {"sounds": [{"name": "jojo_ripples:plays_a_file", "type": "event"}]},
				 "plays_an_unknown_event": {"sounds": [{"name": "jojo_ripples:nowhere", "type": "event"}]}}
				""").getAsJsonObject();
		List<ResourceLocation> registered = List.of(JojoMod.resLoc("plays_a_file"), JojoMod.resLoc("pack_brings_it"),
				JojoMod.resLoc("never_defined"), ResourceLocation.fromNamespaceAndPath("rotp_test", "not_ours"));
		List<String> problems = SoundDefinitionCoverage.problems(JojoMod.MOD_ID, registered, sounds,
				sound -> sound.getPath().equals("here"), event -> !JojoMod.MOD_ID.equals(event.getNamespace()));
		check(problems.size() == 3, "the check finds 3 problems in the made-up file, not " + problems);
		check(problems.stream().anyMatch(p -> p.contains("jojo_ripples:never_defined has no sounds.json entry")),
				"a registered event with no entry is a problem: " + problems);
		check(problems.stream().anyMatch(p -> p.contains("names_a_missing_file names a missing file sounds/gone.ogg")),
				"a missing file is a problem: " + problems);
		check(problems.stream().anyMatch(p -> p.contains("plays the unknown event jojo_ripples:nowhere")),
				"an event entry naming no event is a problem: " + problems);
	}

	/**
	 * The events ModSoundEvents registers, read from its source: its holders bind to the game's registries, which need
	 * the game (SoundDefinitionGameTests asks the real registry). Every register("x") and every OstSoundList, with the
	 * postfixes OstSoundList gives.
	 */
	private static List<ResourceLocation> registeredInSource(Path java) {
		String events = text(java.resolve("rotp/core/init/ModSoundEvents.java"));
		String ostList = text(java.resolve("rotp/core/util/sound/OstSoundList.java"));
		Matcher postfixBlock = Pattern.compile("POSTFIXES = \\{([^}]*)\\}").matcher(ostList);
		check(postfixBlock.find(), "OstSoundList's postfixes were not found");
		List<String> postfixes = new ArrayList<>();
		Matcher postfix = Pattern.compile("\"([a-z0-9_]+)\"").matcher(postfixBlock.group(1));
		while (postfix.find()) {
			postfixes.add(postfix.group(1));
		}
		postfixes.add("_cassette");
		List<ResourceLocation> registered = new ArrayList<>();
		Matcher register = Pattern.compile("register\\(\"([a-z0-9_./]+)\"").matcher(events);
		while (register.find()) {
			registered.add(JojoMod.resLoc(register.group(1)));
		}
		Matcher ost = Pattern.compile("new OstSoundList\\(JojoMod\\.resLoc\\(\"([a-z0-9_]+)\"\\)").matcher(events);
		int ostLists = 0;
		while (ost.find()) {
			ostLists++;
			for (String end : postfixes) {
				registered.add(JojoMod.resLoc(ost.group(1) + end));
			}
		}
		// a holder registered some other way (a name built in code) would be missed: the counts tell
		long declared = Pattern.compile("DeferredHolder<SoundEvent, SoundEvent> [A-Z0-9_]+ = (SOUNDS\\.)?register\\(")
				.matcher(events).results().count();
		check(registered.size() - ostLists * postfixes.size() == declared,
				"every holder ModSoundEvents registers is read: " + declared + " registered, "
						+ (registered.size() - ostLists * postfixes.size()) + " read");
		return registered;
	}

	private static String text(Path path) {
		try {
			return Files.readString(path, StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new AssertionError("could not read " + path, e);
		}
	}

	private static JsonObject read(Path path) {
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException e) {
			throw new AssertionError("could not read " + path, e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
