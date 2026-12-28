package rotp.addons.spin.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class ChollaHarvestConfig {
    public static BooleanValue CONTACT_ENABLED;
    public static DoubleValue CONTACT_MIN_SPEED;
    public static DoubleValue CONTACT_DAMAGE_MIN;
    public static DoubleValue CONTACT_DAMAGE_PER_SPEED;
    public static DoubleValue CONTACT_DAMAGE_MAX;
    public static IntValue CONTACT_SLOWNESS_TICKS;
    public static BooleanValue ALLOW_SHEARS_HARVEST;
    public static BooleanValue ALLOW_SILK_TOUCH_HARVEST;
    public static BooleanValue ALLOW_SPIN_HARVEST;
    public static DoubleValue SPIN_HARVEST_COST;
    public static DoubleValue BREAK_DAMAGE;
    public static IntValue RECOIL_NEEDLES;
    public static IntValue BONE_MEAL_REGROW_NEEDLES;
    public static IntValue BREAKDOWN_NEEDLES;
    public static IntValue SHEAR_NEEDLES;
    public static IntValue SHEAR_WEAR;

    private ChollaHarvestConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        CONTACT_ENABLED = b.comment("Armed chollas hurt and snag moving entities inside the plant.")
                .define("contactEnabled", true);
        CONTACT_MIN_SPEED = b.comment("Minimum movement speed in blocks per tick for contact effects.")
                .defineInRange("contactMinSpeed", 0.003, 0.0, 10.0);
        CONTACT_DAMAGE_MIN = b.comment("Base cactus damage before adding the speed bonus.")
                .defineInRange("contactDamageMin", 1.0, 0.0, 20.0);
        CONTACT_DAMAGE_PER_SPEED = b.comment("Extra damage per block per tick of movement.")
                .defineInRange("contactDamagePerSpeed", 3.0, 0.0, 20.0);
        CONTACT_DAMAGE_MAX = b.comment("Contact damage cap. Zero disables damage independently of slowness.")
                .defineInRange("contactDamageMax", 4.0, 0.0, 20.0);
        CONTACT_SLOWNESS_TICKS = b.comment("Duration of Slowness I on contact. Zero disables snagging.")
                .defineInRange("contactSlownessTicks", 20, 0, 200);
        ALLOW_SHEARS_HARVEST = b.comment("Shears can harvest an intact cholla without retaliation.")
                .define("allowShearsHarvest", true);
        ALLOW_SILK_TOUCH_HARVEST = b.comment("Silk Touch can harvest an intact cholla without retaliation.")
                .define("allowSilkTouchHarvest", true);
        ALLOW_SPIN_HARVEST = b.comment("Unexpected Uses lets the player harvest a cholla by using a steel ball.")
                .define("allowSpinHarvest", true);
        SPIN_HARVEST_COST = b.comment("Spin energy spent per successful steel ball harvest.")
                .defineInRange("spinHarvestCost", 1.0, 0.0, 1000.0);
        BREAK_DAMAGE = b.comment("Prick damage for breaking an armed plant without a safe tool. Zero disables it.")
                .defineInRange("breakDamage", 1.0, 0.0, 20.0);
        RECOIL_NEEDLES = b.comment("Parting needles fired on an unsafe break. Zero disables the burst.")
                .defineInRange("recoilNeedles", 3, 0, 64);
        BONE_MEAL_REGROW_NEEDLES = b.comment("Needles restored by one bone meal. Zero disables bone meal.")
                .defineInRange("boneMealRegrowNeedles", 6, 0, 64);
        BREAKDOWN_NEEDLES = b.comment("Loose needles crafted from one harvested cholla. Zero disables the recipe.")
                .defineInRange("breakdownNeedles", 8, 0, 64);
        SHEAR_NEEDLES = b.comment("Maximum needles clipped from a planted cholla per use of shears. Zero disables clipping.")
                .defineInRange("shearNeedles", 3, 0, 64);
        SHEAR_WEAR = b.comment("Shears durability used per successful clipping. Zero prevents wear.")
                .defineInRange("shearDurabilityCost", 1, 0, 238);
    }
}
