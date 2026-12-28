package rotp.addons.waytoheaven;

import net.neoforged.neoforge.common.ModConfigSpec;

/** How often this add-on's finds lie in vanilla's chests, in percent. A change counts at once, for every unopened chest. */
public final class WayToHeavenConfig {
    static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue DESERT_PYRAMID_BONE_CHANCE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        DESERT_PYRAMID_BONE_CHANCE = builder
                .comment("Percent chance of DIO's Bone per desert pyramid chest.")
                .translation("rotp_waytoheaven.configuration.desertPyramidBoneChance")
                .defineInRange("desertPyramidBoneChance", 10.0D, 0.0D, 100.0D);
        SPEC = builder.build();
    }

    private WayToHeavenConfig() {}
}
