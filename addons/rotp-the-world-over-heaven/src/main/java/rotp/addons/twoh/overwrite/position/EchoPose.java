package rotp.addons.twoh.overwrite.position;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.overwrite.position.mixin.PositionEchoBodyAccessor;

/**
 * A recorded pose put on a position echo's stand-in as renderers read it: a swim or a crawl lies flat, a glide tips
 * forward. The pose alone leaves the stand-in upright, since both come from counters that only ticking advances.
 */
public final class EchoPose {
    /** Flight ticks at which a glide has tipped fully: renderers tip by the ticks squared over 100, up to one. */
    public static final int GLIDE_TICKS = 10;

    private EchoPose() {}

    public static void apply(LivingEntity body, Pose pose) {
        if (body.getPose() != pose) {
            body.setPose(pose);
        }
        boolean gliding = pose == Pose.FALL_FLYING;
        if (body instanceof Player player) {
            if (gliding) {
                player.startFallFlying();
            } else {
                player.stopFallFlying();
            }
        }
        float swim = pose == Pose.SWIMMING ? 1F : 0F;
        var counters = (PositionEchoBodyAccessor) body;
        counters.rotpTwoh$setSwimAmount(swim);
        counters.rotpTwoh$setSwimAmountO(swim);
        counters.rotpTwoh$setFallFlyTicks(gliding ? GLIDE_TICKS : 0);
    }
}
