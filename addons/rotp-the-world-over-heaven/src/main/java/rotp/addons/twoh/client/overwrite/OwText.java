package rotp.addons.twoh.client.overwrite;

import java.util.Locale;
import java.util.Map;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;

import net.minecraft.resources.ResourceLocation;

/**
 * Numbers and small decisions the overwrite screens and HUD share, kept free of rendering so they can be checked on
 * their own: soul counts, how long ago, the overtime countdown, the quick wheel's sectors, the book's pixel scale.
 */
public final class OwText {
    private OwText() {}

    /** Our operations' icons by their file id (server brief 8.3); anything else shows its group's icon. */
    private static final Map<String, String> OP_ICONS = Map.ofEntries(
            Map.entry("harm", "harm"), Map.entry("heal", "heal"), Map.entry("restore_full", "full_restore"),
            Map.entry("cleanse", "cleanse"), Map.entry("purge", "strip"),
            Map.entry("effect_beneficial", "grant_effect"), Map.entry("effect_hostile", "grant_effect"),
            Map.entry("undying", "undying"), Map.entry("attr/max_health", "max_health"),
            Map.entry("attr/attack_damage", "attack_damage"), Map.entry("attr/movement_speed", "movement_speed"),
            Map.entry("attr/armor", "armor"), Map.entry("attr/knockback_resistance", "knockback_resistance"),
            Map.entry("attr/attack_speed", "attack_speed"), Map.entry("attr/scale", "size"),
            Map.entry("attr/gravity", "gravity"), Map.entry("attr/jump_strength", "jump"),
            Map.entry("attr/step_height", "jump"), Map.entry("attr/safe_fall_distance", "jump"),
            Map.entry("attr/interaction_range", "reach"), Map.entry("will_ally", "submit"),
            Map.entry("will_pacify", "truce"), Map.entry("will_enrage", "incite"), Map.entry("will_forbid", "forbid"),
            Map.entry("will_stop", "stillness"), Map.entry("pos_pull", "summon"), Map.entry("pos_swap", "swap"),
            Map.entry("pos_banish", "banish"), Map.entry("erase", "erase"), Map.entry("revive", "revive"),
            Map.entry("recall_stand", "recall_stand"), Map.entry("negate_self", "negate_self"),
            Map.entry("negate_field", "negation_field"), Map.entry("restore_truth", "restore_truth"),
            // the v2.3 / v2.4 sprites (tools\overwrite_icons_w24.py), wired with the v3 batch (2026-11-27)
            Map.entry("set_health", "set_health"), Map.entry("attr_set", "attr_set"),
            Map.entry("set_absorption", "absorption"), Map.entry("set_food", "food"),
            Map.entry("set_saturation", "food"), Map.entry("set_air", "air"), Map.entry("set_xp", "xp"),
            Map.entry("set_fire", "fire"), Map.entry("set_freeze", "freeze"), Map.entry("fist_erase", "fist_erase"),
            Map.entry("form", "morph"), Map.entry("seal_ability", "seal_all"),
            // the marked Stand's seal (round 5 candidate, wave 4); the time flow (TWOH-TIMEFLOW-UI hub patch)
            Map.entry("seal_all", "seal_all"), Map.entry("time_flow", "time_flow"),
            // the attribute editor (round 36)
            Map.entry("attr_percent", "attr_percent"), Map.entry("attr_toggle", "attr_toggle"),
            Map.entry("curios_slots", "curios_slots"), Map.entry("growth", "growth"),
            // the individual time speed (round 38)
            Map.entry("individual_time", "individual_time"),
            // the Saint's Corpse's writes
            Map.entry("corpse_erosion_handover", "corpse_erosion_handover"),
            Map.entry("corpse_force_unslot", "corpse_force_unslot"),
            Map.entry("corpse_passive_suppression", "corpse_passive_suppression"),
            Map.entry("corpse_rearrangement", "corpse_rearrangement"),
            Map.entry("corpse_resonance_pull", "corpse_resonance_pull"),
            Map.entry("corpse_visibility", "corpse_visibility"));

    public static ResourceLocation opIcon(OpDef op) {
        String own = TheWorldOverHeavenAddon.MOD_ID.equals(op.id().getNamespace()) ? OP_ICONS.get(op.id().getPath())
                : null;
        return own != null ? OwCodes.sprite("op/" + own) : op.group().sprite();
    }

