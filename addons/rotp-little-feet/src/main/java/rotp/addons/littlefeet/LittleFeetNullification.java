package rotp.addons.littlefeet;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.littlefeet.scale.LittleFeetScaleService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Little Feet's row of the Disabler table, on the core's Stand nullification (Gold Experience Requiem's Disabler).
 * <ul>
 * <li>LF1: a creature in range that another owner made smaller, or a user in range who made himself small, goes back
 * to its own size by the service's release; one that grows back inside a wall is moved out to the nearest free place.
 * The creature carries the state, so the range is its own. The caster, and the leases he holds, are left alone.</li>
 * </ul>
 */
@EventBusSubscriber(modid = LittleFeetAddon.MOD_ID)
public final class LittleFeetNullification {
    private static final double SEARCH_HEIGHT = 4.0D;
    private static final double SEARCH_STEP = 0.5D;
    private static final int SEARCH_RINGS = 3;

    private LittleFeetNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                living -> living.isAlive() && (living == event.getTarget() || !event.isCaster(living)))) {
            if (LittleFeetScaleService.releaseResizedByOthers(creature, id -> event.isCaster(id))) {
                moveOutOfWalls(level, creature);
            }
        }
    }

    private static void moveOutOfWalls(ServerLevel level, LivingEntity creature) {
        creature.refreshDimensions();
        if (level.noCollision(creature)) {
            return;
        }
        EntityDimensions size = creature.getDimensions(creature.getPose());
        Vec3 at = creature.position();
        for (double up = 0.0D; up <= SEARCH_HEIGHT; up += SEARCH_STEP) {
            for (int ring = 0; ring <= SEARCH_RINGS; ring++) {
                int directions = ring == 0 ? 1 : 8;
                for (int direction = 0; direction < directions; direction++) {
                    double angle = direction * (Math.PI * 2.0D / directions);
                    Vec3 candidate = at.add(Math.cos(angle) * ring, up, Math.sin(angle) * ring);
                    if (level.noCollision(creature, size.makeBoundingBox(candidate))) {
                        place(creature, candidate);
                        return;
                    }
                }
            }
        }
    }

    private static void place(LivingEntity creature, Vec3 to) {
        if (creature instanceof ServerPlayer player) {
            player.teleportTo(to.x, to.y, to.z);
        }
        else {
            creature.moveTo(to.x, to.y, to.z, creature.getYRot(), creature.getXRot());
        }
        creature.setDeltaMovement(Vec3.ZERO);
    }
}
