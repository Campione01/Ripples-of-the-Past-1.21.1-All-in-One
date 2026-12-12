package rotp.core.config.client;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.config.client.ClientModSettings.HudLayoutSettings;
import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * The HUD layout in client_settings.json: entries survive a save and a reload, ids of modules not loaded are kept, a broken
 * entry is dropped alone, values are clamped and rounded, the version is kept, reset takes out one element or all, and a
 * save that fails changes neither the file nor the live settings.
 */
public final class HudLayoutSettingsSmokeTest {
	private static int checks;

	private HudLayoutSettingsSmokeTest() {}

	public static void main(String[] args) throws Exception {
		try {
			roundTripKeepsEntries();
			aFileWithoutALayoutLoadsEmpty();
			unknownIdsSurviveASave();
			brokenNumbersDropOnlyTheirEntry();
			valuesAreClampedAndRounded();
			badKeysAreDropped();
			liveEditsAreSanitized();
			resetOneAndResetAll();
			versionIsKept();
			brokenLayoutShapesKeepTheRestOfTheFile();
			aFailedSaveChangesNothing();
		}
		finally {
			resetInstance();
		}
		System.out.println("HUD layout settings smoke test passed (" + checks + " checks).");
	}

	private static Map<String, HudPlacement> elements() {
		return ClientModSettings.getSettingsReadOnly().hudLayout.elements;
	}

