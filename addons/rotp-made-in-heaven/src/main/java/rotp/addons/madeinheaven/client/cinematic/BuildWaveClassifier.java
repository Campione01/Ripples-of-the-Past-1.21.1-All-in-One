package rotp.addons.madeinheaven.client.cinematic;

import java.util.Collection;
import java.util.Set;

/**
 * Which wave of the formation a block comes with (DESIGN B.2): the terrain wave is what nature made (stone, dirt,
 * sand, ores, natural logs and leaves, plants, fluids, snow and ice), the build wave everything else, so that the land
 * forms first and what was built on it assembles after. Read from the block's id and its block tags, vanilla's and the
 * common ones mods share. Pure: the client asks it through BuildWaveFilter.
 */
public final class BuildWaveClassifier {
    public enum Wave {
        TERRAIN,
        BUILDS
    }

    /** Block tags whose blocks are nature's. */
    public static final Set<String> TERRAIN_TAGS = Set.of(
            "minecraft:base_stone_overworld",
            "minecraft:base_stone_nether",
            "minecraft:overworld_carver_replaceables",
            "minecraft:nether_carver_replaceables",
            "minecraft:dirt",
            "minecraft:sand",
            "minecraft:terracotta",
            "minecraft:coal_ores",
            "minecraft:iron_ores",
            "minecraft:copper_ores",
            "minecraft:gold_ores",
            "minecraft:redstone_ores",
            "minecraft:lapis_ores",
            "minecraft:diamond_ores",
            "minecraft:emerald_ores",
            "minecraft:logs",
            "minecraft:leaves",
            "minecraft:ice",
            "minecraft:snow",
            "minecraft:flowers",
            "minecraft:saplings",
            "minecraft:replaceable",
            "minecraft:replaceable_by_trees",
            "minecraft:nylium",
            "minecraft:wart_blocks",
            "minecraft:coral_blocks",
            "minecraft:corals",
            "minecraft:cave_vines",
            "minecraft:moss_replaceable",
            "minecraft:sculk_replaceable",
            "minecraft:mushroom_grow_block",
            "c:ores",
            "c:stones",
            "c:sands",
            "c:gravels");

    /** Natural blocks no tag above takes. */
    public static final Set<String> TERRAIN_BLOCKS = Set.of(
            "minecraft:grass_block",
            "minecraft:bedrock",
            "minecraft:gravel",
            "minecraft:clay",
            "minecraft:mud",
            "minecraft:moss_block",
            "minecraft:moss_carpet",
            "minecraft:powder_snow",
            "minecraft:magma_block",
            "minecraft:obsidian",
            "minecraft:end_stone",
            "minecraft:glowstone",
            "minecraft:sculk",
            "minecraft:sculk_vein",
            "minecraft:amethyst_block",
            "minecraft:budding_amethyst",
            "minecraft:dripstone_block",
            "minecraft:pointed_dripstone",
            "minecraft:seagrass",
            "minecraft:tall_seagrass",
            "minecraft:kelp",
            "minecraft:kelp_plant",
            "minecraft:sea_pickle",
            "minecraft:lily_pad",
            "minecraft:vine",
            "minecraft:sugar_cane",
            "minecraft:cactus",
            "minecraft:bamboo",
            "minecraft:sweet_berry_bush",
            "minecraft:glow_lichen",
            "minecraft:hanging_roots",
            "minecraft:big_dripleaf",
            "minecraft:big_dripleaf_stem",
            "minecraft:small_dripleaf",
            "minecraft:spore_blossom",
            "minecraft:azalea",
            "minecraft:flowering_azalea",
            "minecraft:brown_mushroom_block",
            "minecraft:red_mushroom_block",
            "minecraft:mushroom_stem",
            "minecraft:brown_mushroom",
            "minecraft:red_mushroom",
            "minecraft:dead_bush",
            "minecraft:pumpkin",
            "minecraft:melon",
            "minecraft:bee_nest");

    private BuildWaveClassifier() {}

    /**
     * @param blockId the block's registry id
     * @param tags the block's tags as ids
     * @param fluid whether the state holds a fluid of its own: water and lava are nature's
     */
    public static Wave classify(String blockId, Collection<String> tags, boolean fluid) {
        if (fluid || TERRAIN_BLOCKS.contains(blockId)) {
            return Wave.TERRAIN;
        }
        for (String tag : tags) {
            if (TERRAIN_TAGS.contains(tag)) {
                return Wave.TERRAIN;
            }
        }
        return Wave.BUILDS;
    }
}
