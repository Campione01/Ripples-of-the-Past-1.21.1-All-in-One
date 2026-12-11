package rotp.addons.tusk;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class TuskConfig {
    private static final int MAX_TICKS = 1728000;
    private static final ModConfigSpec.DoubleValue[] DAMAGE = new ModConfigSpec.DoubleValue[4];
    private static final ModConfigSpec.DoubleValue[] SCRATCH_DAMAGE = new ModConfigSpec.DoubleValue[3];
    private static final ModConfigSpec.DoubleValue[] AIR_SLASH_DAMAGE = new ModConfigSpec.DoubleValue[3];
    private static final ModConfigSpec.IntValue[] COOLDOWN = new ModConfigSpec.IntValue[4];
    private static final ModConfigSpec.IntValue[] HOLE_LIFETIME = new ModConfigSpec.IntValue[4];
    private static final ModConfigSpec.IntValue[] ASSAULT_COOLDOWN = new ModConfigSpec.IntValue[3];
    private static final ModConfigSpec.IntValue HOLE_CONTROL_RANGE;
    private static final ModConfigSpec.IntValue HOLE_CONTROL_COOLDOWN;
    private static final ModConfigSpec.IntValue CAVALRY_HOLE_LIFETIME;
    private static final ModConfigSpec.DoubleValue INFINITE_DAMAGE_CAP;
    private static final ModConfigSpec.BooleanValue TIME_STOP_RESISTANCE;
    public enum EvolutionRoute { MANGA, RESOLVE_ONLY }

    public static final ModConfigSpec.EnumValue<EvolutionRoute> EVOLUTION_ROUTE;
    public static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("act");
        EVOLUTION_ROUTE = builder.comment("MANGA adds the installed Spin and Saint Corpse requirements to Resolve.")
                .defineEnum("evolutionRoute", EvolutionRoute.MANGA);
        builder.pop();
        for (int act = 0; act < 4; act++) {
            builder.push("act" + (act + 1));
            DAMAGE[act] = builder.comment("Nail projectile damage multiplier.")
                    .defineInRange("nailDamageMultiplier", 1.0, 0.0, 1000.0);
            if (act < 3) {
                AIR_SLASH_DAMAGE[act] = builder.comment("Air blade damage multiplier, applied to one fifth of an uncharged nail's damage.")
                        .defineInRange("nailAirSlashDamageMultiplier", 1.0, 0.0, 1000.0);
                SCRATCH_DAMAGE[act] = builder.comment("Nail Scratch damage multiplier, independent of projectile damage.")
                        .defineInRange("nailScratchDamageMultiplier", 1.0 + act * 0.5, 0.0, 1000.0);
            }
            if (act > 0) {
                COOLDOWN[act] = builder.comment("Nail recovery cooldown in ticks.")
                        .defineInRange("nailCooldownTicks", act == 1 ? 1200 : (act + 1) * 50, 1, MAX_TICKS);
                HOLE_LIFETIME[act] = builder.comment("Ordinary and golden surface-hole lifetime in ticks.")
                        .defineInRange("holeLifetimeTicks", act == 1 ? 200 : act == 2 ? 500 : 300, 1, MAX_TICKS);
            }
            builder.pop();
        }
        builder.push("act3");
        HOLE_CONTROL_RANGE = builder.comment("Maximum distance from the body before ACT3 exits hole control.")
                .defineInRange("holeControlRange", 65, 1, 1024);
        HOLE_CONTROL_COOLDOWN = builder.comment("Cooldown after teleporting out of a controlled hole, in ticks.")
                .defineInRange("holeControlCooldownTicks", 120, 0, MAX_TICKS);
        builder.pop();
        builder.push("act4");
        ASSAULT_COOLDOWN[0] = builder.comment("Cooldown in ticks, starting when the advance barrage ends.")
                .defineInRange("advanceBarrageCooldownTicks", 0, 0, MAX_TICKS);
        ASSAULT_COOLDOWN[1] = builder.comment("Mounted Assault cooldown in ticks, starting on use.")
                .defineInRange("mountedAssaultCooldownTicks", 0, 0, MAX_TICKS);
        ASSAULT_COOLDOWN[2] = builder.comment("Execution cooldown in ticks, starting on use.")
                .defineInRange("executionCooldownTicks", 0, 0, MAX_TICKS);
        TIME_STOP_RESISTANCE = builder.comment("Allows ACT4 cavalry to resist another user's time stop.")
                .define("timeStopResistanceEnabled", true);
        CAVALRY_HOLE_LIFETIME = builder.comment("Cavalry-spin surface-hole lifetime in ticks. Zero lasts until impact, recall or cancellation.")
                .defineInRange("cavalryHoleLifetimeTicks", 0, 0, MAX_TICKS);
        INFINITE_DAMAGE_CAP = builder.comment("Maximum damage per Infinite Rotation pulse.")
                .defineInRange("infiniteSpinDamageCap", 200.0, 0.0, 1000000.0);
        builder.pop();
        SPEC = builder.build();
    }

    private TuskConfig() {}

    public static double damage(int act) {
        return DAMAGE[Math.clamp(act, 0, 3)].get();
    }

    public static double scratchDamage(int act) {
        return act >= 0 && act < 3 ? SCRATCH_DAMAGE[act].get() : 0;
    }

    public static double airSlashDamage(int act) {
        return act >= 0 && act < 3 ? AIR_SLASH_DAMAGE[act].get() : 0;
    }

    public static int cooldown(int act) {
        return act > 0 ? COOLDOWN[Math.min(3, act)].get() : 0;
    }

    public static int holeLifetimeTicks(int act) {
        return act > 0 ? HOLE_LIFETIME[Math.min(3, act)].get() : 0;
    }

    public static int cavalryHoleLifetimeTicks() {
        return CAVALRY_HOLE_LIFETIME.get();
    }

    public static int holeControlCooldownTicks() {
        return HOLE_CONTROL_COOLDOWN.get();
    }

    public static int holeControlRange() {
        return HOLE_CONTROL_RANGE.get();
    }

    public static double infiniteSpinDamageCap() {
        return INFINITE_DAMAGE_CAP.get();
    }

    public static int assaultCooldownTicks(int skill) {
        return ASSAULT_COOLDOWN[Math.clamp(skill, 0, 2)].get();
    }

    // Client frames still run while the integrated server has already unloaded its SERVER config.
    public static boolean timeStopResistanceEnabled() {
        return SPEC.isLoaded() && TIME_STOP_RESISTANCE.get();
    }
}
