package rotp.addons.anubis.grip;

import net.minecraft.util.Unit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import rotp.core.init.ModStatusEffects;

/**
 * The moment in which a blade is stuck between two palms. Whoever is at either end of it takes no step, strikes no blow and lets
 * go of nothing; which way they look stays theirs. Nobody but whoever has begun it ends it.
 */
public final class HeldFast {
    private HeldFast() {}

    /** Both sides. */
    public static boolean is(LivingEntity being) {
        return being.hasData(GripAttachments.HELD_FAST.get());
    }

    /**
     * Server side. {@link #end} has to follow.
     *
     * @param ticks how long it will last at the most
     */
    public static void begin(LivingEntity being, int ticks) {
        being.setData(GripAttachments.HELD_FAST.get(), Unit.INSTANCE);
        if (being instanceof Mob) {
            // A player's own client stands still by itself (StandsStill): the effect would zoom their view in and out.
            being.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, ticks, 0, false, false, false));
        }
    }

    /** Server side. Nothing when it has ended already. */
    public static void end(LivingEntity being) {
        being.removeData(GripAttachments.HELD_FAST.get());
    }
}
