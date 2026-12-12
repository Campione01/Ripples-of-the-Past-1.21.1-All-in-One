package rotp.core.api.stand;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/** The target's multiplier for finite harmful Stand effects and Stand-driven progress. */
public final class StandEffectResistanceEvent extends Event {
    private final LivingEntity target;
    private double multiplier = 1.0D;

    private StandEffectResistanceEvent(LivingEntity target) {
        this.target = target;
    }

    public LivingEntity target() {
        return target;
    }

    /** Combines a positive resistance factor of at most one with the target's other factors. */
    public void multiply(double factor) {
        if (!(factor > 0.0D && factor <= 1.0D)) {
            throw new IllegalArgumentException("A Stand effect resistance factor must be in (0, 1]");
        }
        multiplier *= factor;
    }

    public static double multiplier(LivingEntity target) {
        return NeoForge.EVENT_BUS.post(new StandEffectResistanceEvent(target)).multiplier;
    }
}
