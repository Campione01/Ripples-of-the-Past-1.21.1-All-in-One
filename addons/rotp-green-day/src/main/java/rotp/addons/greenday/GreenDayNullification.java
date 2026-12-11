package rotp.addons.greenday;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import rotp.addons.greenday.entity.ShootingArmEntity;
import rotp.addons.greenday.state.GreenDayMoldState;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.mixin.fate.ProjectileOwnerFateAccessor;

/**
 * Green Day's rows of the Disabler table (R773).
 * <ul>
 * <li>GN1: the mold ends where it lies on a creature in range (its sources, and the Mold and Mold Util effects, as
 * the user's own off path leaves them), and the mold field of every other user in range ends by that path: the field
 * off and the user dropped as a source from every creature in the level.</li>
 * <li>GN2: the shot arm is a projectile the core discards when it is in range. A user in range whose arm flies out of
 * the box would be given the armless effect again by it every tick, so the arms of other users in range are discarded
 * here, which is how an arm returns to its owner (ShootingArmEntity.remove takes the effect off); what the effect
 * dropped from the off hand stays dropped.</li>
 * </ul>
 */
@EventBusSubscriber(modid = GreenDayAddon.MOD_ID)
public final class GreenDayNullification {
    private GreenDayNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        if (event.isTargetMode()) {
            LivingEntity target = event.getTarget();
            if (target.hasData(GreenDayAddon.MOLD_STATE)) {
                GreenDayMoldState.get(target).releaseExternalExposure(target, event::isProtectedOwner);
            }
            if (target.getVehicle() instanceof ShootingArmEntity arm) {
                LivingEntity owner = StandNullificationEvent.standUserOf(arm);
                UUID ownerId = owner != null ? owner.getUUID()
                        : ((ProjectileOwnerFateAccessor) (Projectile) arm).jojo_ripples$fateOwnerUuid();
                if (ownerId != null && !event.isProtectedOwner(ownerId)) {
                    target.stopRiding();
                    event.protectLanding(target);
                }
            }
            return;
        }
        ServerLevel level = event.getLevel();
        List<LivingEntity> armless = new ArrayList<>();
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(), LivingEntity::isAlive)) {
            boolean caster = event.isCaster(living);
            if (living.hasData(GreenDayAddon.MOLD_STATE)) {
                GreenDayMoldState state = GreenDayMoldState.get(living);
                if (!caster && state.moldActive()) {
                    state.setMoldActive(living, false);
                    GreenDayMoldState.removeSourceFromLevel(level, living);
                }
                if (!caster || state.sourceCount() > 0) {
                    state.clearExposure(living);
                }
            }
            if (!caster) {
                living.removeEffect(GreenDayAddon.MOLD);
                living.removeEffect(GreenDayAddon.MOLD_UTIL);
                if (living.hasEffect(GreenDayAddon.LEFT_ARMLESS) || living.hasEffect(GreenDayAddon.RIGHT_ARMLESS)) {
                    armless.add(living);
                }
            }
        }
        if (armless.isEmpty()) {
            return;
        }
        for (ShootingArmEntity arm : level.getEntities(EntityTypeTest.forClass(ShootingArmEntity.class),
                shot -> shot.isAlive() && armless.contains(shot.getOwner()))) {
            arm.discard();
        }
        for (LivingEntity living : armless) {
            living.removeEffect(GreenDayAddon.LEFT_ARMLESS);
            living.removeEffect(GreenDayAddon.RIGHT_ARMLESS);
        }
    }
}