    /** The disabled-Stand icon for the forbid operation when its option is the Stand. */
    public static ResourceLocation optionIcon(OpDef op, String option) {
        if ("stand".equals(option) && "will_forbid".equals(op.id().getPath())) {
            return OwCodes.sprite("op/disable_stand");
        }
        return opIcon(op);
    }

    // ---------------------------------------------------------------------------------------------- numbers
    /** Souls in full to nine digits (brief 14); beyond, in billions with two decimals. */
    public static String souls(long value) {
        if (value >= 1_000_000_000L || value <= -1_000_000_000L) {
            return String.format(Locale.ROOT, "%.2fB", value / 1_000_000_000.0);
        }
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** A price, or an em dash when the client cannot price it yet. */
    public static String price(long value) {
        return value < 0 ? "—" : souls(value);
    }

    public static long saturatedAdd(long a, long b) {
        long r = a + b;
        return ((a ^ r) & (b ^ r)) < 0 ? Long.MAX_VALUE : r;
    }

    /** One decimal, as the page shows distances and charge seconds. */
    public static String oneDecimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /** The charge the server asks for a cost, used only until the shared cost class tells the client (design 7.3). */
    public static int fallbackChargeTicks(long cost) {
        if (cost < 0) {
            return -1;
        }
        return (int) Math.max(20, Math.min(160, Math.round(20 + 3 * Math.sqrt(cost))));
    }

    // ---------------------------------------------------------------------------------------------- time
    /** How long ago, in the largest whole unit: [unit key suffix, count]; units s, m, h, d. */
    public static Object[] ago(long seconds) {
        long s = Math.max(0, seconds);
        if (s < 60) {
            return new Object[] {"s", s};
        }
        if (s < 3600) {
            return new Object[] {"m", s / 60};
        }
        if (s < 86400) {
            return new Object[] {"h", s / 3600};
        }
        return new Object[] {"d", s / 86400};
    }

    /** Seconds ago now: the server's value plus the time since it arrived (it keeps ticking on the client). */
    public static long secondsAgo(long secondsAgoThen, long receivedAt, long now) {
        return secondsAgoThen + Math.max(0, now - receivedAt) / 20;
    }

    // ---------------------------------------------------------------------------------------------- overtime
    /**
     * The doubling countdown: one segment per second of the period, lit for each second still to go, so the row empties
     * toward the doubling. A flat rate (period 0) has none.
     */
    public static int segmentsLit(int secondsToDoubling, int period) {
        if (period <= 0) {
            return 0;
        }
        return Math.max(0, Math.min(period, secondsToDoubling));
    }

    /** From the soul payload's countdown in ticks: the seconds still to go, rounded up. */
    public static int secondsFromTicks(int ticks) {
        return ticks < 0 ? -1 : (ticks + 19) / 20;
    }

    /** The last second before a doubling blinks, two hard steps a second. */
    public static boolean blinkOff(int secondsToDoubling, long gameTime) {
        return secondsToDoubling == 1 && gameTime / 5 % 2 == 1;
    }

    // ---------------------------------------------------------------------------------------------- the wheel
    /**
     * The quick wheel's sector under a point, as the core's selection wheel counts them: from the top, counter-clockwise,
     * {@code n} equal sectors; -1 inside the hub or outside the rim.
     */
    public static int wheelSector(double dx, double dy, double hub, double rim, int n) {
        double r = Math.sqrt(dx * dx + dy * dy);
        if (n <= 0 || r < hub || r > rim) {
            return -1;
        }
        double angle = Math.atan2(dx, -dy);
        angle = 2 * Math.PI - angle;
        angle %= 2 * Math.PI;
        if (angle < 0) {
            angle += 2 * Math.PI;
        }
        int sector = (int) Math.floor(n * angle / (2 * Math.PI));
        return Math.min(n - 1, Math.max(0, sector));
    }

    /** The centre of sector {@code i}, as {x, y} offsets from the wheel's centre (core AbilitySelectionWheel). */
    public static double[] wheelSectorCentre(int i, int n, double distance) {
        double angle = 2 * Math.PI - (i + 0.5) * 2 * Math.PI / n;
        return new double[] {Math.sin(angle) * distance, -Math.cos(angle) * distance};
    }

    // ---------------------------------------------------------------------------------------------- the book
    /** Screen pixels per book unit: the largest whole number that fits the window and does not pass the GUI scale. */
    public static int bookUnit(int windowW, int windowH, double guiScale, int bookW, int bookH) {
        int fit = Math.min((windowW - 16) / bookW, (windowH - 16) / bookH);
        return Math.max(1, Math.min(fit, (int) Math.floor(guiScale)));
    }
}
