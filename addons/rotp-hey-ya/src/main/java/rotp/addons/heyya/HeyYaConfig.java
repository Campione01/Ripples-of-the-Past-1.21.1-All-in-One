package rotp.addons.heyya;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class HeyYaConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue HEALTH_PERCENT;
    public static final ModConfigSpec.IntValue INVULNERABILITY_TICKS;
    public static final ModConfigSpec.IntValue COOLDOWN_TICKS;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("miracleSave");
        HEALTH_PERCENT = builder.comment("Percentage of maximum health remaining after a rescue.")
                .translation("rotp_heyya.configuration.miracleSave.healthPercent")
                .defineInRange("healthPercent", 10, 1, 100);
        INVULNERABILITY_TICKS = builder.comment("Protection after a rescue in game ticks (20 per second).")
                .translation("rotp_heyya.configuration.miracleSave.invulnerabilityTicks")
                .defineInRange("invulnerabilityTicks", 20, 0, Integer.MAX_VALUE);
        COOLDOWN_TICKS = builder.comment("Time between rescues in game ticks (20 per second).")
                .translation("rotp_heyya.configuration.miracleSave.cooldownTicks")
                .defineInRange("cooldownTicks", 4000, 0, Integer.MAX_VALUE);
        builder.pop();
        SPEC = builder.build();
    }

    private HeyYaConfig() {}
}
