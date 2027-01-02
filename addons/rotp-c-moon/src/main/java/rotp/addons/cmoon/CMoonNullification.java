package rotp.addons.cmoon;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import rotp.core.api.power.NativeGifts;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import rotp.addons.cmoon.entity.CMoonStandEntity;
import rotp.addons.cmoon.field.GravityField;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * C-Moon's rows of the Disabler table (R773).
 * <ul>
 * <li>CM1: the Gravity Field of every other user that holds a creature in range or whose user stands in range ends by
 * its own end; those it lets go of are handed to the core to land instead of taking the field's own Slow Falling.</li>
 * <li>CM2: Inversion ends on every creature in range but the caster, after another user's Destroy chase whose Stand or
 * target is in range has ended.</li>
 * <li>CM4: the Gravity Shift of every other user in range ends through the Stand's own end, and a Gravity Counter another
 * user's Stand has armed in range is disarmed.</li>
 * <li>CM3: Center of Gravity is a held action, which the nine-second block refuses.</li>
 * </ul>
 */
@EventBusSubscriber(modid = CMoonAddon.MOD_ID)
public final class CMoonNullification {
    private CMoonNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        LivingEntity target = event.getTarget();
        if (target != null) {
            releaseTarget(event, target);
            return;
        }
        ServerLevel level = event.getLevel();
        List<LivingEntity> inRange = level.getEntitiesOfClass(LivingEntity.class, event.getRegion());
        endGravityFields(event, inRange);
        for (LivingEntity entity : inRange) {
            if (entity instanceof StandEntity || event.isCastersOwn(entity)) {
                continue;
            }
            CMoonStandEntity stand = CMoonStandEntity.current(entity);
            if (stand != null && stand.isShiftActive()) {
                CMoonStandEntity.endShiftOf(entity);
                event.protectLanding(entity);
            }
            NativeGifts.takeBack(entity, CMoonAddon.CM_SHIFT.getId());
        }
        for (CMoonStandEntity stand : level.getEntitiesOfClass(CMoonStandEntity.class, event.getRegion(),
                stand -> stand.isCounterActive() && !event.isCastersOwn(stand))) {
            stand.setCounterActive(false);
        }
        // each hit of the chase inverts its target again (evidence row 65(2)), so it ends before the Inversion does
        for (CMoonStandEntity stand : level.getEntities(EntityTypeTest.forClass(CMoonStandEntity.class),
                stand -> stand.hasAutoAttackTarget() && !event.isCastersOwn(stand)
                        && (event.isInRange(stand) || event.isInRange(stand.getAutoAttackTarget())))) {
            stand.clearAutoAttackTarget();
        }
        for (LivingEntity entity : inRange) {
            if (!event.isCaster(entity)) {
                entity.removeEffect(CMoonAddon.CM_INVERSION);
            }
        }
    }

    private static void releaseTarget(StandNullificationEvent event, LivingEntity target) {
        GravityField field = GravityField.holding(target);
        LivingEntity fieldOwner = field != null ? field.user() : null;
        if (fieldOwner != null && !event.isProtectedOwner(fieldOwner.getUUID())) {
            field.releaseTarget(target, event::protectLanding);
        }
        for (CMoonStandEntity stand : event.getLevel().getEntities(EntityTypeTest.forClass(CMoonStandEntity.class),
                stand -> stand.getAutoAttackTarget() == target)) {
            LivingEntity owner = stand.getUser();
            if (owner != null && !event.isProtectedOwner(owner.getUUID())) {
                stand.clearAutoAttackTarget();
            }
        }
        // The targeted core answer clears the recorded external layers of Inversion.
        if (!StandStatusOrigins.hasTrackedEffect(target, CMoonAddon.CM_INVERSION)) {
            target.removeEffect(CMoonAddon.CM_INVERSION);
        }
    }

    private static void endGravityFields(StandNullificationEvent event, List<LivingEntity> inRange) {
        Set<GravityField> fields = Collections.newSetFromMap(new IdentityHashMap<>());
        for (LivingEntity entity : inRange) {
            GravityField own = GravityField.of(entity);
            if (own != null) {
                fields.add(own);
            }
            GravityField holder = entity instanceof StandEntity ? null : GravityField.holding(entity);
            if (holder != null) {
                fields.add(holder);
            }
        }
        for (GravityField field : fields) {
            LivingEntity owner = field.user();
            if (owner != null && !event.isCastersOwn(owner)) {
                field.end(event::protectLanding);
            }
        }
    }
}
