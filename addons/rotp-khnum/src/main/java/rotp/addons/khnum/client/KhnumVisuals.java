package rotp.addons.khnum.client;

import java.util.Map;
import java.util.UUID;

import rotp.addons.khnum.disguise.KhnumDisguiseState;
import net.minecraft.world.entity.LivingEntity;

public final class KhnumVisuals {
    /** How long an iron golem's arms swing for one attack, as IronGolem sets its attackAnimationTick. */
    public static final int GOLEM_SWING_TICKS = 10;

    private KhnumVisuals() {}

    /**
     * The iron golem disguise's attackAnimationTick for its wearer: the arms swing ten ticks from the start of each of his
     * swings. A swing is told by the tick it began (tickCount - swingTime), so a new swing restarts the arms, and one
     * first drawn after it began, say after frames that did not come, starts part way.
     *
     * @param swings each wearer's swing: the tick it began and the ticks left
     */
    public static int golemSwing(Map<UUID, int[]> swings, UUID wearer, boolean swinging, int swingTime, int tickCount) {
        if (swinging) {
            int start = tickCount - swingTime;
            int left = GOLEM_SWING_TICKS - Math.max(0, swingTime);
            int[] known = swings.get(wearer);
            if ((known == null || known[0] != start) && left > 0) {
                swings.put(wearer, new int[] {start, left});
            }
        }
        int[] swing = swings.get(wearer);
        return swing != null ? swing[1] : 0;
    }

    /** One client tick of every swing. */
    public static void tickGolemSwings(Map<UUID, int[]> swings) {
        swings.values().forEach(swing -> swing[1]--);
        swings.values().removeIf(swing -> swing[1] <= 0);
    }

    static RenderState resolve(
            LivingEntity user, float partialTick) {
        if (user == null
                || user.isInvisible()
                || user.isSpectator()) {
            return null;
        }
        KhnumDisguiseState disguise = KhnumDisguiseState.of(user);
        if (!disguise.isDisguised()) {
            return null;
        }
        return new RenderState(disguise, 1.0F);
    }

    record RenderState(KhnumDisguiseState disguise, float alpha) {}
}
