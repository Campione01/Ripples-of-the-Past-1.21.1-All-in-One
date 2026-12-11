package rotp.addons.twoh;

import net.minecraft.world.entity.LivingEntity;

/** Corpse bonuses for one part count and server configuration. */
public record TwohCorpsePower(int parts, double scale, int fullPowerParts) {
    private static final int TICKS_PER_SECOND = 20;
    private static final int UNSCALED_BONUS_PARTS = 5;
    private static final int LIGHTNING_BOLTS_PER_PART = 1;
    private static final double LIGHTNING_DAMAGE_PER_PART = 0.5;
    private static final double RED_LIGHTNING_DAMAGE_MULTIPLIER = 1.25;
    private static final double TIME_REDUCTION_PER_PART = 0.03;
    private static final double MIN_TIME_MULTIPLIER = 0.25;
    private static final int BASE_MARK_CAPACITY = 32;
    private static final int MARKS_PER_PART = 4;
    private static final int BASE_MAX_OVERWRITES_PER_TARGET = 8;
    private static final double OVERWRITES_PER_TARGET_PER_PART = 0.5;
    private static final int BASE_REALM_FREE_TICKS = 45 * TICKS_PER_SECOND;
    private static final int REALM_FREE_TICKS_PER_PART = 5 * TICKS_PER_SECOND;
    private static final double BASE_WIND_PRESSURE_REACH = 3.0;
    private static final double WIND_PRESSURE_REACH_PER_PART = 0.5;
    private static final int BASE_HEAVY_POISON_TICKS = 5 * TICKS_PER_SECOND;
    private static final int HEAVY_POISON_TICKS_PER_PART = TICKS_PER_SECOND / 2;
    private static final int BASE_HAZE_TICKS = 4 * TICKS_PER_SECOND;
    private static final int HAZE_TICKS_PER_EXTRA_PART = TICKS_PER_SECOND / 2;
    private static final int BASE_PASSIVE_SOUL_INTERVAL_TICKS = 120 * TICKS_PER_SECOND;
    private static final int MIN_PASSIVE_SOUL_INTERVAL_TICKS = BASE_PASSIVE_SOUL_INTERVAL_TICKS / 4;
    private static final int PASSIVE_SOUL_TICK_REDUCTION_PER_PART = 8 * TICKS_PER_SECOND;
    private static final int BASE_TRACE_TICKS = 60 * TICKS_PER_SECOND;
    private static final int TRACE_TICKS_PER_PART = 10 * TICKS_PER_SECOND;
    private static final double BASE_WHIRLWIND_LIFT = 0.9;
    private static final double WHIRLWIND_LIFT_PER_PART = 0.03;

    public static TwohCorpsePower of(LivingEntity holder) {
        return new TwohCorpsePower(CorpsePower.parts(holder),
                TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE), TwohConfig.value(TwohConfig.FULL_POWER_PARTS));
    }

    public boolean fullPower() {
        return parts >= fullPowerParts;
    }

    public double scaled(double base, double perPart) {
        return base + perPart * parts * scale;
    }

    public int lightningBolts() {
        return scaledWhole(TwohTuning.LIGHTNING_BOLT_COUNT, LIGHTNING_BOLTS_PER_PART);
    }

    public float lightningDamage() {
        double damage = scaled(TwohTuning.LIGHTNING_DAMAGE, LIGHTNING_DAMAGE_PER_PART);
        return (float) (fullPower() ? damage * RED_LIGHTNING_DAMAGE_MULTIPLIER : damage);
    }

    public double cooldownMultiplier() {
        return Math.max(MIN_TIME_MULTIPLIER, scaled(1.0, -TIME_REDUCTION_PER_PART));
    }

    public int cooldownTicks(int base) {
        return (int) Math.round(base * cooldownMultiplier());
    }

    public double overwriteChargeMultiplier() {
        return cooldownMultiplier();
    }

    public int markCapacity() {
        return scaledWhole(BASE_MARK_CAPACITY, MARKS_PER_PART);
    }

    public int maxOverwritesPerTarget() {
        return (int) Math.floor(scaled(BASE_MAX_OVERWRITES_PER_TARGET, OVERWRITES_PER_TARGET_PER_PART));
    }

    public int realmFreeTicks() {
        return scaledWhole(BASE_REALM_FREE_TICKS, REALM_FREE_TICKS_PER_PART);
    }

    public double windPressureReach() {
        return scaled(BASE_WIND_PRESSURE_REACH, WIND_PRESSURE_REACH_PER_PART);
    }

    public int heavyPoisonTicks() {
        return scaledWhole(BASE_HEAVY_POISON_TICKS, HEAVY_POISON_TICKS_PER_PART);
    }

    public double darkFogRadius() {
        return scaled(TwohTuning.DARK_TRAP_RADIUS, TwohTuning.DARK_TRAP_RADIUS_PER_PART);
    }

    public int erosionTicks() {
        return scaledWhole(TwohTuning.EROSION_TICKS, TwohTuning.EROSION_TICKS_PER_PART);
    }

    public int hazeTicks() {
        return fullPower() ? BASE_HAZE_TICKS + extraParts() * HAZE_TICKS_PER_EXTRA_PART : 0;
    }

    public int passiveSoulIntervalTicks() {
        return Math.max(MIN_PASSIVE_SOUL_INTERVAL_TICKS,
                scaledWhole(BASE_PASSIVE_SOUL_INTERVAL_TICKS, -PASSIVE_SOUL_TICK_REDUCTION_PER_PART));
    }

    public int traceTicks() {
        return scaledWhole(BASE_TRACE_TICKS, TRACE_TICKS_PER_PART);
    }

    public double whirlwindLift() {
        return scaled(BASE_WHIRLWIND_LIFT, WHIRLWIND_LIFT_PER_PART);
    }

    private int extraParts() {
        return Math.max(0, parts - UNSCALED_BONUS_PARTS);
    }

    private int scaledWhole(double base, double perPart) {
        return (int) Math.round(scaled(base, perPart));
    }
}
