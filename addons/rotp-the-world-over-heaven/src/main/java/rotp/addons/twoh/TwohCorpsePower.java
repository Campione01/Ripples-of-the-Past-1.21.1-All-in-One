package rotp.addons.twoh;

import net.minecraft.world.entity.LivingEntity;

/** Corpse bonuses for one part count and server configuration. */
public record TwohCorpsePower(int parts, double scale, int fullPowerParts) {
    // Owner, 2026-12-30: nothing caps his strength, each further part adds less than the one before, and the first five
    // the most. The k-th part weighs FIRST - LESS_EACH * k up to MOST_WEIGHT_PARTS, then AFTER / (1 + FADING * (k - 6)).
    private static final int MOST_WEIGHT_PARTS = 5;
    private static final double WEIGHT_FIRST = 1.30;
    private static final double WEIGHT_LESS_EACH = 0.05;
    private static final double WEIGHT_AFTER = 0.90;
    private static final double WEIGHT_FADING = 0.12;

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
    private static final double PASSIVE_SOUL_REDUCTION_PER_PART = 1 / 15.0;
    private static final int BASE_TRACE_TICKS = 60 * TICKS_PER_SECOND;
    private static final int TRACE_TICKS_PER_PART = 10 * TICKS_PER_SECOND;
    private static final double BASE_WHIRLWIND_LIFT = 0.9;
    private static final double WHIRLWIND_LIFT_PER_PART = 0.03;

    public static TwohCorpsePower of(LivingEntity holder) {
        return new TwohCorpsePower(CorpsePower.parts(holder),
                TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE), TwohConfig.value(TwohConfig.FULL_POWER_PARTS));
    }

    /** What so many parts count for wherever each of them adds strength: 0 for none, 5.75 at five, 10.01 at eleven. */
    public static double effectiveParts(int parts) {
        double sum = 0;
        for (int part = 1; part <= parts; part++) {
            sum += part <= MOST_WEIGHT_PARTS ? WEIGHT_FIRST - WEIGHT_LESS_EACH * part
                    : WEIGHT_AFTER / (1 + WEIGHT_FADING * (part - MOST_WEIGHT_PARTS - 1));
        }
        return sum;
    }

    public boolean fullPower() {
        return parts >= fullPowerParts;
    }

    public double scaled(double base, double perPart) {
        return base + perPart * effectiveParts(parts) * scale;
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
        return scaledWhole(BASE_MAX_OVERWRITES_PER_TARGET, OVERWRITES_PER_TARGET_PER_PART);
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
        return fullPower() ? (int) Math.round(BASE_HAZE_TICKS + extraParts() * HAZE_TICKS_PER_EXTRA_PART) : 0;
    }

    public long passiveSoulIntervalTicks(long base) {
        return Math.max(base / 4, Math.round(scaled(base, -base * PASSIVE_SOUL_REDUCTION_PER_PART)));
    }

    public int traceTicks() {
        return scaledWhole(BASE_TRACE_TICKS, TRACE_TICKS_PER_PART);
    }

    public double whirlwindLift() {
        return scaled(BASE_WHIRLWIND_LIFT, WHIRLWIND_LIFT_PER_PART);
    }

    private double extraParts() {
        return Math.max(0, effectiveParts(parts) - effectiveParts(UNSCALED_BONUS_PARTS));
    }

    private int scaledWhole(double base, double perPart) {
        return (int) Math.round(scaled(base, perPart));
    }
}
