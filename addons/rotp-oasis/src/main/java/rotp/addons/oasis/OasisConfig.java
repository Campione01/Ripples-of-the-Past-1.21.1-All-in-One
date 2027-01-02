package rotp.addons.oasis;

import net.neoforged.neoforge.common.ModConfigSpec;

/** What a server may set. Every other number is in {@link OasisSpec}. */
public final class OasisConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue DOMAIN_DURATION_SECONDS;
    private static final ModConfigSpec.BooleanValue BUILDINGS_SINK;
    private static final ModConfigSpec.DoubleValue PUNCH_MELT_CHANCE;
    private static final ModConfigSpec.DoubleValue BARRAGE_MELT_CHANCE;
    private static final ModConfigSpec.DoubleValue EAR_DAMAGE_MIN;
    private static final ModConfigSpec.DoubleValue EAR_DAMAGE_MAX;
    private static final String KEY = "rotp_oasis.configuration.";

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation(KEY + "domain").push("domain");
        DOMAIN_DURATION_SECONDS = builder.comment("How long a Liquefied Domain lasts, in seconds.")
                .translation(KEY + "domain.domainDurationSeconds").defineInRange("domainDurationSeconds", 60, 1, 3600);
        BUILDINGS_SINK = builder.comment("Buildings in a Liquefied Domain sink, and rise again when it ends.")
                .translation(KEY + "domain.buildingsSink").define("buildingsSink", true);
        builder.pop();
        builder.translation(KEY + "melt").push("melt");
        PUNCH_MELT_CHANCE = builder.comment("Chance for a punch to melt its target.")
                .translation(KEY + "melt.punchMeltChance").defineInRange("punchMeltChance", 0.5, 0, 1);
        BARRAGE_MELT_CHANCE = builder.comment("Chance for each hit of a barrage to melt its target.")
                .translation(KEY + "melt.barrageMeltChance").defineInRange("barrageMeltChance", 0.02, 0, 1);
        builder.pop();
        builder.translation(KEY + "weakness").push("weakness");
        EAR_DAMAGE_MIN = builder.comment("Least damage a loud sound does to a wearer in the ground.")
                .translation(KEY + "weakness.earDamageMin").defineInRange("earDamageMin", 15.0, 0, 1000);
        EAR_DAMAGE_MAX = builder.comment("Most damage a loud sound does to a wearer in the ground.")
                .translation(KEY + "weakness.earDamageMax").defineInRange("earDamageMax", 20.0, 0, 1000);
        builder.pop();
        SPEC = builder.build();
    }

    private OasisConfig() {}

    // All of them are asked on a running server only, when a SERVER config is there.

    public static int domainTicks() {
        return DOMAIN_DURATION_SECONDS.get() * 20;
    }

    public static boolean buildingsSink() {
        return BUILDINGS_SINK.get();
    }

    /** @return 0 to 1 */
    public static double punchMeltChance() {
        return PUNCH_MELT_CHANCE.get();
    }

    /** @return 0 to 1, for each hit */
    public static double barrageMeltChance() {
        return BARRAGE_MELT_CHANCE.get();
    }

    public static double earDamageMin() {
        return EAR_DAMAGE_MIN.get();
    }

    /** Never below the least, whatever the file says. */
    public static double earDamageMax() {
        return Math.max(earDamageMin(), EAR_DAMAGE_MAX.get());
    }
}
