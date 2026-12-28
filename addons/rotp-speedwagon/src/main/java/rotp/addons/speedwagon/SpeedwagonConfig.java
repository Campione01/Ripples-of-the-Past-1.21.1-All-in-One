package rotp.addons.speedwagon;

import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.api.world.StructureSpreadSettings;

public final class SpeedwagonConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue KEEP_SP_ON_DEATH;
    public static final ModConfigSpec.BooleanValue
            INSTRUCTORS_HOUSE_SPAWN;
    public static final ModConfigSpec.IntValue
            INSTRUCTORS_HOUSE_SPACING;
    public static final ModConfigSpec.IntValue
            INSTRUCTORS_HOUSE_SEPARATION;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("Keep Powers After Death");
        KEEP_SP_ON_DEATH = builder
                .translation("rotp_sp.config.keepSpOnDeath")
                .comment(
                        "Keep the Speedwagon non-Stand power after death.")
                .define("keepSpOnDeath", true);
        builder.pop();
        builder.push("Structures Spawn");
        INSTRUCTORS_HOUSE_SPAWN = builder
                .translation(
                        "rotp_sp.config.instructorsHouseSpawn")
                .comment(
                        "Allow new instructor houses to generate.")
                .define("instructorsHouseSpawn", true);
        INSTRUCTORS_HOUSE_SPACING = builder
                .translation(
                        "rotp_sp.config.instructorsHouseSpacingChunks")
                .comment(
                        "At most one house per area of this many chunks a side; larger is rarer.",
                        "Counts for new chunks once the world is reopened.")
                .worldRestart()
                .defineInRange("instructorsHouseSpacingChunks", 64,
                        1, StructureSpreadSettings.MAX_SPACING);
        INSTRUCTORS_HOUSE_SEPARATION = builder
                .translation(
                        "rotp_sp.config.instructorsHouseSeparationChunks")
                .comment(
                        "Minimum distance between two houses, in chunks. "
                                + "At most the spacing minus 1 is used.")
                .worldRestart()
                .defineInRange("instructorsHouseSeparationChunks", 32,
                        0, StructureSpreadSettings.MAX_SPACING - 1);
        builder.pop();
        SPEC = builder.build();
    }

    private SpeedwagonConfig() {}
}
