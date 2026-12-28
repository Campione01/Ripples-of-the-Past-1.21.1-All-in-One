package rotp.addons.tusk;

import java.util.List;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

@EventBusSubscriber(modid = TuskAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TuskConfig {
    private static final int MAX_TICKS = 1728000;
    private static final long NAIL_SETTINGS_VERSION = 1;
    // owner 2026-12-22: every nail costs stamina and grows back in seconds (ACT2 to ACT4 were 1200, 150 and 200, for free)
    private static final int[] COOLDOWN_DEFAULTS = {60, 90, 65, 75};
    private static final int[] OLD_COOLDOWN_DEFAULTS = {0, 1200, 150, 200};
    private static final int[] NAIL_STAMINA_DEFAULTS = {25, 35, 30, 40};
    private static final ModConfigSpec.DoubleValue[] DAMAGE = new ModConfigSpec.DoubleValue[4];
    private static final ModConfigSpec.DoubleValue[] SCRATCH_DAMAGE = new ModConfigSpec.DoubleValue[3];
    private static final ModConfigSpec.DoubleValue[] AIR_SLASH_DAMAGE = new ModConfigSpec.DoubleValue[3];
    private static final ModConfigSpec.LongValue NAIL_SETTINGS;
    private static final ModConfigSpec.IntValue[] COOLDOWN = new ModConfigSpec.IntValue[4];
    private static final ModConfigSpec.IntValue[] NAIL_STAMINA = new ModConfigSpec.IntValue[4];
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
        // A long, because the core's settings page shows no longs: this number is the file's own.
        NAIL_SETTINGS = builder.comment("Set by the mod, leave it as it is.")
                .defineInRange(List.of("nailSettingsVersion"), 0L, 0L, Long.MAX_VALUE);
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
            COOLDOWN[act] = builder.comment("How long a shot nail takes to grow back, in ticks.")
                    .defineInRange("nailCooldownTicks", COOLDOWN_DEFAULTS[act], 1, MAX_TICKS);
            NAIL_STAMINA[act] = builder.comment("Stand stamina each nail shot costs.")
                    .defineInRange("nailStaminaCost", NAIL_STAMINA_DEFAULTS[act], 0, 10000);
            if (act > 0) {
                // owner 2026-12-17: ACT2 160 and ACT3 300 (were 200 and 500)
                HOLE_LIFETIME[act] = builder.comment("Ordinary and golden surface-hole lifetime in ticks.")
                        .defineInRange("holeLifetimeTicks", defaultHoleLifetimeTicks(act), 1, MAX_TICKS);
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

    @SubscribeEvent
    public static void loaded(ModConfigEvent.Loading event) {
        replaceOldNailDefaults(event);
    }

    @SubscribeEvent
    public static void reloaded(ModConfigEvent.Reloading event) {
        replaceOldNailDefaults(event);
    }

    private static void replaceOldNailDefaults(ModConfigEvent event) {
        if (event.getConfig().getSpec() != SPEC || NAIL_SETTINGS.get() >= NAIL_SETTINGS_VERSION) {
            return;
        }
        for (int act = TuskAddon.ACT_2; act <= TuskAddon.ACT_4; act++) {
            if (COOLDOWN[act].get() == OLD_COOLDOWN_DEFAULTS[act]) {
                COOLDOWN[act].set(COOLDOWN_DEFAULTS[act]);
            }
        }
        // Saving posts a reload at once, so the version goes in first.
        NAIL_SETTINGS.set(NAIL_SETTINGS_VERSION);
        SPEC.save();
    }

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
        return COOLDOWN[Math.clamp(act, 0, 3)].get();
    }

    public static int longestCooldown() {
        int longest = 0;
        for (int act = 0; act < COOLDOWN.length; act++) {
            longest = Math.max(longest, cooldown(act));
        }
        return longest;
    }

    public static int nailStamina(int act) {
        int index = Math.clamp(act, 0, 3);
        return SPEC.isLoaded() ? NAIL_STAMINA[index].get() : NAIL_STAMINA_DEFAULTS[index];
    }

    public static int holeLifetimeTicks(int act) {
        return act > 0 ? HOLE_LIFETIME[Math.min(3, act)].get() : 0;
    }

    /** The lifetime a surface hole of the Act has unless the server's file says otherwise. */
    public static int defaultHoleLifetimeTicks(int act) {
        return switch (act) {
            case TuskAddon.ACT_2 -> 160;
            case TuskAddon.ACT_3, TuskAddon.ACT_4 -> 300;
            default -> 0;
        };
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
