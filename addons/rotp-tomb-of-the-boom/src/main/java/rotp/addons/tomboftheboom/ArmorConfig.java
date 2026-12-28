package rotp.addons.tomboftheboom;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings shared by the cast, damage and targeting hooks. */
public final class ArmorConfig {
    private static ModConfigSpec.DoubleValue bladeRange;
    private static ModConfigSpec.DoubleValue bloodRange;
    static ModConfigSpec.IntValue bladeDuration;
    static ModConfigSpec.IntValue contactInterval;
    static ModConfigSpec.DoubleValue contactReach;
    static ModConfigSpec.DoubleValue contactDamage;
    static ModConfigSpec.DoubleValue burstDamage;
    static ModConfigSpec.DoubleValue burstPerTier;
    static ModConfigSpec.DoubleValue reflection;
    static ModConfigSpec.DoubleValue shellReduction;
    static ModConfigSpec.DoubleValue maskDurability;
    static ModConfigSpec.DoubleValue detectionReduction;
    static ModConfigSpec.DoubleValue resolveBonus;
    static ModConfigSpec.DoubleValue castExperience;
    static ModConfigSpec.DoubleValue contactExperience;
    static ModConfigSpec.DoubleValue disguiseExperience;
    static ModConfigSpec.DoubleValue disguiseTickExperience;

    private ArmorConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        b.push("blademail");
        bladeRange = b.translation("rotp_tomboftheboom.configuration.blademail.range").defineInRange("range", 10.0, 0.0, 128.0);
        bloodRange = b.defineInRange("bloodRange", 14.0, 0.0, 128.0);
        bladeDuration = b.translation("rotp_tomboftheboom.configuration.blademail.durationTicks").defineInRange("durationTicks", 200, 1, 72000);
        contactInterval = b.defineInRange("contactIntervalTicks", 10, 1, 72000);
        contactReach = b.defineInRange("contactReach", 0.4, 0.0, 8.0);
        contactDamage = b.defineInRange("contactDamage", 2.5, 0.0, 1024.0);
        burstDamage = b.defineInRange("burstDamage", 4.0, 0.0, 1024.0);
        burstPerTier = b.defineInRange("burstPerBloodTier", 1.0, 0.0, 1024.0);
        reflection = b.defineInRange("meleeReflection", 0.25, 0.0, 1.0);
        shellReduction = b.defineInRange("selfDamageReduction", 0.2, 0.0, 1.0);
        castExperience = b.translation("rotp_tomboftheboom.configuration.blademail.castExperience").defineInRange("castExperience", 0.005, 0.0, 1.0);
        contactExperience = b.defineInRange("contactExperience", 0.03, 0.0, 1.0);
        b.pop();
        b.push("disguise");
        maskDurability = b.defineInRange("breakDamage", 10.0, 0.01, 1024.0);
        detectionReduction = b.defineInRange("hostileDetectionReduction", 0.6, 0.0, 1.0);
        resolveBonus = b.defineInRange("resolveBonus", 0.0, 0.0, 100.0);
        disguiseExperience = b.translation("rotp_tomboftheboom.configuration.disguise.castExperience").defineInRange("castExperience", 0.00001, 0.0, 1.0);
        disguiseTickExperience = b.defineInRange("tickExperience", 0.00005, 0.0, 1.0);
        b.pop();
    }

    public static double bladeRange(boolean bloody) {
        return (bloody ? bloodRange : bladeRange).getAsDouble();
    }
}
