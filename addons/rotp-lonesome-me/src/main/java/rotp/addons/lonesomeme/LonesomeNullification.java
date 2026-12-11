package rotp.addons.lonesomeme;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.core.api.stand.StandNullificationEvent;

@EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID)
public final class LonesomeNullification {
    private LonesomeNullification() {}

    @SubscribeEvent
    public static void nullify(StandNullificationEvent.Others event) {
        // A rope can be on a body far from its owner. Resolve the loaded links before removing any entities.
        List<Entity> ending = new ArrayList<>();
        for (Entity entity : event.getLevel().getAllEntities()) {
            if (entity.isAlive() && affects(event, entity)) ending.add(entity);
        }
        for (Entity entity : ending) {
            if (entity instanceof LonesomeRopeEntity rope) {
                endRope(event, rope);
            }
            else if (entity instanceof RopeArmEntity arm) {
                endArm(arm);
            }
            else if (entity instanceof LivingEntity user) {
                BodyTravelEffect.end(user);
                event.protectLanding(user);
            }
        }
    }

    private static boolean affects(StandNullificationEvent.Others event, Entity entity) {
        if (entity instanceof LonesomeRopeEntity rope) {
            LivingEntity owner = rope.getOwner();
            if (owner == null || event.isCastersOwn(owner) || LonesomeRopeEntity.getRopeOf(owner) != rope) return false;
            LivingEntity target = rope.getEntityAttachedTo();
            if (target != null) return affectsBody(event, target);
            if (event.isContact()) return false;
            return rope.getBlockPosAttachedTo().map(event::isInRange).orElseGet(() -> event.isInRange(rope));
        }
        if (entity instanceof RopeArmEntity arm) {
            LivingEntity owner = arm.getOwner();
            return owner != null && !event.isCastersOwn(owner) && RopeArmEntity.getArmOf(owner) == arm
                    && (affectsBody(event, owner) || (!event.isContact() && event.isInRange(arm)));
        }
        return entity instanceof LivingEntity user && !event.isCastersOwn(user) && affectsBody(event, user)
                && BodyTravelEffect.isTravelling(user);
    }

    private static boolean affectsBody(StandNullificationEvent.Others event, LivingEntity body) {
        return event.isContact() ? event.getContactBodies().contains(body) : event.isInRange(body);
    }

    private static void endRope(StandNullificationEvent.Others event, LonesomeRopeEntity rope) {
        LivingEntity target = rope.getEntityAttachedTo();
        if (target != null && RopeBindEffect.endFromRope(target, rope) && !RopeBindEffect.isBound(target)) {
            event.protectLanding(target);
        }
        LivingEntity owner = rope.getOwner();
        RopeArmEntity arm = owner != null ? RopeArmEntity.getArmOf(owner) : null;
        if (arm != null && arm.getRope() == rope) endArm(arm);
        rope.discard();
    }

    private static void endArm(RopeArmEntity arm) {
        LivingEntity owner = arm.getOwner();
        if (owner != null && RopeArmEntity.getArmOf(owner) == arm) RopeArmEntity.end(owner);
    }
}
