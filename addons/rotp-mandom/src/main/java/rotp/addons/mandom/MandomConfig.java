package rotp.addons.mandom;

import net.neoforged.neoforge.common.ModConfigSpec;

/** How often this add-on's finds lie in vanilla's chests, in percent. A change counts at once, for every unopened chest. */
public final class MandomConfig {
    static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue OUTPOST_CLOCK_CHANCE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        OUTPOST_CLOCK_CHANCE = builder
                .comment("Percent chance of a Ringo Clock per pillager outpost chest.")
                .translation("rotp_mandom.configuration.outpostClockChance")
                .defineInRange("outpostClockChance", 30.0D, 0.0D, 100.0D);
        SPEC = builder.build();
    }

    private MandomConfig() {}
}
