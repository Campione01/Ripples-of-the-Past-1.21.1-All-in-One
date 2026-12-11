package rotp.addons.killerqueen.entity;

import java.util.function.BooleanSupplier;

/** Shared visibility policy used by the client and the contract tests. */
public final class BubbleBombVisibility {
    private BubbleBombVisibility() {}

    public static boolean visibleTo(boolean controller, boolean seesStands, boolean visibleToOthers, boolean revealed) {
        return controller || seesStands && (visibleToOthers || revealed);
    }

    public static boolean revealed(boolean inFluid, boolean inCloud, BooleanSupplier hasNearbyParticle) {
        return inFluid || inCloud || hasNearbyParticle.getAsBoolean();
    }

    public static boolean particleReveals(boolean alive, boolean fromThisBubble, double distanceSquared,
            double radiusSquared) {
        return alive && !fromThisBubble && distanceSquared <= radiusSquared;
    }

    /** R773 FE redo: a reveal fades in over 3 ticks and out over 4, so a cause that comes and goes does not blink the bubble. */
    public static final float FADE_IN_PER_TICK = 1.0F / 3.0F;
    public static final float FADE_OUT_PER_TICK = 1.0F / 4.0F;

    public static float nextRevealFade(float fade, boolean revealed) {
        return revealed ? Math.min(1.0F, fade + FADE_IN_PER_TICK) : Math.max(0.0F, fade - FADE_OUT_PER_TICK);
    }

    /** Drawing only: whether the bubble can be hit still follows visibleTo. */
    public static float viewerAlpha(boolean alwaysSees, boolean seesStands, float fade) {
        return alwaysSees ? 1.0F : seesStands ? Math.max(0.0F, Math.min(1.0F, fade)) : 0.0F;
    }
}
