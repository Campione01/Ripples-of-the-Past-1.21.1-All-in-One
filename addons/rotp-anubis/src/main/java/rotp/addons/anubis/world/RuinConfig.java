package rotp.addons.anubis.world;

import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.api.world.StructureSpreadSettings;

/**
 * How rare the ruins are. A file of its own beside the server's settings: a world reads its structures before it reads those.
 */
final class RuinConfig {
    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue SPAWN;
    static final ModConfigSpec.IntValue SPACING_CHUNKS;
    static final ModConfigSpec.IntValue SEPARATION_CHUNKS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SPAWN = builder
                .translation("rotp_anubis.config.common.buriedRuinSpawn")
                .comment("Whether small ruins are found in newly explored deserts. The first one somebody comes near holds",
                        "the sword of Anubis, as long as nobody in this world has found it.")
                .define("buriedRuinSpawn", true);
        SPACING_CHUNKS = builder
                .translation("rotp_anubis.config.common.buriedRuinSpacingChunks")
                .comment("At most one ruin per area of this many chunks a side; larger is rarer.",
                        "Counts for new chunks once the world is reopened.")
                .worldRestart()
                .defineInRange("buriedRuinSpacingChunks", 64, 1, StructureSpreadSettings.MAX_SPACING);
        SEPARATION_CHUNKS = builder
                .translation("rotp_anubis.config.common.buriedRuinSeparationChunks")
                .comment("Minimum distance between two ruins, in chunks. At most the spacing minus 1 is used.")
                .worldRestart()
                .defineInRange("buriedRuinSeparationChunks", 20, 0, StructureSpreadSettings.MAX_SPACING - 1);
        SPEC = builder.build();
    }

    private RuinConfig() {}

    /** Any thread: the world's makers ask it too. */
    static boolean spawns() {
        return SPAWN.get();
    }
}
