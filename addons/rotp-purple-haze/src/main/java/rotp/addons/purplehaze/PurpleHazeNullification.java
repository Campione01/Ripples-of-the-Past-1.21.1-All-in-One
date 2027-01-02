package rotp.addons.purplehaze;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import rotp.addons.purplehaze.entity.PurpleHazeCloudEntity;
import rotp.addons.purplehaze.entity.PurpleHazeEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.subsystems.nullification.StandStatusOrigins;

/**
 * Purple Haze's row of the Disabler table (R773).
 * <ul>
 * <li>PH1, the virus: it is taken off the creatures in range and off the caster. The caster's own virus stays, on
 * whomever it is; the clouds of other owners in range are discarded.</li>
 * <li>PH1, the aura: the aura of every other user's Stand in range is switched off, as the ability's own press does it;
 * an aura that goes on from a user with his Stand recalled ends by the removal his death or logout takes.</li>
 * </ul>
 */
@EventBusSubscriber(modid = PurpleHazeAddon.MOD_ID)
public final class PurpleHazeNullification {
    private PurpleHazeNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            releaseTargetFromFields(event, event.getTarget());
            return;
        }
        ServerLevel level = event.getLevel();
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(), LivingEntity::isAlive)) {
            boolean spared = event.isCaster(living);
            if ((!spared || living == event.getCaster()) && StandStatusOrigins.keepProtected(
                    living, PurpleHazeAddon.PH_VIRUS, event::isProtectedOwner) == null) {
                living.removeEffect(PurpleHazeAddon.PH_VIRUS);
            }
            if (!spared && living.hasData(PurpleHazeAddon.RECALLED_AURA)) {
                PurpleHazeEntity.endRecalledAura(living);
            }
        }
        for (PurpleHazeCloudEntity cloud : level.getEntitiesOfClass(PurpleHazeCloudEntity.class, event.getRegion(),
                cloud -> cloud.isAlive() && !event.isCaster(cloud.getOwnerUuid()))) {
            cloud.discard();
        }
        for (PurpleHazeEntity stand : level.getEntitiesOfClass(PurpleHazeEntity.class, event.getRegion(),
                stand -> stand.isAlive() && stand.hasAura() && !event.isCastersOwn(stand))) {
            stand.setAuraActive(false);
        }
    }

    private static void releaseTargetFromFields(StandNullificationEvent.Others event, LivingEntity target) {
        if (!StandStatusOrigins.hasTrackedEffect(target, PurpleHazeAddon.PH_VIRUS)) {
            return;
        }
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity instanceof PurpleHazeCloudEntity cloud && cloud.isAlive()
                    && cloud.getOwnerUuid() != null && !event.isProtectedOwner(cloud.getOwnerUuid())) {
                cloud.releaseInfection(target);
            }
            else if (entity instanceof PurpleHazeEntity stand && stand.isAlive() && stand.hasAura()) {
                LivingEntity owner = stand.getUser();
                if (owner != null && !event.isProtectedOwner(owner.getUUID())) {
                    stand.releaseAuraInfection(target);
                }
            }
            else if (entity instanceof LivingEntity owner && owner.isAlive()
                    && owner.hasData(PurpleHazeAddon.RECALLED_AURA)
                    && owner.hasData(PurpleHazeAddon.RECALLED_AURA_FIELD)
                    && !event.isProtectedOwner(owner.getUUID())) {
                owner.getData(PurpleHazeAddon.RECALLED_AURA_FIELD).release(target);
            }
        }
    }
}
