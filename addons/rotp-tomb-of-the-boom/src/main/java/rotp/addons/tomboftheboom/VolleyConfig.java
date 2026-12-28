package rotp.addons.tomboftheboom;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/** Shared flight settings for dry and blood-laced iron sand. */
public final class VolleyConfig {
    private static DoubleValue range;
    static IntValue count;
    static DoubleValue fanDegrees, speed, gravity, damage, knockback;
    static DoubleValue seekRadius, turnDegrees;

    private VolleyConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        b.push("ironSandVolley");
        count = b.defineInRange("shards", 5, 1, 32);
        fanDegrees = b.comment("Full angle between the two outer needles.")
                .defineInRange("fanDegrees", 12.0, 0.0, 180.0);
        speed = b.defineInRange("speed", 1.8, 0.1, 3.9);
        gravity = b.defineInRange("gravity", 0.03, 0.0, 1.0);
        range = b.translation("rotp_tomboftheboom.configuration.ironSandVolley.range").defineInRange("range", 18.0, 1.0, 128.0);
        damage = b.defineInRange("damagePerShard", 2.5, 0.0, 1024.0);
        knockback = b.defineInRange("knockbackMultiplier", 0.1, 0.0, 10.0);
        seekRadius = b.defineInRange("bloodSeekRadius", 8.0, 0.0, 32.0);
        turnDegrees = b.defineInRange("bloodTurnDegreesPerTick", 6.0, 0.0, 90.0);
        b.pop();
    }

    public static double range() {
        return range.get();
    }
}
