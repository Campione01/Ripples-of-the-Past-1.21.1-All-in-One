package rotp.addons.anubis.api;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Grips;

public final class BladeInfusions {
    public static final int RUNS_TICKS = 200;
    public static final int RESTS_TICKS = 400;
    public static final float STROKE_SCALE = 1.5F;

    private static final List<BladeInfusion> INFUSIONS = new ArrayList<>();

    private BladeInfusions() {}

    public static void register(BladeInfusion infusion) {
        INFUSIONS.add(infusion);
    }

    /** Both sides. The one this holder could use or has running now, or null. */
    @Nullable public static BladeInfusion of(LivingEntity holder) {
        for (BladeInfusion infusion : INFUSIONS) {
            if (infusion.isThere(holder)) return infusion;
        }
        return null;
    }

    /** Both sides. How much of its time is left, 1 to 0; 0 when it does not run. */
    public static float shareLeft(LivingEntity holder, float partialTick) {
        long end;
        if (holder.level().isClientSide()) {
            GripView view = GripView.of(holder);
            end = view == null ? 0 : view.infusedUntil();
        } else {
            // The coat is selected while the new view is still being made.
            Grip grip = Grips.of(holder);
            end = grip == null ? 0 : grip.infusedUntil();
        }
        if (end == 0) return 0;
        long ticks = end - holder.level().getGameTime();
        return Math.clamp((ticks - partialTick) / RUNS_TICKS, 0F, 1F);
    }

    /** Both sides. */
    public static boolean runs(LivingEntity holder) {
        return shareLeft(holder, 0) > 0;
    }
}
