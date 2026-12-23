package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import rotp.core.JojoModConfig;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Owner: how rare a structure is can be set. A setting counts for the next world opened, so every check loads the structure
 * sets from the data packs again as opening a world does, several times in one run of the game.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StructureRarityGameTests {
	private static final String SECTION = "Structures Spawn";
	private static final long[] SEEDS = {0L, 1L, -20_261_222L, 7_310_773L, Long.MAX_VALUE};

	private StructureRarityGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void hamonTempleRarityFollowsItsSettings(GameTestHelper helper) {
		check(helper, "hamon_temple", "hamonTemple", 64, 32, 139567129);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void meteoriteRarityFollowsItsSettings(GameTestHelper helper) {
		check(helper, "meteorite", "meteorite", 96, 48, 286704381);
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void pillarManTempleRarityFollowsItsSettings(GameTestHelper helper) {
		check(helper, "pillarman_temple", "pillarManTemple", 112, 56, 64023956);
	}

	private static void check(GameTestHelper helper, String set, String name, int spacing, int separation, int salt) {
		ModConfigSpec.ConfigValue<Integer> spacingSetting = setting(helper, name + "SpacingChunks", name + "Spawn", spacing);
		ModConfigSpec.ConfigValue<Integer> separationSetting = setting(helper, name + "SeparationChunks", name + "Spawn", separation);
		RegistryAccess running = helper.getLevel().registryAccess();
		try {
			expect(helper, "at the defaults", nextWorld(helper, set), spacing, separation, salt);
			spacingSetting.set(spacing + 13);
			expect(helper, "spacing changed", nextWorld(helper, set), spacing + 13, separation, salt);
			// a second world in the same run of the game
			spacingSetting.set(300);
			separationSetting.set(150);
			expect(helper, "both changed", nextWorld(helper, set), 300, 150, salt);
			expect(helper, "the running world", placement(running, set), spacing, separation, salt);
			// separation above the spacing, and the densest spacing beside an untouched separation
			spacingSetting.set(5);
			separationSetting.set(4095);
			expect(helper, "separation 4095 with spacing 5", nextWorld(helper, set), 5, 4, salt);
			spacingSetting.set(1);
			separationSetting.set(separation);
			expect(helper, "separation " + separation + " with spacing 1", nextWorld(helper, set), 1, 0, salt);
		}
		finally {
			// setters are memory-only: the config file is never saved here
			spacingSetting.set(spacing);
			separationSetting.set(separation);
		}
		helper.succeed();
	}

	// what a data pack writes into a set of this type: every field of vanilla's random spread, with numbers of its own
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPacksOwnNumbersCountUntilASettingIsChanged(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Integer> spacingSetting = setting(helper, "meteoriteSpacingChunks", "meteoriteSpawn", 96);
		JsonObject pack = JsonParser.parseString("""
				{"spacing": 55, "separation": 10, "spread_type": "triangular", "salt": 7, "locate_offset": [9, 0, 9],
				"frequency": 0.5, "frequency_reduction_method": "legacy_type_2",
				"exclusion_zone": {"other_set": "minecraft:villages", "chunk_count": 4}}""").getAsJsonObject();
		try {
			expectSame(helper, "at the defaults", configured(helper, pack, "meteorite"), random(helper, pack));
			expectSame(helper, "unknown settings", configured(helper, pack, "no_such_settings"), random(helper, pack));
			spacingSetting.set(120);
			JsonObject changed = pack.deepCopy();
			changed.addProperty("spacing", 120);
			changed.addProperty("separation", 48);
			expectSame(helper, "spacing changed", configured(helper, pack, "meteorite"), random(helper, changed));
			expectSame(helper, "other structure's setting changed", configured(helper, pack, "hamon_temple"), random(helper, pack));
		}
		finally {
			spacingSetting.set(96);
		}
		helper.succeed();
	}

	private static ModConfigSpec.ConfigValue<Integer> setting(GameTestHelper helper, String key, String enabledBy, int today) {
		ModConfigSpec.ConfigValue<Integer> setting = JojoModConfig.COMMON_SPEC.getValues().get(List.of(SECTION, key));
		helper.assertTrue(setting != null, "Missing common config entry " + SECTION + "." + key);
		helper.assertTrue(setting.getDefault() == today && setting.getRaw() == today,
				key + " must start at today's " + today + ", is " + setting.getRaw());
		helper.assertTrue(setting.getSpec().restartType() == ModConfigSpec.RestartType.WORLD,
				key + " must tell the player that it waits for the world to be reopened");
		helper.assertTrue((SECTION + "." + enabledBy).equals(ConfigWidgetRules.enabledBy(SECTION + "." + key)),
				key + " does nothing with " + enabledBy + " off, and its row must say so");
		return setting;
	}

	/** The structure set as the next world opened in this run of the game has it. */
	private static RandomSpreadStructurePlacement nextWorld(GameTestHelper helper, String set) {
		return placement(RegistryDataLoader.load(helper.getLevel().getServer().getResourceManager(), helper.getLevel().registryAccess(),
				List.of(new RegistryDataLoader.RegistryData<>(Registries.STRUCTURE_SET, StructureSet.DIRECT_CODEC, false))), set);
	}

	private static RandomSpreadStructurePlacement placement(RegistryAccess registries, String set) {
		return (RandomSpreadStructurePlacement) registries.registryOrThrow(Registries.STRUCTURE_SET)
				.getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, JojoMod.resLoc(set))).placement();
	}

	private static RandomSpreadStructurePlacement configured(GameTestHelper helper, JsonObject fields, String settings) {
		JsonObject json = fields.deepCopy();
		json.addProperty("type", "jojo_ripples:configured_spread");
		json.addProperty("settings", "jojo_ripples:" + settings);
		return parse(helper, json);
	}

	private static RandomSpreadStructurePlacement random(GameTestHelper helper, JsonObject fields) {
		JsonObject json = fields.deepCopy();
		json.addProperty("type", "minecraft:random_spread");
		return parse(helper, json);
	}

	private static RandomSpreadStructurePlacement parse(GameTestHelper helper, JsonObject json) {
		return (RandomSpreadStructurePlacement) StructurePlacement.CODEC
				.parse(RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess()), json).getOrThrow();
	}

	private static void expect(GameTestHelper helper, String when, RandomSpreadStructurePlacement actual,
			int spacing, int separation, int salt) {
		expectSame(helper, when, actual, new RandomSpreadStructurePlacement(spacing, separation, RandomSpreadType.LINEAR, salt));
	}

	/** The same chunks as vanilla's random spread: the candidate of every cell, and what chunk generation asks of it. */
	private static void expectSame(GameTestHelper helper, String when, RandomSpreadStructurePlacement actual,
			RandomSpreadStructurePlacement expected) {
		helper.assertTrue(actual.spacing() == expected.spacing() && actual.separation() == expected.separation(),
				when + ": spacing and separation " + actual.spacing() + "/" + actual.separation()
						+ ", expected " + expected.spacing() + "/" + expected.separation());
		ServerChunkCache chunks = helper.getLevel().getChunkSource();
		for (long seed : SEEDS) {
			ChunkGeneratorStructureState state = ChunkGeneratorStructureState.createForFlat(chunks.randomState(), seed,
					chunks.getGenerator().getBiomeSource(), Stream.empty());
			List<ChunkPos> candidates = candidates(expected, seed);
			helper.assertTrue(candidates.equals(candidates(actual, seed)), when + ": other positions with seed " + seed);
			for (ChunkPos chunk : candidates) {
				helper.assertTrue(actual.isStructureChunk(state, chunk.x, chunk.z) == expected.isStructureChunk(state, chunk.x, chunk.z)
						&& actual.getLocatePos(chunk).equals(expected.getLocatePos(chunk)),
						when + ": another answer for chunk " + chunk + " with seed " + seed);
			}
		}
	}

	private static List<ChunkPos> candidates(RandomSpreadStructurePlacement placement, long seed) {
		List<ChunkPos> candidates = new ArrayList<>();
		for (int cellX = -4; cellX < 4; cellX++) {
			for (int cellZ = -4; cellZ < 4; cellZ++) {
				candidates.add(placement.getPotentialStructureChunk(seed, cellX * placement.spacing(), cellZ * placement.spacing()));
			}
		}
		return candidates;
	}
}
