package rotp.addons.stone_legacy;

import net.neoforged.neoforge.common.ModConfigSpec;

/** How often this add-on's finds lie in vanilla's chests, in percent. A change counts at once, for every unopened chest. */
public final class StoneLegacyConfig {
    static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue MINESHAFT_FRUIT_CHANCE;
    public static final ModConfigSpec.DoubleValue DESERT_PYRAMID_FRUIT_CHANCE;
    public static final ModConfigSpec.DoubleValue JUNGLE_TEMPLE_FRUIT_CHANCE;
    public static final ModConfigSpec.DoubleValue DUNGEON_FRUIT_CHANCE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        MINESHAFT_FRUIT_CHANCE = builder
                .comment("Percent chance of a Stone Fruit per mineshaft chest.")
                .translation("stone_legacy.configuration.mineshaftFruitChance")
                .defineInRange("mineshaftFruitChance", 5.0D, 0.0D, 100.0D);
        DESERT_PYRAMID_FRUIT_CHANCE = builder
                .comment("Percent chance of a Stone Fruit per desert pyramid chest.")
                .translation("stone_legacy.configuration.desertPyramidFruitChance")
                .defineInRange("desertPyramidFruitChance", 2.0D, 0.0D, 100.0D);
        JUNGLE_TEMPLE_FRUIT_CHANCE = builder
                .comment("Percent chance of a Stone Fruit per jungle temple chest.")
                .translation("stone_legacy.configuration.jungleTempleFruitChance")
                .defineInRange("jungleTempleFruitChance", 6.0D, 0.0D, 100.0D);
        DUNGEON_FRUIT_CHANCE = builder
                .comment("Percent chance of a Stone Fruit per dungeon chest.")
                .translation("stone_legacy.configuration.dungeonFruitChance")
                .defineInRange("dungeonFruitChance", 4.0D, 0.0D, 100.0D);
        SPEC = builder.build();
    }

    private StoneLegacyConfig() {}
}
