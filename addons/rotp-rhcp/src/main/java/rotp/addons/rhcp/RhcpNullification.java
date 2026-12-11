package rotp.addons.rhcp;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;

import rotp.addons.rhcp.state.RhcpState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * RHCP's row of the Disabler table (R773).
 * <ul>
 * <li>RH1: another user's carried creature in range is let go: its collision comes back, the electricity's invisibility
 * and immobilisation leave it, it is moved out of a block it was carried into and handed to the core to land. The
 * creature carried is the thing in range, not its carrier.</li>
 * </ul>
 */
@EventBusSubscriber(modid = RhcpAddon.MOD_ID)
public final class RhcpNullification {
    private static final int SEARCH_RADIUS = 4;

    private RhcpNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (ServerPlayer user : level.players()) {
            RhcpState state = user.getExistingDataOrNull(RhcpAddon.STATE);
            if (state == null || state.carriedTargetId() < 0 || event.isCastersOwn(user)) {
                continue;
            }
            Entity carried = level.getEntity(state.carriedTargetId());
            if (!(carried instanceof LivingEntity target) || !event.isInRange(target)) {
                continue;
            }
            RhcpService.releaseCarriedTarget(user, state);
            target.removeEffect(ModStatusEffects.FULL_INVISIBILITY);
            target.removeEffect(ModStatusEffects.IMMOBILIZE);
            moveOutOfBlocks(level, target);
            event.protectLanding(target);
        }
    }

    // carried through a conductor's block with no collision, the creature may be left inside one
    private static void moveOutOfBlocks(ServerLevel level, LivingEntity target) {
        AABB box = target.getBoundingBox();
        if (level.noBlockCollision(target, box)) {
            return;
        }
        BlockPos origin = target.blockPosition();
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int reach = 1; reach <= SEARCH_RADIUS && best == null; reach++) {
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dz = -reach; dz <= reach; dz++) {
                        if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != reach) {
                            continue;
                        }
                        Vec3 spot = new Vec3(origin.getX() + dx + 0.5D, origin.getY() + dy, origin.getZ() + dz + 0.5D);
                        double distance = spot.distanceToSqr(target.position());
                        if (distance < bestDistance && level.noBlockCollision(target,
                                box.move(spot.x - target.getX(), spot.y - target.getY(), spot.z - target.getZ()))) {
                            best = spot;
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        if (best != null) {
            target.teleportTo(best.x, best.y, best.z);
        }
    }
}
