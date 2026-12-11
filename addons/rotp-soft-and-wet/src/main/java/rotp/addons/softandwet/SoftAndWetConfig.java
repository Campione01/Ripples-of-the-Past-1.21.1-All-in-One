package rotp.addons.softandwet;

import java.util.EnumMap;
import java.util.Map;
import java.util.Locale;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.softandwet.plunder.PlunderKind;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

public final class SoftAndWetConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue PLUNDER_PLAYERS;
    private static final ModConfigSpec.BooleanValue LIQUIDS_IN_AIR;
    private static final ModConfigSpec.BooleanValue FRICTION_STOPS_JUMP;
    private static final ModConfigSpec.BooleanValue FRICTION_SPARES_OWNER;
    private static final ModConfigSpec.DoubleValue BEYOND_DAMAGE;
    private static final ModConfigSpec.DoubleValue BUBBLE_DAMAGE;
    private static final ModConfigSpec.IntValue BEYOND_COOLDOWN;
    private static final Map<PlunderKind, Durations> DURATIONS = new EnumMap<>(PlunderKind.class);

    static {
        ModConfigSpec.Builder settings = new ModConfigSpec.Builder();
        PLUNDER_PLAYERS = settings.define("plunderOnPlayers", true);
        LIQUIDS_IN_AIR = settings.define("liquidsPlaceInAir", false);
        FRICTION_STOPS_JUMP = settings.define("frictionDirectStopsJumping", true);
        FRICTION_SPARES_OWNER = settings.define("frictionZoneSparesOwner", true);
        BEYOND_DAMAGE = settings.defineInRange("goBeyondDamage", GO_BEYOND_DAMAGE, 0.0, 1024.0);
        BUBBLE_DAMAGE = settings.defineInRange("explosiveBubbleDamage", EXPLOSIVE_BUBBLE_DAMAGE, 0.0, 1024.0);
        BEYOND_COOLDOWN = settings.defineInRange("goBeyondCooldown", GO_BEYOND_COOLDOWN, 0, 72000);
        settings.push("plunderDuration");
        duration(settings, PlunderKind.SIGHT, PLUNDER_SIGHT_PLAYER_TICKS, PLUNDER_SIGHT_MOB_TICKS);
        duration(settings, PlunderKind.FRICTION, PLUNDER_FRICTION_PLAYER_TICKS, PLUNDER_FRICTION_MOB_TICKS);
        duration(settings, PlunderKind.SOUND, PLUNDER_SOUND_PLAYER_TICKS, PLUNDER_SOUND_MOB_TICKS);
        duration(settings, PlunderKind.MOISTURE, PLUNDER_MOISTURE_PLAYER_TICKS, PLUNDER_MOISTURE_MOB_TICKS);
        duration(settings, PlunderKind.OXYGEN, PLUNDER_OXYGEN_PLAYER_TICKS, PLUNDER_OXYGEN_MOB_TICKS);
        duration(settings, PlunderKind.HEAT, PLUNDER_HEAT_PLAYER_TICKS, PLUNDER_HEAT_MOB_TICKS);
        settings.pop();
        SPEC = settings.build();
    }

    private SoftAndWetConfig() {}

    private static void duration(ModConfigSpec.Builder spec, PlunderKind kind, int player, int mob) {
        spec.push(kind.name().toLowerCase(Locale.ROOT));
        ModConfigSpec.IntValue playerTicks = spec.defineInRange("playerTicks", player, 1, PLUNDER_CARRY_TICKS);
        ModConfigSpec.IntValue mobTicks = spec.defineInRange("mobTicks", mob, 1, PLUNDER_CARRY_TICKS);
        DURATIONS.put(kind, new Durations(playerTicks, mobTicks));
        spec.pop();
    }

    public static int duration(PlunderKind kind, boolean player) {
        Durations times = DURATIONS.get(kind);
        return times == null ? PLUNDER_CARRY_TICKS : (player ? times.player() : times.mob()).get();
    }

    public static boolean plunderOnPlayers() { return PLUNDER_PLAYERS.get(); }
    public static boolean liquidsPlaceInAir() { return LIQUIDS_IN_AIR.get(); }
    public static boolean frictionDirectStopsJumping() { return FRICTION_STOPS_JUMP.get(); }
    public static boolean frictionZoneSparesOwner() { return FRICTION_SPARES_OWNER.get(); }
    public static float goBeyondDamage() { return BEYOND_DAMAGE.get().floatValue(); }
    public static float explosiveBubbleDamage() { return BUBBLE_DAMAGE.get().floatValue(); }
    public static int goBeyondCooldown() { return BEYOND_COOLDOWN.get(); }

    private record Durations(ModConfigSpec.IntValue player, ModConfigSpec.IntValue mob) {}
}
