package rotp.addons.jumpingjackflash;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.jumpingjackflash.entity.GravityDomainEntity;
import rotp.addons.jumpingjackflash.entity.TrackingBulletEntity;
import rotp.addons.jumpingjackflash.entity.TrackingSnowballEntity;
import rotp.addons.jumpingjackflash.state.GravityLeaseService;
import rotp.addons.jumpingjackflash.state.GravityLeaseService.Lease;
import rotp.addons.jumpingjackflash.state.GravityLeaseService.Source;
import rotp.addons.jumpingjackflash.state.JumpingJackFlashService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Jumpin' Jack Flash's rows of the Disabler table (R773).
 * <ul>
 * <li>JJ1: the owner of another user's gravity domain that is in range, or whose domain holds something in range, is
 * cleaned up as at his death: the domain goes and every lease he holds is released. A gravity snowball's lease on a
 * creature or item in range is released on its own. The core sees every creature let go land.</li>
 * <li>JJ2: a tracking snowball of another user in range is discarded; the tracking bullet is the core's.</li>
 * </ul>
 */
@EventBusSubscriber(modid = JumpingJackFlashAddon.MOD_ID)
public final class JumpingJackFlashNullification {
    private JumpingJackFlashNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            releaseTarget(event, event.getTarget());
            return;
        }
        ServerLevel level = event.getLevel();
        Set<UUID> owners = new LinkedHashSet<>();
        for (GravityDomainEntity domain : level.getEntitiesOfClass(GravityDomainEntity.class, event.getRegion())) {
            UUID owner = domain.ownerUuid();
            if (owner == null) {
                domain.terminate();
            }
            else if (!event.isCaster(owner)) {
                owners.add(owner);
            }
        }
        for (Entity entity : level.getEntitiesOfClass(Entity.class, event.getRegion())) {
            for (Lease lease : GravityLeaseService.leasesOf(entity)) {
                if (event.isCaster(lease.owner())) {
                    continue;
                }
                if (lease.source() == Source.DOMAIN) {
                    owners.add(lease.owner());
                }
                else {
                    GravityLeaseService.releaseEntitySource(entity, lease.owner(), lease.source());
                    if (entity instanceof LivingEntity living) {
                        event.protectLanding(living);
                    }
                }
            }
        }
        if (!owners.isEmpty()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living && GravityLeaseService.leasesOf(living).stream()
                        .anyMatch(lease -> owners.contains(lease.owner()))) {
                    event.protectLanding(living);
                }
            }
            owners.forEach(owner -> JumpingJackFlashService.cleanupOwner(level.getServer(), owner));
        }
        for (TrackingSnowballEntity snowball : level.getEntitiesOfClass(TrackingSnowballEntity.class,
                event.getRegion(), snowball -> !event.isCastersOwn(snowball))) {
            snowball.discard();
        }
    }

    private static void releaseTarget(StandNullificationEvent.Others event, LivingEntity target) {
        UUID targetId = target.getUUID();
        Set<UUID> domainOwners = new LinkedHashSet<>();
        boolean released = false;
        for (Lease lease : GravityLeaseService.leasesOf(target)) {
            if (event.isProtectedOwner(lease.owner())) {
                continue;
            }
            if (lease.source() == Source.DOMAIN) {
                domainOwners.add(lease.owner());
            }
            GravityLeaseService.releaseEntitySource(target, lease.owner(), lease.source());
            released = true;
        }
        if (released && !GravityLeaseService.isAffected(target)) {
            event.protectLanding(target);
        }
        List<Entity> trackedProjectiles = new ArrayList<>();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity instanceof GravityDomainEntity domain && domainOwners.contains(domain.ownerUuid())) {
                domain.excludeTarget(targetId);
            } else if ((entity instanceof TrackingSnowballEntity snowball && snowball.tracks(targetId)
                    || entity instanceof TrackingBulletEntity bullet && bullet.tracks(targetId))) {
                LivingEntity owner = StandNullificationEvent.standUserOf(entity);
                if (owner != null && !event.isProtectedOwner(owner.getUUID())) {
                    trackedProjectiles.add(entity);
                }
            }
        }
        trackedProjectiles.forEach(Entity::discard);
    }
}
