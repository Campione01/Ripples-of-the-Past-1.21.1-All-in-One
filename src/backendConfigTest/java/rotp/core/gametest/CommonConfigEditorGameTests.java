package rotp.core.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonPrimitive;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistorySettings;

@GameTestHolder(CommonConfigEditorGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class CommonConfigEditorGameTests {
	static final String NAMESPACE = "rotp_backend_config";
	private static final String RANGE = "Stand settings.Time Stop.timeStopRangeChunks";
	private static final String DAMAGE = "Stand settings.Time Stop.timeStopDamageMultiplier";
	private static final String PROGRESSION = "Stand settings.Stand Progression.standExpMultiplier";
	private static final String BODY = "Stand settings.standBodyThroughWalls";

	private CommonConfigEditorGameTests() {}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void schemaReadsLegacyConfigWithoutWriting(GameTestHelper helper) throws IOException {
		ModConfigSpec.ConfigValue<String> body = raw(BODY);
		String previous = body.get();
		try {
			body.set(JojoModConfig.LEGACY_BODY_MODE_MANGA);
			JojoModConfig.COMMON_SPEC.save();
			Path path = configPath();
			byte[] before = Files.readAllBytes(path);
			// the core's own rows: the Stands page's are counted by StandConfigEditorGameTests; the world history's settings
			// are a COMMON spec and file of their own (HistorySettings) whose rows sit on the same page
			var entries = CommonConfigEditor.entries().stream().filter(ConfigWidgetRules::isCore).toList();
			var returnCategories = List.of("fluids", "explosives", "igniters", "potions",
					"fireworks", "spawn_eggs", "projectiles", "spells");
			long historyValues = Arrays.stream(HistorySettings.class.getDeclaredFields())
					.filter(field -> ModConfigSpec.ConfigValue.class.isAssignableFrom(field.getType())).count();
			// and the lifeform budget file's one row, its undead switch
			long expected = Arrays.stream(JojoModConfig.Common.class.getFields()).mapToLong(field -> values(field.getType())).sum()
					+ returnCategories.size() + historyValues + 1;
			helper.assertTrue(entries.size() == expected && entries.stream().map(ConfigEntry::key).distinct().count() == expected,
					"catalog must include each real COMMON entry once: " + entries.size() + " / " + expected);
			helper.assertTrue(entries.stream().anyMatch(entry -> entry.key().equals("Whole-world rewind.wholeWorldEnabled"))
							&& entries.stream().anyMatch(entry -> entry.key().equals("Fate ledger.fateModDataDenyList")),
					"the world history's settings must be in the catalog");
			helper.assertTrue(entry(entries, "goldExperience.lifeformAllowUndead").kind() == ConfigEntry.Kind.BOOLEAN,
					"Gold Experience's undead lifeform switch must be in the catalog");
			for (String category : returnCategories) {
				var toggle = entry(entries, "lifeformReturn." + category);
				helper.assertTrue(toggle.kind() == ConfigEntry.Kind.BOOLEAN && toggle.defaultValue().getAsBoolean()
								&& toggle.side() == ConfigEntry.Side.SERVER && !toggle.synced(),
						"incorrect metadata for the lifeform return toggle " + category);
			}
			var describedBody = entry(entries, BODY);
			var describedRange = entry(entries, RANGE);
			var banned = entry(entries, "Stand settings.bannedStands");
			helper.assertTrue(describedBody.value().getAsString().equals(JojoModConfig.LEGACY_BODY_MODE_MANGA)
							&& describedBody.defaultValue().getAsString().equals(JojoModConfig.BODY_MODE_STANDARD)
							&& JojoModConfig.getCommonConfigInstance(false).manualStandPassesThroughBlocks(),
					"editor must read the legacy value without normalizing its bytes or gameplay");
			helper.assertTrue(describedRange.kind() == ConfigEntry.Kind.INTEGER && describedRange.bounds().minimum() == 0
							&& describedRange.defaultValue().getAsInt() == 0 && describedRange.synced()
							&& describedRange.side() == ConfigEntry.Side.SERVER,
					"metadata must describe the actual Time Stop setting");
			helper.assertTrue(banned.kind() == ConfigEntry.Kind.LIST && banned.elementKind() == ConfigEntry.Kind.STRING,
					"empty bannedStands default must still have a string element type");
			helper.assertTrue(entry(entries, "Stand settings.standPowerMultiplier").synced()
							&& !entry(entries, PROGRESSION).synced(),
					"sync metadata must use the actual persisted keys, not the Java field names");
			helper.assertTrue(entry(entries, "Stand settings.Time Stop.timeStopChargeSeconds").synced(),
					"timeStopChargeSeconds is in SyncedValues, so its row must say so");
			long syncedFields = Arrays.stream(JojoModConfig.Common.SyncedValues.class.getDeclaredFields())
					.filter(field -> !java.lang.reflect.Modifier.isStatic(field.getModifiers()))
					.mapToLong(field -> Math.max(1, values(field.getType()))).sum();
			helper.assertTrue(entries.stream().filter(ConfigEntry::synced).count() == syncedFields,
					"the sync flags must cover SyncedValues: " + entries.stream().filter(ConfigEntry::synced).count() + " / " + syncedFields);
			helper.assertTrue(Arrays.equals(before, Files.readAllBytes(path)), "reading the catalog must not write the TOML");
			helper.succeed();
		}
		finally {
			body.set(previous);
			JojoModConfig.COMMON_SPEC.save();
		}
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void neoForgeCorrectionRetiresLegacyTimeStopRange(GameTestHelper helper) throws IOException {
		var oldPath = List.of("Stand settings", "Time Stop", "timeStopChunkRange");
		var newPath = List.of(RANGE.split("\\."));
		var unrelatedPath = List.of("Stand settings", "arrowDurability");
		try (var reader = Files.newBufferedReader(configPath())) {
			var legacy = new TomlParser().parse(reader);
			legacy.remove(newPath);
			legacy.set(oldPath, 12);
			legacy.set(unrelatedPath, 83);
			var spec = JojoModConfig.COMMON_SPEC;
			helper.assertTrue(!spec.isCorrect(legacy), "the old persisted key was still accepted");
			spec.correct(legacy);
			helper.assertTrue(!legacy.contains(oldPath) && Integer.valueOf(0).equals(legacy.get(newPath))
					&& Integer.valueOf(83).equals(legacy.get(unrelatedPath)),
					"NeoForge did not retire the old key, default to the full dimension, and preserve unrelated settings");
			legacy.set(newPath, 7);
			spec.correct(legacy);
			helper.assertTrue(Integer.valueOf(7).equals(legacy.get(newPath)),
					"NeoForge correction discarded an explicitly configured finite range on the new key");
			helper.succeed();
		}
	}

	/** The file watcher begins to read the old file while the edit is being saved. */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 60)
	public static void anEditOutlastsAReloadOfItsFile(GameTestHelper helper) throws Exception {
		ModConfigSpec.ConfigValue<Integer> range = raw(RANGE);
		int previous = range.get();
		int wanted = previous == 17 ? 18 : 17;
		try {
			var edit = StandConfigEditorGameTests.withCommonConfigReloadDuringSave(() -> CommonConfigEditor.set(RANGE, new JsonPrimitive(wanted)));
			helper.assertTrue(edit.status() == Status.OK, "the edit was refused: " + edit);
			helper.assertValueEqual(range.get(), wanted, "The Time Stop range after the file was read again");
			helper.succeed();
		}
		finally {
			CommonConfigEditor.set(RANGE, new JsonPrimitive(previous));
		}
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void invalidBatchLeavesBothRuntimeAndFileUnchanged(GameTestHelper helper) throws IOException {
		ModConfigSpec.ConfigValue<Integer> range = raw(RANGE);
		ModConfigSpec.ConfigValue<Double> damage = raw(DAMAGE);
		int previousRange = range.get();
		double previousDamage = damage.get();
		try {
			byte[] before = Files.readAllBytes(configPath());
			var batch = new LinkedHashMap<String, com.google.gson.JsonElement>();
			batch.put(DAMAGE, new JsonPrimitive(previousDamage == 0.5D ? 0.75D : 0.5D));
			batch.put(RANGE, new JsonPrimitive(-1));
			var rejected = CommonConfigEditor.apply(batch);
			helper.assertTrue(rejected.status() == Status.INVALID_VALUE && RANGE.equals(rejected.key()),
					"negative chunk range must be rejected by the actual spec");
			helper.assertTrue(range.get() == previousRange && damage.get() == previousDamage,
					"valid prefix of rejected batch was applied");
			helper.assertTrue(CommonConfigEditor.set(RANGE, new JsonPrimitive(1.5)).status() == Status.INVALID_VALUE
							&& CommonConfigEditor.set(RANGE, new JsonPrimitive("4")).status() == Status.INVALID_VALUE
							&& CommonConfigEditor.set(DAMAGE, new JsonPrimitive(Double.NaN)).status() == Status.INVALID_VALUE,
					"the editor must reject coercion, fractional integers and non-finite values");
			helper.assertTrue(CommonConfigEditor.set("Stand settings.Stand Progression.resolveLvlPoints",
							new JsonArray()).status() == Status.INVALID_VALUE,
					"list length must obey the NeoForge spec, not only its element validator");
			helper.assertTrue(Arrays.equals(before, Files.readAllBytes(configPath())), "invalid edit changed the TOML");
			helper.succeed();
		}
		finally {
			if (range.get() != previousRange || damage.get() != previousDamage) {
				range.set(previousRange);
				damage.set(previousDamage);
				JojoModConfig.COMMON_SPEC.save();
			}
		}
	}

	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void previewSetAndGroupResetUseTheLiveCommonFile(GameTestHelper helper) throws IOException {
		ModConfigSpec.ConfigValue<Integer> range = raw(RANGE);
		ModConfigSpec.ConfigValue<Double> damage = raw(DAMAGE);
		ModConfigSpec.ConfigValue<Double> progression = raw(PROGRESSION);
		int previousRange = range.get();
		double previousDamage = damage.get(), previousProgression = progression.get();
		try {
			Path path = configPath();
			byte[] before = Files.readAllBytes(path);
			var values = Map.<String, com.google.gson.JsonElement>of(RANGE, new JsonPrimitive(7), DAMAGE,
					new JsonPrimitive(0.625D), PROGRESSION, new JsonPrimitive(1.25D));
			var preview = CommonConfigEditor.preview(values);
			helper.assertTrue(preview.status() == Status.OK && Arrays.equals(before, Files.readAllBytes(path))
							&& range.get() == previousRange && damage.get() == previousDamage,
					"preview is read-only");
			helper.assertTrue(CommonConfigEditor.apply(values).status() == Status.OK
							&& JojoModConfig.getCommonConfigInstance(false).timeStopChunkRange.get() == 7,
					"editor did not reach the existing gameplay reader");
			try (var reader = Files.newBufferedReader(path)) {
				helper.assertTrue(new TomlParser().parse(reader).<Integer>get(List.of(RANGE.split("\\."))) == 7,
						"edit was not persisted to the existing TOML");
			}
			helper.assertTrue(CommonConfigEditor.resetGroup("Stand settings.Time Stop").status() == Status.OK
							&& range.get().equals(range.getDefault()) && damage.get().equals(damage.getDefault())
							&& progression.get() == 1.25D,
					"group reset must use the real defaults and leave a neighboring group unchanged");
			helper.assertTrue(CommonConfigEditor.reset(PROGRESSION).status() == Status.OK
							&& progression.get().equals(progression.getDefault()), "single reset did not use the spec default");
			helper.succeed();
		}
		finally {
			range.set(previousRange);
			damage.set(previousDamage);
			progression.set(previousProgression);
			JojoModConfig.COMMON_SPEC.save();
		}
	}

	/**
	 * A list of decimals written by hand with whole numbers ("resolveLvlPoints = [10, 20]") passes its check, and reads as
	 * decimals: the Resolve levels, the blood per difficulty and the copy synced at login threw ClassCastException on it.
	 */
	@GameTest(template = "empty", templateNamespace = NAMESPACE, timeoutTicks = 30)
	public static void wholeNumbersInADecimalListReadAsDecimals(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<List<?>> points = raw("Stand settings.Stand Progression.resolveLvlPoints");
		ModConfigSpec.ConfigValue<List<?>> blood = raw("Stand settings.maxBloodMultiplier");
		List<?> pointsBefore = points.get();
		List<?> bloodBefore = blood.get();
		try {
			points.set(List.of(10, 20));
			blood.set(List.of(1, 2, 3, 4));
			JojoModConfig.Common common = JojoModConfig.getCommonConfigInstance(false);
			helper.assertTrue(JojoModConfig.getResolveLevelMax(false, 1) == 20.0F, "the second Resolve level's maximum");
			helper.assertTrue(common.maxBloodMultiplier.get().get(2) == 3.0D, "the blood multiplier on Normal");
			helper.assertTrue(new JojoModConfig.Common.SyncedValues(common) != null, "the copy synced at login");
			helper.assertTrue(common.bloodTickDown.get() == common.bloodTickDown.get(),
					"a list read every tick is converted once, not on each read");
		}
		finally {
			points.set(pointsBefore);
			blood.set(bloodBefore);
		}
		helper.succeed();
	}

	private static ConfigEntry entry(List<ConfigEntry> entries, String key) {
		return entries.stream().filter(entry -> entry.key().equals(key)).findFirst().orElseThrow();
	}

	// the real entries a field of this type holds: a value is one, a section of its own (JojoModConfig.BodyScale) each of its values
	private static long values(Class<?> type) {
		if (type == JojoModConfig.ConfigValue.class) return 1;
		if (type.getEnclosingClass() != JojoModConfig.class) return 0;
		return Arrays.stream(type.getFields()).filter(field -> field.getType() == JojoModConfig.ConfigValue.class).count();
	}

	private static Path configPath() {
		return ModConfigs.getModConfigs(JojoMod.MOD_ID).stream()
				.filter(config -> config.getSpec() == JojoModConfig.COMMON_SPEC).findFirst().orElseThrow().getFullPath();
	}

	private static <T> ModConfigSpec.ConfigValue<T> raw(String key) {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of(key.split("\\.")));
	}
}
