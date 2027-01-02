package rotp.addons.ger.entity;

import net.minecraft.world.phys.Vec3;

/**
 * Requiem on guard before her user while the Disabler begins, after DisablerPose of Gold Experience Requiem 1.2.3 (Inza,
 * GPL-3.0). It is drawn alone: on both sides the Stand itself stays where it is. Its clip is ger_disabler.animation.json,
 * with the same times.
 *
 * @param sinceTick the Stand's age in ticks as it began
 * @param userYaw   where the user looked then, in degrees: the place does not turn with them
 */
public record GerDisablerGuard(int sinceTick, float userYaw) {
    public static final float ARRIVES_TICKS = 2.5F;
    public static final float LEAVES_TICKS = 18.0F;
    public static final float OVER_TICKS = 24.0F;
    /** From the feet of a user of usual size. */
    public static final double LEFT_BLOCKS = 0.80D;
    public static final double BEFORE_BLOCKS = 0.61D;
    public static final double UP_BLOCKS = 0.12D;

    /** Its place from the user's feet, in the world's directions. */
    public Vec3 place() {
        double yaw = Math.toRadians(userYaw);
        return new Vec3(
                LEFT_BLOCKS * Math.cos(yaw) - BEFORE_BLOCKS * Math.sin(yaw),
                UP_BLOCKS,
                BEFORE_BLOCKS * Math.cos(yaw) + LEFT_BLOCKS * Math.sin(yaw));
    }

    /** How much of the way there it stands at this age in ticks: 0 at its usual place, 1 at the guard's. */
    public static float share(float ageTicks) {
        return smooth(ageTicks / ARRIVES_TICKS) * (1.0F - smooth((ageTicks - LEAVES_TICKS) / (OVER_TICKS - LEAVES_TICKS)));
    }

    private static float smooth(float way) {
        float share = Math.clamp(way, 0.0F, 1.0F);
        return share * share * (3.0F - 2.0F * share);
    }
}
