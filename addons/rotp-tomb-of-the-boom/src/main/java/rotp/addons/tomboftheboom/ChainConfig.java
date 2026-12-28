package rotp.addons.tomboftheboom;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/** Server tuning for bindings and the iron sand left behind by a chase. */
public final class ChainConfig {
    private static DoubleValue range;
    static DoubleValue effectiveRange, slack, margin, minSlack, tighten, gain;
    static DoubleValue pull, maxPull, upkeep, experience;
    static DoubleValue pinDepth, pinSlack, chaseSlack, chaseMargin;
    static IntValue pinTicks;
    static IntValue trailTicks, slowTicks;
    static DoubleValue slowdown, trailRadius, trailHeight, maxStride;

    private ChainConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        b.push("ironSandBinding");
        range = b.translation("rotp_tomboftheboom.configuration.ironSandBinding.maxRange").defineInRange("maxRange", 30.0, 0.0, 128.0);
        effectiveRange = b.comment("Full-strength range and maximum separation between endpoints.")
                .translation("rotp_tomboftheboom.configuration.ironSandBinding.effectiveRange").defineInRange("effectiveRange", 19.5, 0.0, 128.0);
        slack = b.defineInRange("safeDistance", 7.0, 0.0, 128.0);
        margin = b.defineInRange("pullThreshold", 3.0, 0.01, 128.0);
        minSlack = b.defineInRange("minimumSafeDistance", 4.0, 0.0, 128.0);
        tighten = b.defineInRange("tighteningPerBloodTier", 1.0, 0.0, 128.0);
        gain = b.defineInRange("pullBonusPerBloodTier", 0.25, 0.0, 2.0);
        pull = b.defineInRange("pullAtThreshold", 0.1, 0.0, 4.0);
        maxPull = b.defineInRange("maxPullBeforeBloodBonus", 0.4, 0.0, 4.0);
        upkeep = b.defineInRange("staminaPerTick", 0.4, 0.0, 1000.0);
        experience = b.defineInRange("experiencePerTautTick", 0.001, 0.0, 1.0);
        pinDepth = b.defineInRange("groundSearchDepth", 4.0, 0.01, 32.0);
        pinSlack = b.defineInRange("pinSafeDistance", 4.0, 0.0, 128.0);
        pinTicks = b.defineInRange("pinTicks", 240, 1, 72000);
        chaseSlack = b.defineInRange("chaseSafeDistance", 2.0, 0.0, 128.0);
        chaseMargin = b.defineInRange("chasePullThreshold", 2.0, 0.01, 128.0);
        b.pop();

        b.push("ironSandTrail");
        trailTicks = b.translation("rotp_tomboftheboom.configuration.ironSandTrail.durationTicks").defineInRange("durationTicks", 80, 1, 1200);
        slowTicks = b.defineInRange("slowdownTicks", 40, 1, 72000);
        slowdown = b.defineInRange("slowdown", 0.25, 0.0, 1.0);
        trailRadius = b.defineInRange("halfWidth", 0.35, 0.01, 4.0);
        trailHeight = b.defineInRange("contactHeight", 0.25, 0.01, 4.0);
        maxStride = b.comment("A larger step starts a separate trail so teleports never draw a bridge.")
                .defineInRange("maxConnectedStride", 2.0, 0.01, 8.0);
        b.pop();
    }

    public static double range() {
        return range.getAsDouble();
    }
}
