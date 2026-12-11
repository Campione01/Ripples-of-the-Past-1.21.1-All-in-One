package rotp.addons.harvest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import rotp.addons.harvest.entity.HarvestMemberEntity;
import rotp.addons.harvest.entity.HarvestStandEntity;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Harvest's row of the Disabler table (R773): HV1, another user's swarm with members in range is let go. Each member
 * in range drops what it carries first, then the coordinator ends its whole swarm by the path its recall and its
 * user's death take.
 */
@EventBusSubscriber(modid = HarvestAddon.MOD_ID)
public final class HarvestNullification {
    private HarvestNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            releaseTarget(event);
            return;
        }
        ServerLevel level = event.getLevel();
        UUID caster = event.getCaster().getUUID();
        List<HarvestMemberEntity> members = level.getEntitiesOfClass(HarvestMemberEntity.class, event.getRegion(),
                member -> member.isAlive() && !member.isOwnedBy(caster));
        Set<HarvestStandEntity> swarms = new LinkedHashSet<>();
        for (HarvestMemberEntity member : members) {
            member.releaseCarriedItem();
            HarvestStandEntity coordinator = member.resolveCoordinator();
            if (coordinator == null) {
                member.discard();
            }
            else if (!coordinator.isOwnedBy(caster)) {
                swarms.add(coordinator);
            }
        }
        for (HarvestStandEntity coordinator : swarms) {
            coordinator.cleanupDependents();
        }
    }

    private static void releaseTarget(StandNullificationEvent.Others event) {
        LivingEntity target = event.getTarget();
        if (target.getVehicle() instanceof HarvestMemberEntity carrier
                && carrier.ownerId() != null && !event.isProtectedOwner(carrier.ownerId())) {
            target.stopRiding();
            if (target.getVehicle() != carrier) event.protectLanding(target);
        }

        // A command or anchor can still reference the recipient while its members are elsewhere.
        List<HarvestMemberEntity> affectedMembers = new ArrayList<>();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity instanceof HarvestStandEntity coordinator && coordinator.isAlive()
                    && coordinator.ownerId() != null && !event.isProtectedOwner(coordinator.ownerId())) {
                coordinator.releaseCommandOn(target.getUUID());
            }
            else if (entity instanceof HarvestMemberEntity member && member.isAlive() && member.ownerId() != null
                    && !event.isProtectedOwner(member.ownerId()) && member.isEngaging(target)) {
                affectedMembers.add(member);
            }
        }
        affectedMembers.forEach(member -> member.releaseCommandOn(target));

        // An occupied member must stay to preserve separate passenger relationships.
        if (target instanceof HarvestMemberEntity member && member.ownerId() != null
                && !event.isProtectedOwner(member.ownerId()) && member.getPassengers().isEmpty()) {
            HarvestStandEntity coordinator = member.resolveCoordinator();
            if (coordinator != null && coordinator.isOwnedBy(member.ownerId())) {
                coordinator.releaseMember(member);
            }
            member.releaseCarriedItem();
            member.discard();
        }
    }
}
