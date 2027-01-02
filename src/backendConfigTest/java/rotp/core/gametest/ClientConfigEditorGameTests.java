package rotp.core.gametest;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ClientConfigEditor;
import rotp.core.config.editor.client.ClientConfigStore;

@GameTestHolder(ClientConfigEditorGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class ClientConfigEditorGameTests {

	static final String NAMESPACE = "rotp_backend_config";
	private static final Gson GSON = new Gson();
	private static final String LEGACY_JSON = """
			{
			  "standOpacity": 65.0,
			  "standOthersOpacity": 83.0,
			  "standOthersTransparency": 62.0,
			  "standObstructionMode": "OFFICIAL_1_21_1",
			  "standAura": {"enabled": false, "framebufferScale": 2.0},
			  "broadcasted": {"standSide": "LEFT", "standAimAssist": false},
			  "futureSetting": {"keepOnRead": true}
			}
			""";
	// the skins picked ahead for Stands and the HUD layout's placements: maps kept by screens of their own
	private static final String PICKS_JSON = """
			{
			  "standTransparency": 30.0,
			  "hudLayout": {"version": 1, "elements": {"jojo_ripples:leap": {"dx": 3, "dy": 4, "scale": 1.5}}},
			  "standSkinPresets": {"version": 1, "skins": {"jojo_ripples:star_platinum": "jojo_ripples:star_platinum_part4",
			    "rotp_gone:stand": "rotp_gone:skin"}}
			}
			""";

	private ClientConfigEditorGameTests() {}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void schemaReadsLegacyConfigWithoutWriting(GameTestHelper helper) throws Exception {
		helper.assertTrue(ClientModSettings.getInstance() == null && ClientConfigEditor.entries().isEmpty(),
				"An uninitialized store must not provide live settings");
		assertFailure(helper, ClientConfigEditor.set("standFadeInView", new JsonPrimitive(true)), Status.UNAVAILABLE);
		assertFailure(helper, ClientConfigEditor.reset("standFadeInView"), Status.UNAVAILABLE);
		assertFailure(helper, ClientConfigEditor.resetGroup("standDisplay"), Status.UNAVAILABLE);
		withSettings(helper, LEGACY_JSON, file -> {
			Map<String, ConfigEntry> entries = entriesByKey();
			Map<String, JsonElement> defaults = flatten(GSON.toJsonTree(new ClientModSettings.Settings()).getAsJsonObject());
			helper.assertTrue(entries.keySet().equals(defaults.keySet()), "Schema must cover exactly the persisted JSON leaves");
			for (ConfigEntry entry : entries.values()) {
				helper.assertTrue(entry.defaultValue().equals(defaults.get(entry.key())), "Default mismatch: " + entry.key());
				helper.assertTrue(entry.side() == ConfigEntry.Side.CLIENT && entry.restart() == ConfigEntry.Restart.NONE,
						"Client setting must apply live: " + entry.key());
				helper.assertTrue(entry.synced() == entry.key().startsWith("broadcasted."), "Sync metadata: " + entry.key());
			}
			assertValue(helper, entries, "standTransparency", new JsonPrimitive(35.0F));
			assertValue(helper, entries, "standOthersTransparency", new JsonPrimitive(62.0F));
			assertValue(helper, entries, "standInView", new JsonPrimitive("TRANSLUCENT"));
			assertValue(helper, entries, "standAura.framebufferScale", new JsonPrimitive(1.0F));
			assertValue(helper, entries, "standAura.mode", new JsonPrimitive("AUTO"));
			assertValue(helper, entries, "broadcasted.standSide", new JsonPrimitive("LEFT"));
			assertValue(helper, entries, "broadcasted.standAimAssist", new JsonPrimitive(false));
			helper.assertTrue(Files.readString(file).equals(LEGACY_JSON), "Reading legacy data must not rewrite it");
		});
		helper.succeed();
	}

	// the picks and placements are leaves of the file outside the schema: no edit or reset of the settings screen takes them
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void pickedSkinsAndPlacementsOutliveEveryReset(GameTestHelper helper) throws Exception {
		withSettings(helper, PICKS_JSON, file -> {
			Map<String, ConfigEntry> entries = entriesByKey();
			Map<String, JsonElement> defaults = flatten(GSON.toJsonTree(new ClientModSettings.Settings()).getAsJsonObject());
			helper.assertTrue(entries.keySet().equals(defaults.keySet()), "Schema must cover exactly the persisted JSON leaves");
			Map<String, JsonElement> picks = outsideSchema(liveLeaves(), entries);
			helper.assertTrue(picks.keySet().equals(Set.of("standSkinPresets.skins.jojo_ripples:star_platinum",
					"standSkinPresets.skins.rotp_gone:stand", "hudLayout.elements.jojo_ripples:leap.dx",
					"hudLayout.elements.jojo_ripples:leap.dy", "hudLayout.elements.jojo_ripples:leap.scale")),
					"Only the picked skins and the placements lie outside the schema: " + picks.keySet());

			assertChanged(helper, ClientConfigEditor.set("standFadeInView", new JsonPrimitive(true)), Set.of("standFadeInView"));
			helper.assertTrue(outsideSchema(readSaved(file), entries).equals(picks), "An edit must keep the picked skins and placements");
			helper.assertTrue(new ClientConfigStore().resetAll(null), "The settings screen's reset all must succeed");
			Map<String, JsonElement> saved = readSaved(file);
			helper.assertTrue(saved.get("standFadeInView").equals(entries.get("standFadeInView").defaultValue())
					&& saved.get("standTransparency").equals(entries.get("standTransparency").defaultValue()),
					"Reset all must reset and save the settings it shows");
			helper.assertTrue(outsideSchema(saved, entries).equals(picks) && outsideSchema(liveLeaves(), entries).equals(picks),
					"Reset all must keep the picked skins and placements");

			assertChanged(helper, ClientConfigEditor.set("standSkinPresets.version", new JsonPrimitive(2)), Set.of("standSkinPresets.version"));
			for (String group : entries.values().stream().map(ConfigEntry::group).distinct().toList()) {
				helper.assertTrue(ClientConfigEditor.resetGroup(group).status() == Status.OK, "Group reset failed: " + group);
			}
			helper.assertTrue(ClientModSettings.getSettingsReadOnly().standSkinPresets.version == 1,
					"The presets' version row resets with its own group");
			helper.assertTrue(outsideSchema(readSaved(file), entries).equals(picks) && outsideSchema(liveLeaves(), entries).equals(picks),
					"No group reset may take the picked skins and placements");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void invalidValuesLeaveMemoryAndFileUntouched(GameTestHelper helper) throws Exception {
		withSettings(helper, LEGACY_JSON, file -> {
			Map<String, ConfigEntry> before = entriesByKey();
			for (JsonElement invalid : List.of(new JsonPrimitive("false"), new JsonPrimitive(0), JsonNull.INSTANCE)) {
				assertFailure(helper, ClientConfigEditor.set("standFadeInView", invalid), Status.INVALID_VALUE);
			}
			for (JsonElement invalid : List.of(new JsonPrimitive("33"), new JsonPrimitive(-0.01), new JsonPrimitive(Double.NaN),
					JsonParser.parseString("100.00000001"), JsonParser.parseString("1e1000"))) {
				assertFailure(helper, ClientConfigEditor.set("standTransparency", invalid), Status.INVALID_VALUE);
			}
			assertFailure(helper, ClientConfigEditor.set("standStatsTranslucency", new JsonPrimitive(0.09)), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("standAura.shapeScaleX", new JsonPrimitive(0.049)), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("standAura.framebufferScale", new JsonPrimitive(1.01)), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("standAura.mode", new JsonPrimitive("open")), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("standInView", new JsonPrimitive(true)), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("broadcasted.standSide", new JsonPrimitive("CENTER")), Status.INVALID_VALUE);
			assertFailure(helper, ClientConfigEditor.set("broadcasted.owner", new JsonObject()), Status.UNKNOWN_KEY);
			assertFailure(helper, ClientConfigEditor.reset("standOpacity"), Status.UNKNOWN_KEY);
			assertFailure(helper, ClientConfigEditor.resetGroup("owner"), Status.UNKNOWN_GROUP);
			assertChanged(helper, ClientConfigEditor.set("standAura.mode", new JsonPrimitive("AUTO")), Set.of());
			helper.assertTrue(Files.readString(file).equals(LEGACY_JSON), "Rejected edits and no-ops must not rewrite legacy JSON");
			helper.assertTrue(entriesByKey().equals(before), "Rejected edits must not change any live value");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60)
	public static void everyEntryWritesItsOwnFieldAndGroupResetIsIsolated(GameTestHelper helper) throws Exception {
		withSettings(helper, "{}", file -> {
			ClientModSettings.Settings active = ClientModSettings.getSettingsReadOnly();
			Map<String, JsonElement> expected = flatten(JsonParser.parseString(GSON.toJson(active)).getAsJsonObject());
			// the aura's look and its numbers move each other: theAurasLookAndItsNumbersMoveEachOther
			List<ConfigEntry> entries = ClientConfigEditor.entries().stream().filter(entry -> !isOfTheAurasLook(entry.key())).toList();
			for (ConfigEntry entry : entries) {
				JsonElement value = otherValue(entry);
				ConfigEditResult result = ClientConfigEditor.set(entry.key(), value);
				assertChanged(helper, result, Set.of(entry.key()));
				var change = result.changes().getFirst();
				helper.assertTrue(change.before().equals(entry.defaultValue()) && change.after().equals(value),
						"Edit result must describe the persisted change: " + entry.key());
				expected.put(entry.key(), JsonParser.parseString(value.toString()));
				helper.assertTrue(readSaved(file).equals(expected), "Edit must write only its own JSON field: " + entry.key());
			}
			helper.assertTrue(ClientModSettings.getSettingsReadOnly() == active && active.standAura.mode == StandAuraSettings.Mode.OPEN
					&& active.broadcasted.standSide == HumanoidArm.LEFT, "Edits must update the existing live settings object");
			ClientModSettings.getInstance().load();
			for (ConfigEntry entry : ClientConfigEditor.entries()) {
				helper.assertTrue(JsonParser.parseString(entry.value().toString()).equals(expected.get(entry.key())),
						"Edit must survive the production loader: " + entry.key());
			}

			for (String group : entries.stream().map(ConfigEntry::group).distinct().toList()) {
				List<ConfigEntry> members = entries.stream().filter(entry -> entry.group().equals(group)).toList();
				assertChanged(helper, ClientConfigEditor.resetGroup(group), members.stream().map(ConfigEntry::key).collect(Collectors.toSet()));
				for (ConfigEntry member : members) {
					expected.put(member.key(), JsonParser.parseString(member.defaultValue().toString()));
				}
				helper.assertTrue(readSaved(file).equals(expected), "Group reset changed an unrelated JSON field: " + group);
			}
			assertChanged(helper, ClientConfigEditor.set("standAura.mode", new JsonPrimitive("OPEN")), Set.of("standAura.mode"));
			assertChanged(helper, ClientConfigEditor.set("standAura.enabled", new JsonPrimitive(false)), Set.of("standAura.enabled"));
			assertChanged(helper, ClientConfigEditor.reset("standAura.mode"), Set.of("standAura.mode"));
			expected.put("standAura.enabled", new JsonPrimitive(false));
			helper.assertTrue(readSaved(file).equals(expected), "Single reset must preserve another value in the same group");
		});
		helper.succeed();
	}

	private static boolean isOfTheAurasLook(String key) {
		return key.equals("standAura.style") || StandAuraSettings.lookParameters().stream()
				.anyMatch(parameter -> key.equals("standAura." + parameter.name()));
	}

	/** A look loads its numbers, a slider makes it the player's own, and every reset of the settings screen finds its way back. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void theAurasLookAndItsNumbersMoveEachOther(GameTestHelper helper) throws Exception {
		withSettings(helper, "{\"standTransparency\": 30.0}", file -> {
			assertChanged(helper, ClientConfigEditor.set("standAura.style", new JsonPrimitive("INTENSE")), Set.of("standAura.style"));
			Map<String, ConfigEntry> intense = entriesByKey();
			helper.assertTrue(StandAuraSettings.lookParameters().stream().allMatch(parameter ->
					intense.get("standAura." + parameter.name()).value().getAsFloat() == StandAuraLook.INTENSE.number(parameter)),
					"A look must load its numbers");
			helper.assertTrue(intense.values().stream().filter(entry -> isOfTheAurasLook(entry.key()) && !entry.key().equals("standAura.style"))
					.allMatch(entry -> entry.value().equals(entry.defaultValue())), "A look's numbers must not count as changed");
			helper.assertTrue(readSaved(file).get("standAura.style").getAsString().equals("INTENSE"), "The look must be saved");

			assertChanged(helper, ClientConfigEditor.set("standAura.chaos", new JsonPrimitive(0.75F)), Set.of("standAura.chaos"));
			assertChanged(helper, ClientConfigEditor.set("standAura.rimAlpha", new JsonPrimitive(1.0F)), Set.of("standAura.rimAlpha"));
			assertValue(helper, entriesByKey(), "standAura.style", new JsonPrimitive("CUSTOM"));
			helper.assertTrue(entriesByKey().get("standAura.chaos").defaultValue().getAsFloat() == 0.3F,
					"A changed number's default must be that of the look it was begun from");

			// the button above the sliders resets the changed ones, one after the other
			helper.assertTrue(new ClientConfigStore().resetKeys(List.of("standAura.chaos", "standAura.rimAlpha"), null), "The sliders' reset failed");
			assertValue(helper, entriesByKey(), "standAura.style", new JsonPrimitive("INTENSE"));

			assertChanged(helper, ClientConfigEditor.set("standAura.chaos", new JsonPrimitive(0.75F)), Set.of("standAura.chaos"));
			assertChanged(helper, ClientConfigEditor.set("standAura.style", new JsonPrimitive("CLASSIC")), Set.of("standAura.style"));
			assertChanged(helper, ClientConfigEditor.set("standAura.style", new JsonPrimitive("CUSTOM")), Set.of("standAura.style"));
			assertValue(helper, entriesByKey(), "standAura.chaos", new JsonPrimitive(0.75F));

			helper.assertTrue(new ClientConfigStore().resetAll(entry -> entry.key().startsWith("standAura."), null), "The section's reset failed");
			Map<String, ConfigEntry> reset = entriesByKey();
			helper.assertTrue(reset.values().stream().filter(entry -> entry.key().startsWith("standAura."))
					.allMatch(entry -> entry.value().equals(entry.defaultValue())), "The aura's reset must leave nothing changed");
			assertValue(helper, reset, "standAura.style", new JsonPrimitive("CLASSIC"));
			assertValue(helper, reset, "standTransparency", new JsonPrimitive(30.0F));
			ClientModSettings.getInstance().load();
			helper.assertTrue(entriesByKey().equals(reset), "The reset must survive the production loader");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void failedSaveDoesNotPublishLiveChanges(GameTestHelper helper) throws Exception {
		withSettings(helper, LEGACY_JSON, file -> {
			ClientModSettings.Settings live = ClientModSettings.getSettingsReadOnly();
			Map<String, ConfigEntry> before = entriesByKey();
			Files.delete(file);
			Files.createDirectory(file);
			Path blocker = file.resolve("blocker");
			try {
				Files.writeString(blocker, "keep");
				assertFailure(helper, ClientConfigEditor.resetGroup("standAura"), Status.SAVE_FAILED);
				assertFailure(helper, ClientConfigEditor.set("broadcasted.standAimAssist", new JsonPrimitive(true)), Status.SAVE_FAILED);
				helper.assertTrue(entriesByKey().equals(before) && ClientModSettings.getSettingsReadOnly() == live,
						"Failed persistence must leave the live settings and their identity unchanged");
				helper.assertTrue(Files.readString(blocker).equals("keep"), "Failed persistence must not replace the blocking destination");
				try (var contents = Files.list(file.getParent())) {
					helper.assertTrue(contents.toList().equals(List.of(file)), "Failed persistence must clean up its temporary file");
				}
			}
			finally {
				Files.deleteIfExists(blocker);
			}
		});
		helper.succeed();
	}

	private static JsonElement otherValue(ConfigEntry entry) {
		return switch (entry.kind()) {
			case BOOLEAN -> new JsonPrimitive(!entry.defaultValue().getAsBoolean());
			case ENUM -> new JsonPrimitive(entry.choices().stream().filter(choice -> !choice.equals(entry.defaultValue().getAsString())).findFirst().orElseThrow());
			case DECIMAL -> {
				double bound = entry.defaultValue().getAsFloat() == (float) entry.bounds().minimum()
						? entry.bounds().maximum() : entry.bounds().minimum();
				yield new JsonPrimitive((float) bound);
			}
			case INTEGER -> {
				int bound = entry.defaultValue().getAsInt() == (int) entry.bounds().minimum()
						? (int) entry.bounds().maximum() : (int) entry.bounds().minimum();
				yield new JsonPrimitive(bound);
			}
			default -> throw new AssertionError("Unexpected client entry kind: " + entry.kind());
		};
	}

	private static Map<String, JsonElement> readSaved(Path file) throws Exception {
		return flatten(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
	}

	private static Map<String, JsonElement> flatten(JsonObject root) {
		Map<String, JsonElement> entries = new LinkedHashMap<>();
		flatten(root, "", entries);
		return entries;
	}

	private static void flatten(JsonObject object, String prefix, Map<String, JsonElement> entries) {
		object.entrySet().forEach(entry -> {
			String key = prefix + entry.getKey();
			JsonElement value = entry.getValue();
			if (value.isJsonObject()) {
				flatten(value.getAsJsonObject(), key + ".", entries);
			}
			else {
				entries.put(key, value);
			}
		});
	}

	private static Map<String, JsonElement> liveLeaves() {
		return flatten(JsonParser.parseString(GSON.toJson(ClientModSettings.getSettingsReadOnly())).getAsJsonObject());
	}

	private static Map<String, JsonElement> outsideSchema(Map<String, JsonElement> leaves, Map<String, ConfigEntry> entries) {
		Map<String, JsonElement> outside = new LinkedHashMap<>(leaves);
		outside.keySet().removeAll(entries.keySet());
		return outside;
	}

	private static Map<String, ConfigEntry> entriesByKey() {
		return ClientConfigEditor.entries().stream().collect(Collectors.toMap(ConfigEntry::key, entry -> entry));
	}

	private static void assertValue(GameTestHelper helper, Map<String, ConfigEntry> entries, String key, JsonElement expected) {
		helper.assertTrue(entries.containsKey(key) && entries.get(key).value().equals(expected), "Unexpected value: " + key);
	}

	private static void assertChanged(GameTestHelper helper, ConfigEditResult result, Set<String> keys) {
		helper.assertTrue(result.status() == Status.OK && result.changes().size() == keys.size()
				&& result.changes().stream().map(ConfigEditResult.Change::key).collect(Collectors.toSet()).equals(keys),
				"Expected changed keys " + keys + ", got " + result);
	}

	private static void assertFailure(GameTestHelper helper, ConfigEditResult result, Status status) {
		helper.assertTrue(result.status() == status && result.changes().isEmpty(), "Expected " + status + ", got " + result);
	}

	private static void withSettings(GameTestHelper helper, String json, SettingsCheck check) throws Exception {
		helper.assertTrue(FMLEnvironment.dist == Dist.DEDICATED_SERVER && ClientModSettings.getInstance() == null,
				"Fixture requires a dedicated GameTest process without an initialized client store");
		Field singleton = ClientModSettings.class.getDeclaredField("instance");
		singleton.setAccessible(true);
		// under the run directory in build, as no temp file may go to drive C:
		Path directory = Files.createTempDirectory(Files.createDirectories(Path.of("tmp").toAbsolutePath()), "rotp-client-config-editor-");
		Path file = directory.resolve("client_settings.json");
		try {
			Files.writeString(file, json);
			ClientModSettings.init(file.toFile());
			check.run(file);
		}
		finally {
			singleton.set(null, null);
			Files.deleteIfExists(file);
			Files.delete(directory);
		}
	}

	@FunctionalInterface
	private interface SettingsCheck {
		void run(Path file) throws Exception;
	}
}
