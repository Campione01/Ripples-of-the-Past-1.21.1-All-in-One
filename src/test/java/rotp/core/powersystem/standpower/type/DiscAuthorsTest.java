package rotp.core.powersystem.standpower.type;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;

public final class DiscAuthorsTest {
	public static void main(String[] args) throws Exception {
		check("pack:a", "A", DiscAuthors.resolve("pack:a", Stream.of(Map.of("standAuthor_pack:a", "A")),
				() -> Optional.of("B")));
		check("pack:b", "B", DiscAuthors.resolve("pack:b", Stream.of(Map.of("standAuthor_pack:a", "A")),
				() -> Optional.of("StandoByte, B")));
		for (String blank : List.of("", "  ", "StandoByte")) {
			check("pack:c", "", DiscAuthors.resolve("pack:c", Stream.empty(), () -> Optional.of(blank)));
		}
		check("pack:d", "", DiscAuthors.resolve("pack:d", Stream.of(Map.of("standAuthor_pack:d", "")),
				() -> Optional.of("B")));
		System.out.println("Disc author override, fallback and suppression passed");
		boolean workspace = args.length == 2;

		var authors = new HashMap<String, String>();
		var properties = new ArrayList<Map<String, Object>>();
		readMod(Path.of("."), "jojo_ripples", authors, properties);
		if (workspace) {
			try (var modules = Files.list(Path.of(args[1], "addons"))) {
				for (Path module : modules.filter(Files::isDirectory).toList()) {
					String line = Files.readAllLines(module.resolve("build.gradle")).stream()
							.filter(l -> l.startsWith("ext.mod_id ")).findFirst().orElseThrow();
					readMod(module, line.split("'")[1], authors, properties);
				}
			}
		}
		var lines = new HashMap<String, Optional<String>>();
		var rows = Files.readAllLines(Path.of(args[0]));
		for (String row : rows.subList(1, rows.size())) {
			String[] fields = row.split("\t", -1);
			String id = fields[1];
			var actual = DiscAuthors.resolve(id, properties.stream(),
					() -> Optional.ofNullable(authors.get(id.split(":")[0])));
			if (lines.put(id, actual) != null) throw new AssertionError("Duplicate " + id);
			check(id, fields[3], actual);
		}
		if (workspace) {
			for (String id : List.of("rotp_twoh:the_world_over_heaven", "rotp_sugarmountain:sugar_mountain",
					"rotp_tubularbells:tubular_bells")) {
				check(id, "Campione01", lines.get(id));
			}
			String unknown = "rotp_lonesomeme:oh_lonesome_me";
			check(unknown, "", lines.get(unknown));
		}
		System.out.println("Disc author table passed: " + lines.size() + " Stands");
	}

	private static void readMod(Path root, String id, Map<String, String> authors,
			List<Map<String, Object>> properties) throws Exception {
		String text = Files.readString(root.resolve("src/main/templates/META-INF/neoforge.mods.toml"));
		Config file = new TomlParser().parse(text.replace("${mod_id}", id));
		List<Config> mods = file.get("mods");
		authors.put(id, mods.getFirst().get("authors"));
		Config props = file.get("modproperties." + id);
		if (props != null) properties.add(props.valueMap());
	}

	private static void check(String id, String expected, Optional<String> actual) {
		if (!Optional.of(expected).filter(s -> !s.isEmpty()).equals(actual)) {
			throw new AssertionError(id + ": expected [" + expected + "], got " + actual);
		}
	}
}
