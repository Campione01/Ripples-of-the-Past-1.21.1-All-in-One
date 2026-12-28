package rotp.addons.spin.config;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class ChollaWorldgenConfig {
    public static BooleanValue ENABLED;
    public static ConfigValue<List<? extends String>> BIOME_ID_ALLOWLIST;
    public static ConfigValue<List<? extends String>> BIOME_ID_DENYLIST;
    public static IntValue DEVIL_PALM_RADIUS_CHUNKS;
    public static IntValue DEVIL_PALM_PATCHES_MIN;
    public static IntValue DEVIL_PALM_PATCHES_MAX;
    public static IntValue PATCH_RARITY_CHUNKS;
    public static DoubleValue NOISE_THRESHOLD;
    public static IntValue PLANTS_PER_PATCH_MIN;
    public static IntValue PLANTS_PER_PATCH_MAX;
    public static IntValue PATCH_XZ_SPREAD;
    public static IntValue PATCH_Y_SPREAD;
    public static IntValue TRIES;
    public static IntValue MIN_LIGHT;

    private ChollaWorldgenConfig() {}

    public static void define(Builder b) {
        b.push("worldgen");
        ENABLED = b.comment("Generate Cholla patches in new terrain. Reopen the world after changing this switch or the biome lists.")
                .worldRestart().define("worldgenEnabled", true);
        BIOME_ID_ALLOWLIST = b.comment("Additional biome IDs beyond #rotp_spin:has_feature/cholla_cactus.")
                .worldRestart().defineListAllowEmpty("biomeIdAllowlist", List.of(),
                        () -> "example:dry_dunes", ChollaWorldgenConfig::validBiomeId);
        BIOME_ID_DENYLIST = b.comment("Excluded biome IDs. These take priority over both the habitat tag and the allowlist.")
                .worldRestart().defineListAllowEmpty("biomeIdDenylist", List.of(),
                        () -> "example:dry_dunes", ChollaWorldgenConfig::validBiomeId);
        DEVIL_PALM_RADIUS_CHUNKS = b.comment("Maximum distance in chunks from a Devil's Palm to its extra desert patches.",
                        "Zero disables the extra patches. Reopen the world after changing Palm settings.")
                .worldRestart().defineInRange("devilPalmRadiusChunks", 6, 0, 8);
        DEVIL_PALM_PATCHES_MIN = b.comment("Minimum sparse patches selected around a Devil's Palm. Too few suitable desert sites can reduce the actual count below this minimum.")
                .worldRestart().defineInRange("devilPalmPatchesMin", 3, 1, 8);
        DEVIL_PALM_PATCHES_MAX = b.comment("Maximum distinct patches near a Devil's Palm. Values below the minimum use the minimum. A small radius or unsuitable terrain can limit placement.")
                .worldRestart().defineInRange("devilPalmPatchesMax", 5, 1, 8);
        PATCH_RARITY_CHUNKS = b.comment("Outside a Devil's Palm, one seeded attempt per this many eligible chunks on average. Reopen the world to apply.")
                .worldRestart().defineInRange("patchRarityChunks", 4096, 1, 1048576);
        NOISE_THRESHOLD = b.comment("Minimum local noise for the first plant of an ordinary patch. Use -1 to allow any suitable surface.")
                .defineInRange("noiseThreshold", 0.45, -1.0, 1.0);
        PLANTS_PER_PATCH_MIN = b.comment("Minimum plants per patch. Skip sites without enough room.")
                .defineInRange("plantsPerPatchMin", 3, 1, 64);
        PLANTS_PER_PATCH_MAX = b.comment("Maximum plants per patch. A lower value than the minimum uses the minimum.")
                .defineInRange("plantsPerPatchMax", 7, 1, 64);
        PATCH_XZ_SPREAD = b.comment("Horizontal radius in blocks, clipped to the writable decoration area.")
                .defineInRange("patchXzSpread", 10, 1, 128);
        PATCH_Y_SPREAD = b.comment("Maximum height difference in blocks from the first plant.")
                .defineInRange("patchYSpread", 3, 1, 128);
        TRIES = b.comment("Surface columns sampled per ordinary patch, including the search for the first plant.")
                .defineInRange("tries", 32, 1, 128);
        MIN_LIGHT = b.comment("Minimum daylight reaching the surface through foliage. Zero allows unlit sites.")
                .translation("rotp_spin.configuration.cholla_cactus.worldgen.minLight")
                .defineInRange("minLight", 9, 0, 15);
        b.pop();
    }

    /**
     * Takes the settings an opening world has and keeps them while it runs. Without this, get() would keep the first
     * world's until the game closes.
     */
    public static void openWorld() {
        for (ConfigValue<?> value : List.of(ENABLED, BIOME_ID_ALLOWLIST, BIOME_ID_DENYLIST, DEVIL_PALM_RADIUS_CHUNKS,
                DEVIL_PALM_PATCHES_MIN, DEVIL_PALM_PATCHES_MAX, PATCH_RARITY_CHUNKS)) {
            value.clearCache();
            value.get();
        }
    }

    private static boolean validBiomeId(Object entry) {
        return entry instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null;
    }
}
