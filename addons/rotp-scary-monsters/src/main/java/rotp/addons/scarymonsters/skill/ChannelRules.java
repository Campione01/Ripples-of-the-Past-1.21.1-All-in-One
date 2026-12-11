package rotp.addons.scarymonsters.skill;

import net.minecraft.util.Mth;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersConfig.ChannelSettings;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;

/**
 * Make Dinosaur's channel by its target's class (owner 2026-11-25, design 0.6.4): the gate a creature must be under,
 * how long the channel lasts, and whether the user must stand still. The numbers are the server's
 * ({@code makeDinosaur.channel} in the config).
 */
public final class ChannelRules {
    /** How the target is held: a creature, an object placed in the world, or one the user carries. */
    public enum Form { CREATURE, PLACED, CARRIED }

    private ChannelRules() {}

    public static ChannelSettings settings(ScaryDinosaurType size) {
        return switch (size) {
            case SMALL -> ScaryMonstersConfig.SMALL_CHANNEL;
            case MEDIUM -> ScaryMonstersConfig.MEDIUM_CHANNEL;
            case LARGE -> ScaryMonstersConfig.LARGE_CHANNEL;
        };
    }

    /** Whether a creature is weak enough: under its size's share of its maximum health (a share of 1: always). */
    public static boolean gateMet(ScaryDinosaurType size, float health, float maxHealth) {
        double gate = settings(size).gate().get();
        return gate >= 1.0D || health < maxHealth * gate;
    }

    /** The channel in ticks: by a creature's remaining health in points, by size for an object. */
    public static int ticks(Form form, ScaryDinosaurType size, float health) {
        ChannelSettings settings = settings(size);
        return switch (form) {
            case CREATURE -> {
                int min = settings.minTicks().get();
                yield Mth.clamp((int) Math.ceil(health * settings.ticksPerHealth().get()), min,
                        Math.max(min, settings.maxTicks().get()));
            }
            case PLACED -> settings.placedTicks().get();
            case CARRIED -> settings.carriedTicks().get();
        };
    }

    /** Whether the user must stand still: a large creature or placed object; a carried one never. */
    public static boolean standStill(Form form, ScaryDinosaurType size) {
        return form != Form.CARRIED && settings(size).standStill().get();
    }
}