	private static void roundTripKeepsEntries() throws Exception {
		withSettingsFile("""
				{"standTransparency":30,"hudLayout":{"version":1,"elements":{
				"jojo_ripples:stamina":{"dx":12,"dy":-7,"scale":1.5},"rotp_spin:energy":{"dx":4,"dy":120,"scale":1.0}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			Map<String, HudPlacement> expected = Map.of("jojo_ripples:stamina", new HudPlacement(12, -7, 1.5F),
					"rotp_spin:energy", new HudPlacement(4, 120, 1));
			check(elements().equals(expected), "loaded " + elements());
			ClientModSettings.getInstance().save();
			JsonObject saved = savedLayout(file);
			check(saved.get("version").getAsInt() == 1, "saved version");
			JsonObject stamina = saved.getAsJsonObject("elements").getAsJsonObject("jojo_ripples:stamina");
			check(stamina.get("dx").getAsInt() == 12 && stamina.get("dy").getAsInt() == -7 && stamina.get("scale").getAsFloat() == 1.5F,
					"saved entry " + stamina);
			resetInstance();
			ClientModSettings.init(file.toFile());
			check(elements().equals(expected), "reloaded " + elements());
			check(ClientModSettings.getSettingsReadOnly().standTransparency == 30, "the rest of the file is kept");
		});
	}

	private static void aFileWithoutALayoutLoadsEmpty() throws Exception {
		withSettingsFile("{\"standTransparency\":30}", file -> {
			ClientModSettings.init(file.toFile());
			check(elements().isEmpty() && ClientModSettings.getSettingsReadOnly().hudLayout.version == HudLayoutSettings.VERSION,
					"no hudLayout: empty, version 1");
			ClientModSettings.getInstance().save();
			check(savedLayout(file).getAsJsonObject("elements").size() == 0, "saved as an empty layout");
		});
		withSettingsFile("", file -> {
			Files.delete(file);
			ClientModSettings.init(file.toFile());
			check(elements().isEmpty(), "no file: empty");
		});
	}

	private static void unknownIdsSurviveASave() throws Exception {
		withSettingsFile("""
				{"hudLayout":{"elements":{"rotp_gone:thing":{"dx":3,"dy":4,"scale":1.25}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			ClientModSettings.edit(settings -> settings.hudLayout.elements.put("jojo_ripples:leap", new HudPlacement(1, 2, 1)), false);
			check(savedLayout(file).getAsJsonObject("elements").has("rotp_gone:thing"), "an unknown id is saved again");
			resetInstance();
			ClientModSettings.init(file.toFile());
			check(elements().equals(Map.of("rotp_gone:thing", new HudPlacement(3, 4, 1.25F),
					"jojo_ripples:leap", new HudPlacement(1, 2, 1))), "both after a reload: " + elements());
		});
	}

	private static void brokenNumbersDropOnlyTheirEntry() throws Exception {
		withSettingsFile("""
				{"standTransparency":30,"hudLayout":{"elements":{
				"a:nan":{"dx":1,"dy":2,"scale":NaN},
				"a:infinite":{"dx":1,"dy":2,"scale":1e309},
				"a:huge_offset":{"dx":1e309,"dy":2},
				"a:text":{"dx":"12","dy":2},
				"a:nan_text":{"scale":"NaN"},
				"a:missing":{"dx":5},
				"a:ok":{"dx":-3,"dy":9,"scale":0.75}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			check(elements().keySet().equals(Set.of("a:missing", "a:ok")), "only the readable entries stay: " + elements().keySet());
			check(elements().get("a:missing").equals(new HudPlacement(5, 0, 1)), "a missing value is 0, 0 and scale 1");
			check(elements().get("a:ok").equals(new HudPlacement(-3, 9, 0.75F)), "a good entry is untouched");
			check(ClientModSettings.getSettingsReadOnly().standTransparency == 30, "the rest of the file is kept");
		});
	}

	private static void valuesAreClampedAndRounded() throws Exception {
		withSettingsFile("""
				{"hudLayout":{"elements":{
				"a:big":{"dx":99999,"dy":-99999,"scale":5},
				"a:small":{"dx":12.6,"dy":-3.4,"scale":0.1},
				"a:edge":{"dx":4096,"dy":-4096,"scale":2}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			check(elements().get("a:big").equals(new HudPlacement(4096, -4096, 2)), "clamped " + elements().get("a:big"));
			check(elements().get("a:small").equals(new HudPlacement(13, -3, 0.5F)), "rounded and clamped " + elements().get("a:small"));
			check(elements().get("a:edge").equals(new HudPlacement(4096, -4096, 2)), "the limits themselves stay");
		});
	}

	private static void badKeysAreDropped() throws Exception {
		withSettingsFile("""
				{"hudLayout":{"elements":{
				"Bad Key":{"dx":1},"nocolon":{"dx":1},"UPPER:case":{"dx":1},":empty":{"dx":1},"a:":{"dx":1},
				"rotp_spin:energy":{"dx":1},"neojojostand:bullet_time":{"dx":1},"a:sub/path-1.x":{"dx":1}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			check(elements().keySet().equals(Set.of("rotp_spin:energy", "neojojostand:bullet_time", "a:sub/path-1.x")),
					"only namespace:path keys stay: " + elements().keySet());
		});
	}

	private static void liveEditsAreSanitized() throws Exception {
		withSettingsFile("{}", file -> {
			ClientModSettings.init(file.toFile());
			ClientModSettings.edit(settings -> {
				settings.hudLayout.elements.put("Bad Key", new HudPlacement(1, 1, 1));
				settings.hudLayout.elements.put("a:nan", new HudPlacement(1, 1, Float.NaN));
				settings.hudLayout.elements.put("a:big", new HudPlacement(99999, -99999, 7));
				settings.hudLayout.elements.put("a:small", new HudPlacement(0, 0, 0.2F));
			}, false);
			check(elements().keySet().equals(Set.of("a:big", "a:small")), "an edit is sanitized: " + elements().keySet());
			check(elements().get("a:big").equals(new HudPlacement(4096, -4096, 2)), "an edit is clamped");
			check(elements().get("a:small").scale == 0.5F, "an edit's scale is clamped up");
			check(savedLayout(file).getAsJsonObject("elements").keySet().equals(Set.of("a:big", "a:small")), "and saved so");
		});
	}

	private static void resetOneAndResetAll() throws Exception {
		withSettingsFile("""
				{"hudLayout":{"elements":{"a:one":{"dx":1},"a:old_one":{"dx":2},"a:two":{"dx":3},"rotp_gone:thing":{"dx":4}}}}
				""", file -> {
			ClientModSettings.init(file.toFile());
			ClientModSettings.edit(settings -> HudLayoutSettings.reset(settings.hudLayout.elements, "a:one", List.of("a:old_one")), false);
			check(elements().keySet().equals(Set.of("a:two", "rotp_gone:thing")), "reset one takes its id and aliases only: "
					+ elements().keySet());
			check(savedLayout(file).getAsJsonObject("elements").keySet().equals(Set.of("a:two", "rotp_gone:thing")), "saved so");
			ClientModSettings.edit(settings -> HudLayoutSettings.reset(settings.hudLayout.elements, "a:absent", List.of()), false);
			check(elements().size() == 2, "resetting an element with no entry changes nothing");
			ClientModSettings.edit(settings -> settings.hudLayout.resetAll(), false);
			check(elements().isEmpty(), "reset all");
			check(savedLayout(file).getAsJsonObject("elements").size() == 0, "reset all is saved");
		});
	}

	private static void versionIsKept() throws Exception {
		withSettingsFile("{\"hudLayout\":{\"version\":3,\"elements\":{\"a:b\":{\"dx\":1}}}}", file -> {
			ClientModSettings.init(file.toFile());
			check(ClientModSettings.getSettingsReadOnly().hudLayout.version == 3, "a newer version is kept");
			ClientModSettings.getInstance().save();
			check(savedLayout(file).get("version").getAsInt() == 3 && elements().containsKey("a:b"), "and saved with its entries");
		});
		for (String version : new String[] {"\"x\"", "2.5", "0", "-4"}) {
			withSettingsFile("{\"hudLayout\":{\"version\":" + version + ",\"elements\":{\"a:b\":{\"dx\":1}}}}", file -> {
				ClientModSettings.init(file.toFile());
				check(ClientModSettings.getSettingsReadOnly().hudLayout.version == HudLayoutSettings.VERSION,
						"version " + version + " reads as 1");
				check(elements().containsKey("a:b"), "a bad version keeps the entries");
			});
		}
	}

	private static void brokenLayoutShapesKeepTheRestOfTheFile() throws Exception {
		for (String layout : new String[] {"5", "\"x\"", "[]", "{\"elements\":[1,2]}", "{\"elements\":7}",
				"{\"elements\":{\"a:b\":5,\"a:c\":[1],\"a:d\":{\"dx\":2}}}"}) {
			withSettingsFile("{\"standTransparency\":30,\"toggleDisableHotbars\":true,\"hudLayout\":" + layout + "}", file -> {
				ClientModSettings.init(file.toFile());
				check(ClientModSettings.getSettingsReadOnly().standTransparency == 30
						&& ClientModSettings.getSettingsReadOnly().toggleDisableHotbars, "hudLayout " + layout + " cost the rest of the file");
				Map<String, HudPlacement> expected = layout.contains("a:d") ? Map.of("a:d", new HudPlacement(2, 0, 1)) : Map.of();
				check(elements().equals(expected), "hudLayout " + layout + " loads as " + elements());
				try (var files = Files.list(file.getParent())) {
					check(files.noneMatch(path -> path.getFileName().toString().startsWith(file.getFileName() + ".invalid-")),
							"hudLayout " + layout + " was taken for a broken file");
				}
			});
		}
	}

	private static void aFailedSaveChangesNothing() throws Exception {
		Path dir = Files.createTempDirectory("hud_layout_settings");
		Path file = dir.resolve("client_settings.json");
		Path blocker = file.resolve("blocker");
		try {
			Files.writeString(file, "{\"hudLayout\":{\"elements\":{\"a:b\":{\"dx\":1,\"dy\":2,\"scale\":1}}}}");
			ClientModSettings.init(file.toFile());
			Files.delete(file);
			Files.createDirectories(file);
			Files.writeString(blocker, "x");
			boolean saved = ClientModSettings.getInstance().tryEditSettings(settings -> {
				settings.hudLayout.elements.clear();
				settings.hudLayout.elements.put("a:c", new HudPlacement(5, 5, 2));
			});
			check(!saved, "the save cannot replace a directory");
			check(elements().equals(Map.of("a:b", new HudPlacement(1, 2, 1))), "the live layout is unchanged: " + elements());
			check(Files.isDirectory(file) && Files.exists(blocker), "nothing was written over it");
			try (var files = Files.list(dir)) {
				check(files.count() == 1, "the temporary file is gone");
			}
		}
		finally {
			resetInstance();
			Files.deleteIfExists(blocker);
			Files.deleteIfExists(file);
			Files.deleteIfExists(dir);
		}
	}

	private static JsonObject savedLayout(Path file) throws Exception {
		JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
		check(root.has("hudLayout") && root.get("hudLayout").isJsonObject(), "saved file has a hudLayout object");
		return root.getAsJsonObject("hudLayout");
	}

	private static void withSettingsFile(String json, ThrowingPathConsumer consumer) throws Exception {
		Path dir = Files.createTempDirectory("hud_layout_settings");
		Path file = dir.resolve("client_settings.json");
		try {
			Files.writeString(file, json);
			consumer.accept(file);
		}
		finally {
			resetInstance();
			try (var files = Files.list(dir)) {
				for (Path path : files.toList()) {
					Files.deleteIfExists(path);
				}
			}
			Files.deleteIfExists(dir);
		}
	}

	private static void resetInstance() throws Exception {
		Field instance = ClientModSettings.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, null);
	}

	@FunctionalInterface
	private interface ThrowingPathConsumer {
		void accept(Path path) throws Exception;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
