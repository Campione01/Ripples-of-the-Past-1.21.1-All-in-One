package rotp.addons.spin.config;

import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import rotp.addons.spin.power.SpinLessons;

/** Hand throws have their own trajectory. Plant volleys use ChollaNeedleConfig. */
public final class ChollaThrowConfig {
    public static BooleanValue SPIN;
    public static DoubleValue COST;
    public static IntValue COOLDOWN;
    public static DoubleValue DAMAGE;
    public static DoubleValue SPEED;
    public static DoubleValue GRAVITY;
    public static IntValue LIFETIME;
    public static DoubleValue DAMAGE_GAIN;
    public static DoubleValue SPEED_GAIN;
    public static DoubleValue GRAVITY_DROP;
    public static IntValue LIFE_GAIN;
    private static final IntValue[] PIERCING = new IntValue[SpinLessons.MAX];

    private ChollaThrowConfig() {}

    static void define(Builder b) {
        b.push("hand_throw");
        SPIN = b.comment("Use Spin automatically when the thrower has learned it and has enough energy. Otherwise throw normally.")
                .define("needleThrowSpin", true);
        COST = b.comment("Spin energy per hand-thrown needle. Zero makes Spin throws free. Core Hamon infusion has its own cost.")
                .defineInRange("needleThrowCost", 1.0, 0.0, 10000.0);
        COOLDOWN = b.comment("Ticks between hand throws. Zero removes the cooldown.")
                .defineInRange("needleThrowCooldownTicks", 6, 0, 1200);
        DAMAGE = b.comment("Physical damage of a hand-thrown needle before Spin or Hamon.")
                .defineInRange("needleThrowDamage", 1.0, 0.0, 1000.0);
        SPEED = b.comment("Initial speed of a plain throw in blocks per tick.")
                .defineInRange("needleThrowSpeed", 1.2, 0.1, 10.0);
        GRAVITY = b.comment("Downward acceleration of a plain throw in blocks per tick squared.")
                .defineInRange("needleThrowGravity", 0.045, 0.0, 1.0);
        LIFETIME = b.comment("Flight time in ticks before a plain needle expires.")
                .defineInRange("needleThrowLifetimeTicks", 25, 1, 1200);
        DAMAGE_GAIN = b.comment("Physical damage gained per Spin lesson before the existing Golden Spin multiplier.")
                .defineInRange("needleDamagePerLesson", 0.25, 0.0, 100.0);
        SPEED_GAIN = b.comment("Speed gained per Spin lesson in blocks per tick.")
                .defineInRange("needleSpeedPerLesson", 0.2, 0.0, 10.0);
        GRAVITY_DROP = b.comment("Gravity reduction per Spin lesson. The result cannot go below zero.")
                .defineInRange("needleGravityReductionPerLesson", 0.007, 0.0, 1.0);
        LIFE_GAIN = b.comment("Extra flight ticks per Spin lesson.")
                .defineInRange("needleLifetimePerLesson", 5, 0, 1200);
        for (int i = 0; i < PIERCING.length; i++) {
            PIERCING[i] = b.comment("Additional targets a hand-thrown Spin needle can hit at lesson " + (i + 1)
                            + ". Zero stops the needle at the first target.")
                    .defineInRange("needlePiercingLesson" + (i + 1), 1 + i / 2, 0, 127);
        }
        b.pop();
    }

    public static int piercing(int lesson) {
        return lesson == 0 ? 0 : PIERCING[lesson - 1].get();
    }
}
