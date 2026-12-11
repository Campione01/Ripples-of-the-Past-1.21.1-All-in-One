package rotp.addons.beachboy.util;

import javax.annotation.Nullable;

import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.network.BeachBoySwimPosePayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 1.16 BeachBoyPathSwim: a player dragged down along the path line, or slammed by the overhead slash, lies in the
 * swimming pose for a while, on every client that sees it.
 */
public final class BeachBoyPathSwim {
    private BeachBoyPathSwim() {}

    public static boolean isActive(@Nullable LivingEntity living) {
        return living != null && living.hasData(BeachBoyAddon.PATH_SWIM_UNTIL);
    }

    public static void set(@Nullable Entity entity, boolean swim) {
        if (entity instanceof LivingEntity living && !living.level().isClientSide()) {
            if (swim) {
                start(living, 2);
            }
            else {
                clear(living);
            }
        }
    }

    public static void slam(@Nullable LivingEntity living, int ticks) {
        if (living != null && !living.level().isClientSide()) {
            start(living, Math.max(2, ticks));
        }
    }

    public static void keep(LivingEntity living) {
        Long until = living.getExistingDataOrNull(BeachBoyAddon.PATH_SWIM_UNTIL);
        if (until != null) {
            if (!living.level().isClientSide() && living.level().getGameTime() > until) {
                clear(living);
            }
            else {
                applyPoseOnly(living);
            }
        }
    }

    public static void clear(LivingEntity living) {
        if (!living.level().isClientSide() && release(living)) {
            sync(living, 0);
        }
    }

    public static void applyFromPacket(@Nullable Entity entity, int remainingTicks) {
        if (!(entity instanceof LivingEntity living) || !living.level().isClientSide()) {
            return;
        }
        if (remainingTicks <= 0) {
            release(living);
        }
        else {
            // The client's copy holds the pose until the server sends its end, independent of the server clock.
            living.setData(BeachBoyAddon.PATH_SWIM_UNTIL, Long.MAX_VALUE);
            applyPoseOnly(living);
        }
    }

    public static void syncTo(LivingEntity living, ServerPlayer observer) {
        Long until = living.getExistingDataOrNull(BeachBoyAddon.PATH_SWIM_UNTIL);
        long now = living.level().getGameTime();
        if (until != null && until >= now) {
            PacketDistributor.sendToPlayer(observer,
                    new BeachBoySwimPosePayload(living.getId(), (int) Math.max(1L, until - now)));
        }
    }

    private static void start(LivingEntity living, int ticks) {
        Long previous = living.setData(BeachBoyAddon.PATH_SWIM_UNTIL, living.level().getGameTime() + ticks);
        applyPoseOnly(living);
        if (previous == null) {
            sync(living, ticks);
        }
    }

    private static boolean release(LivingEntity living) {
        if (living.removeData(BeachBoyAddon.PATH_SWIM_UNTIL) == null) {
            return false;
        }
        if (!BeachBoyCollapse.isCollapsed(living)) {
            clearPoseOnly(living);
        }
        return true;
    }

    private static void sync(LivingEntity living, int remainingTicks) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(living,
                new BeachBoySwimPosePayload(living.getId(), remainingTicks));
    }

    private static void applyPoseOnly(LivingEntity living) {
        living.setSwimming(true);
        living.setPose(Pose.SWIMMING);
        if (living instanceof Player player) {
            player.setForcedPose(Pose.SWIMMING);
        }
        living.refreshDimensions();
    }

    private static void clearPoseOnly(LivingEntity living) {
        living.setSwimming(false);
        if (living instanceof Player player && player.getForcedPose() == Pose.SWIMMING) {
            player.setForcedPose(null);
        }
        if (living.getPose() == Pose.SWIMMING && !living.isInWater()) {
            living.setPose(Pose.STANDING);
        }
        living.refreshDimensions();
    }
}
