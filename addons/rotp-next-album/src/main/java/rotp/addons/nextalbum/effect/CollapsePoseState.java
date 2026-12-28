package rotp.addons.nextalbum.effect;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import rotp.addons.nextalbum.NextAlbumAddon;

public final class CollapsePoseState {
    // The integrated server and the client have separate poses for the same UUID.
    private static final Set<UUID> CLIENT_LOCKED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> SERVER_LOCKED = ConcurrentHashMap.newKeySet();

    private CollapsePoseState() {}

    private static Set<UUID> locks(Player player) {
        return player.level().isClientSide() ? CLIENT_LOCKED : SERVER_LOCKED;
    }

    public static void markLocked(Player player) {
        locks(player).add(player.getUUID());
    }

    // The client removes effects from the packet without firing a removal event.
    public static void tickRelease(Player player) {
        if (!player.hasEffect(NextAlbumAddon.COLLAPSE)) {
            releaseIfOwned(player);
        }
    }

    // The expiry event can consume the lock before the post tick. Both routes must
    // release the actual crawl pose and dimensions together with the forced pose.
    public static void releaseIfOwned(LivingEntity entity) {
        if (entity instanceof Player player && locks(player).remove(player.getUUID())
                && player.getForcedPose() == Pose.SWIMMING) {
            player.setForcedPose(null);
            player.setSwimming(false);
            // only where a standing player fits: in a crawl space vanilla's own pose choice takes over next tick
            if (player.getPose() == Pose.SWIMMING && !player.isInWater() && player.level().noBlockCollision(player,
                    player.getDimensions(Pose.STANDING).makeBoundingBox(player.position()).deflate(1.0E-7D))) {
                player.setPose(Pose.STANDING);
            }
            player.refreshDimensions();
        }
    }
}
