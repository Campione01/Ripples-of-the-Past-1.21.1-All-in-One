package rotp.addons.ultimate_lifeform.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class UltimateLifeformConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue SKY_LAUNCH_ENERGY_PERCENT;
    public static final ModConfigSpec.DoubleValue ESSENCE_DROP_CHANCE;
    public static final ModConfigSpec.DoubleValue SIZE_RECOVERY_RATE_PER_SECOND;
    public static final ModConfigSpec.DoubleValue SIZE_RECOVERY_ENERGY_PER_SECOND;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("global");
        SKY_LAUNCH_ENERGY_PERCENT = builder
                .comment("Maximum energy percentage for explosion sky launch.")
                .defineInRange("skyLaunchEnergyPercent", 25, 1, 100);
        ESSENCE_DROP_CHANCE = builder
                .comment("Independent chance for each essence on a non-kept Ultimate Lifeform death.")
                .defineInRange("ulfEssenceDropPercent", 0.3D, 0.0D, 1.0D);
        SIZE_RECOVERY_RATE_PER_SECOND = builder
                .comment("Body scale restored toward natural size per second. Zero disables recovery.")
                .defineInRange("sizeRecoveryRatePerSecond", 0.025D, 0.0D, 0.5D);
        SIZE_RECOVERY_ENERGY_PER_SECOND = builder
                .comment("Energy spent per second of size recovery, charged only on successful steps.")
                .defineInRange("sizeRecoveryEnergyPerSecond", 40.0D, 0.0D, 1000.0D);
        builder.pop();
        SPEC = builder.build();
    }

    private UltimateLifeformConfig() {}
}
