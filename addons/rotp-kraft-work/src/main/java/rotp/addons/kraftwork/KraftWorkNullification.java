package rotp.addons.kraftwork;

import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.kraftwork.entity.KraftWorkBlockMarkerEntity;
import rotp.addons.kraftwork.entity.KraftWorkItemProjectile;
import rotp.addons.kraftwork.state.KraftWorkLockService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Kraft Work's rows of the Disabler table (R773).
 * <ul>
 * <li>KW1: every hold of another user on a creature or a thing in range is released by the module's own release (a
 * charged projectile goes on as its release sends it), and the lock effects another user's hold left on a creature
 * come off; a creature let go in the air is handed to the core to land.</li>
 * <li>KW2: another user's block marker is discarded, and another user's placed item projectile goes back as its item
 * on the ground instead of being released as a charged shot. A projectile stuck in the ground is a finished result and
 * stays.</li>
 * </ul>
 */
@EventBusSubscriber(modid = KraftWorkAddon.MOD_ID)
public final class KraftWorkNullification {
    private KraftWorkNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        AABB region = event.getRegion();
        for (KraftWorkItemProjectile projectile : level.getEntitiesOfClass(KraftWorkItemProjectile.class, region,
                projectile -> projectile.isAlive() && !projectile.inGround && !event.isCastersOwn(projectile))) {
            giveItemBack(projectile);
        }
        for (KraftWorkBlockMarkerEntity marker : level.getEntitiesOfClass(KraftWorkBlockMarkerEntity.class, region,
                marker -> marker.isAlive() && !event.isCaster(marker.ownerUuid()))) {
            marker.discard();
        }
        List<Entity> held = level.getEntitiesOfClass(Entity.class, region,
                entity -> entity.isAlive() && (entity == event.getTarget() || !event.isCaster(entity))
                        && heldByAnother(event, entity));
        for (Entity entity : held) {
            if (!KraftWorkLockService.releaseHeld(entity) && entity instanceof LivingEntity living) {
                KraftWorkLockService.clearLockEffects(living);
            }
            if (entity instanceof LivingEntity living && !living.onGround()) {
                event.protectLanding(living);
            }
        }
    }

    private static boolean heldByAnother(StandNullificationEvent event, Entity entity) {
        if (entity.hasData(KraftWorkAddon.LOCK_STATE)
                && KraftWorkLockService.state(entity).locked()) {
            return !event.isCaster(KraftWorkLockService.state(entity).owner());
        }
        return entity instanceof LivingEntity living && KraftWorkLockService.hasAnyLockEffect(living);
    }

    // Ordinary creative placement leaves its source in the user's hand.
    private static void giveItemBack(KraftWorkItemProjectile projectile) {
        ItemStack item = projectile.getItem();
        if (projectile.isProtectedTransfer() && !item.isEmpty()) {
            ItemEntity drop = new ItemEntity(projectile.level(), projectile.getX(),
                    projectile.getY(), projectile.getZ(), item.copyWithCount(1));
            drop.setDefaultPickUpDelay();
            if (projectile.level().addFreshEntity(drop)) {
                projectile.discard();
            }
            return;
        }
        boolean copied = projectile.getOwner() instanceof Player owner && owner.getAbilities().instabuild;
        if (!item.isEmpty() && !copied) {
            projectile.spawnAtLocation(item.copyWithCount(1));
        }
        projectile.discard();
    }
}
