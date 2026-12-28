package rotp.addons.tomboftheboom;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class BloodConfig {
    static IntValue dryTicks, rainTicks, waterTicks, passiveInterval;
    static IntValue maxTier, normalStacks, closeStacks, smearCap;
    static DoubleValue damageThreshold, heavyThreshold, normalRadius, heavyRadius, closeRadius;
    static DoubleValue activeRadius, activeReach, coneDegrees, smearHealthFraction;
    static DoubleValue activeHealth, activeGauge, volleyHealth, volleyGauge, healthReserve;

    private BloodConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        b.push("blood");
        dryTicks = b.defineInRange("dryTicks", 6000, 1, 72000);
        rainTicks = b.defineInRange("rainTicks", 1800, 1, 72000);
        waterTicks = b.defineInRange("waterTicks", 40, 1, 72000);
        maxTier = b.defineInRange("maxTier", 3, 1, 3);
        normalStacks = b.defineInRange("stacksPerHit", 1, 1, 3);
        closeStacks = b.defineInRange("closeHeavyOrActiveStacks", 2, 1, 3);
        closeRadius = b.defineInRange("closeRadius", 2.5, 0.0, 32.0);
        passiveInterval = b.defineInRange("passiveIntervalTicks", 10, 0, 72000);
        damageThreshold = b.defineInRange("minimumDamage", 1.0, 0.01, 1024.0);
        heavyThreshold = b.defineInRange("heavyDamage", 6.0, 0.01, 1024.0);
        normalRadius = b.defineInRange("hurtRadius", 3.5, 0.0, 32.0);
        heavyRadius = b.defineInRange("heavyOrBleedingRadius", 4.5, 0.0, 32.0);
        activeRadius = b.defineInRange("activeRadius", 3.0, 0.0, 32.0);
        activeReach = b.defineInRange("activeConeReach", 5.0, 0.0, 32.0);
        coneDegrees = b.defineInRange("activeConeDegrees", 120.0, 0.0, 360.0);
        smearHealthFraction = b.defineInRange("smearBelowHealthFraction", 0.8, 0.0, 1.0);
        smearCap = b.defineInRange("smearTierCap", 2, 1, 3);
        activeHealth = b.defineInRange("activeHealthCost", 2.0, 0.0, 1024.0);
        activeGauge = b.defineInRange("activeVampireBloodCost", 50.0, 0.0, 10000.0);
        volleyHealth = b.defineInRange("volleyHealthCost", 1.0, 0.0, 1024.0);
        volleyGauge = b.defineInRange("volleyVampireBloodCost", 25.0, 0.0, 10000.0);
        healthReserve = b.defineInRange("minimumHealthAfterPayment", 1.0, 0.01, 1024.0);
        b.pop();
    }
}
