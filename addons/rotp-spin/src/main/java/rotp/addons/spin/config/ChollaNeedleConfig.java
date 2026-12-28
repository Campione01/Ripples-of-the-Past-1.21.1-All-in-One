package rotp.addons.spin.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import rotp.addons.spin.power.SpinData;
import rotp.addons.spin.power.SpinLessons;

public final class ChollaNeedleConfig {
    public static final int MAX_TRAIL_PARTICLES = 12;
    public static BooleanValue ENABLED;
    public static DoubleValue NEEDLE_DAMAGE;
    public static DoubleValue NEEDLE_SPEED;
    public static DoubleValue NEEDLE_GRAVITY;
    public static IntValue NEEDLE_LIFESPAN;
    public static BooleanValue LESSON_3_ENABLED;
    public static IntValue BONUS_LESSON;
    public static DoubleValue SPEED_MULTIPLIER;
    public static DoubleValue BONUS_DAMAGE;
    public static BooleanValue GOLDEN_ENABLED;
    public static DoubleValue GOLDEN_DAMAGE;
    public static DoubleValue GOLDEN_PIERCE;
    public static BooleanValue SUPER_ENABLED;
    public static DoubleValue SUPER_DAMAGE;
    public static DoubleValue SUPER_PIERCE;
    public static BooleanValue TRAIL_ENABLED;
    public static IntValue TRAIL_PARTICLES;
    public static BooleanValue MASTERY_ENABLED;
    public static IntValue MASTERY_PER_HIT;
    public static IntValue MASTERY_PER_THROW;

    private ChollaNeedleConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        ENABLED = b.comment("Allow Cholla plants and thrown Chollas to fire needles.")
                .define("needlesEnabled", true);
        NEEDLE_DAMAGE = b.comment("Physical damage of a wild needle, independent of flight speed.")
                .defineInRange("needleDamage", 1.5, 0.0, 1000.0);
        NEEDLE_SPEED = b.comment("Initial flight speed in blocks per tick.")
                .defineInRange("needleSpeed", 1.8, 0.1, 10.0);
        NEEDLE_GRAVITY = b.comment("Downward acceleration in blocks per tick squared. Zero gives a flat shot.")
                .defineInRange("needleGravity", 0.015, 0.0, 1.0);
        NEEDLE_LIFESPAN = b.comment("Maximum flight time in ticks.")
                .defineInRange("needleLifespan", 40, 1, 1200);
        LESSON_3_ENABLED = b.comment("Apply the Spin lesson speed and damage bonuses to guided needles.")
                .define("spinLesson3Enabled", true);
        BONUS_LESSON = b.comment("First lesson that improves guided needles.")
                .defineInRange("spinBonusLesson", 3, SpinLessons.FIRST, SpinLessons.MAX);
        SPEED_MULTIPLIER = b.comment("Launch speed multiplier at and above the bonus lesson.")
                .defineInRange("spinLesson3SpeedMult", 1.25, 0.1, 10.0);
        BONUS_DAMAGE = b.comment("Extra damage before the Golden Spin or Super Spin multiplier.")
                .defineInRange("spinLesson3BonusDamage", 0.5, 0.0, 1000.0);
        GOLDEN_ENABLED = b.comment("Enable Golden Spin needle damage, armor piercing, trail and mastery.")
                .define("spinGoldenEnabled", true);
        GOLDEN_DAMAGE = b.comment("Damage multiplier for a calibrated Golden Spin needle.")
                .defineInRange("spinGoldenDamageMult", 1.5, 0.0, 10.0);
        GOLDEN_PIERCE = b.comment("Fraction of armor protection ignored by Golden Spin. Shields still work.")
                .defineInRange("spinGoldenArmorPierce", 0.30, 0.0, 1.0);
        SUPER_ENABLED = b.comment("Enable Super Spin needle bonuses in place of Golden Spin bonuses.")
                .define("spinSuperSpinEnabled", true);
        SUPER_DAMAGE = b.comment("Damage multiplier for a Super Spin needle.")
                .defineInRange("spinSuperSpinDamageMult", 2.0, 0.0, 10.0);
        SUPER_PIERCE = b.comment("Fraction of armor protection ignored by Super Spin. Love Train still intercepts it.")
                .defineInRange("spinSuperSpinArmorPierce", 0.50, 0.0, 1.0);
        TRAIL_ENABLED = b.comment("Show a golden dust trail on Golden Spin and Super Spin needles.")
                .define("goldenTrailEnabled", true);
        TRAIL_PARTICLES = b.comment("Dust particles along each tick of flight. Zero hides the trail.")
                .defineInRange("goldenTrailParticles", 2, 0, MAX_TRAIL_PARTICLES);
        MASTERY_ENABLED = b.comment("Reward successful Golden Spin and Super Spin needle hits with mastery.")
                .define("spinMasteryEnabled", true);
        MASTERY_PER_HIT = b.comment("Mastery points per successful hit on a creature.")
                .defineInRange("spinMasteryPerVolleyHit", 4, 0, 20);
        MASTERY_PER_THROW = b.comment("Total mastery from all Chollas triggered by the same throw.")
                .defineInRange("spinMasteryPerThrowCap", 12, 0, SpinData.MAX_MASTERY);
    }

    public static boolean hasBonus(int lesson) {
        return LESSON_3_ENABLED.get() && lesson >= BONUS_LESSON.get();
    }

    public static double speed(int lesson) {
        return NEEDLE_SPEED.get() * (hasBonus(lesson) ? SPEED_MULTIPLIER.get() : 1.0);
    }
}
