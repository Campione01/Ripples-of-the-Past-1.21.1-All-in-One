package rotp.addons.tomboftheboom;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

/** Server settings. Values are read only during gameplay, after the server spec loads. */
public final class IronConfig {
    private static DoubleValue reach;
    static DoubleValue entityGain, ironGain, sandGain, offhandGain, drainDamage;
    static IntValue durability;
    static DoubleValue absorbXp, itemXp, toolXp, uncommon, rare, epic;
    static IntValue radius, refreshTicks;
    static DoubleValue absorptionBonus, coatingBonus, density, slowBase, slowCap, effectiveRange;
    static IntValue arteryTicks;
    static DoubleValue arteryLight, arteryHeavy, arterySaturated, arteryGain;
    static DoubleValue guardRangeFactor, approachSpeed, grindSpeed, grindGain;
    static IntValue grindTicks;

    private IronConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        b.push("ironAbsorption");
        reach = b.defineInRange("reach", 6.0, 0.0, 64.0);
        entityGain = b.comment("Stamina restored only on ticks when the drain damages a living target.")
                .defineInRange("entityStaminaPerTick", 4.5, 0.0, 1000.0);
        ironGain = b.defineInRange("ironBlockStaminaPerTick", 2.5, 0.0, 1000.0);
        sandGain = b.defineInRange("sandStaminaPerTick", 1.5, 0.0, 1000.0);
        offhandGain = b.defineInRange("offhandStaminaPerTick", 2.4, 0.0, 1000.0);
        drainDamage = b.defineInRange("entityDamagePerHit", 2.0, 0.0, 1000.0);
        durability = b.defineInRange("offhandWearPerTick", 1, 0, 1000);
        absorbXp = b.defineInRange("experiencePerStamina", 0.0001, 0.0, 1.0);
        itemXp = b.defineInRange("itemExperiencePerTick", 0.01, 0.0, 1.0);
        toolXp = b.defineInRange("toolExperiencePerDurability", 0.0005, 0.0, 1.0);
        uncommon = b.defineInRange("uncommonToolExperienceFactor", 1.5, 0.0, 10.0);
        rare = b.defineInRange("rareToolExperienceFactor", 2.5, 0.0, 10.0);
        epic = b.defineInRange("epicToolExperienceFactor", 4.0, 0.0, 10.0);
        b.pop();

        b.push("ironSand");
        radius = b.defineInRange("terrainRadius", 8, 1, 16);
        refreshTicks = b.defineInRange("terrainRefreshTicks", 10, 1, 200);
        absorptionBonus = b.defineInRange("absorptionBonus", 0.15, 0.0, 5.0);
        coatingBonus = b.defineInRange("coatingBonus", 0.20, 0.0, 5.0);
        density = b.comment("Slowdown from terrain is this weight times the square root of the source count"
                + " divided by the cube of the terrain radius.")
                .defineInRange("densityWeight", 5.0, 0.0, 100.0);
        slowBase = b.defineInRange("baseSlowdown", 0.15, 0.0, 1.0);
        slowCap = b.defineInRange("maxSlowdown", 0.60, 0.0, 1.0);
        effectiveRange = b.defineInRange("coatingEffectiveRange", 13.0, 0.0, 128.0);
        arteryTicks = b.defineInRange("extractionIntervalTicks", 30, 1, 1200);
        arteryLight = b.defineInRange("lightBloodDamage", 1.0, 0.0, 1000.0);
        arteryHeavy = b.defineInRange("heavyBloodDamage", 1.5, 0.0, 1000.0);
        arterySaturated = b.defineInRange("saturatedBloodDamage", 2.0, 0.0, 1000.0);
        arteryGain = b.defineInRange("staminaPerExtraction", 3.0, 0.0, 1000.0);
        b.pop();

        b.push("disassemblingGuard");
        guardRangeFactor = b.defineInRange("effectiveRangeFactor", 0.5, 0.0, 4.0);
        approachSpeed = b.defineInRange("minimumInwardSpeed", 0.2, 0.0, 10.0);
        grindSpeed = b.defineInRange("velocityFactor", 0.31, 0.0, 1.0);
        grindTicks = b.defineInRange("grindTicks", 10, 1, 1200);
        grindGain = b.defineInRange("staminaPerProjectileTick", 3.0, 0.0, 1000.0);
        b.pop();
    }

    public static double reach() { return reach.get(); }
}
