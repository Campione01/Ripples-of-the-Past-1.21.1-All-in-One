package rotp.addons.lonesomeme;

import java.util.function.Predicate;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent.LivingJumpEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.addons.lonesomeme.rope.RopeBindEffect;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;

/** Donor CommonEventHandler and ActionRestrictions; the detached arm's own dispatch is the only body interaction let through. */
@EventBusSubscriber(modid = LonesomeMeAddon.MOD_ID)
public final class LonesomeEvents {
    private LonesomeEvents() {}

    public static boolean cannotMove(LivingEntity entity) {
        return BodyTravelEffect.isTravelling(entity) || RopeBindEffect.isBound(entity);
    }

    private static boolean cannotInteract(LivingEntity entity, Predicate<LivingEntity> armDispatch) {
        return cannotMove(entity) || RopeArmEntity.blocksBodyInteraction(entity) && !armDispatch.test(entity);
    }

    // While the arm is out no use of the body's own begins, so one that goes on in the arm's hand is the arm's.
    static boolean cannotUseItem(LivingEntity entity, InteractionHand hand) {
        return cannotInteract(entity, user -> hand == RopeArmEntity.HAND && (RopeArmEntity.allowsRemoteItemUse(user)
                || user.isUsingItem() && user.getUsedItemHand() == hand));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void damage(LivingIncomingDamageEvent event) {
        if (BodyTravelEffect.isTravelling(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void creatureHurt(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0.0F && event.getEntity() instanceof Mob mob && mob.isAlive()) {
            LonesomeMeAddon.performForCreature(mob, LonesomeMeAddon.Move.BODY_TRAVEL);
        }
    }

    @SubscribeEvent
    public static void fall(LivingFallEvent event) {
        if (BodyTravelEffect.isTravelling(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void jump(LivingJumpEvent event) {
        var entity = event.getEntity();
        if (cannotMove(entity)) {
            var velocity = entity.getDeltaMovement();
            entity.setDeltaMovement(velocity.x, 0, velocity.z);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attack(AttackEntityEvent event) {
        if (cannotInteract(event.getEntity(), user -> RopeArmEntity.allowsRemoteAttack(user, event.getTarget()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void leftBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (cannotInteract(event.getEntity(), user -> RopeArmEntity.allowsRemoteBlockAttack(user, event.getPos()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void rightBlock(PlayerInteractEvent.RightClickBlock event) {
        if (cannotInteract(event.getEntity(), user -> event.getHand() == RopeArmEntity.HAND
                && RopeArmEntity.allowsRemoteBlockUse(user, event.getPos()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void rightItem(PlayerInteractEvent.RightClickItem event) {
        if (cannotInteract(event.getEntity(), user -> event.getHand() == RopeArmEntity.HAND
                && RopeArmEntity.allowsRemoteItemUse(user))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void entity(PlayerInteractEvent.EntityInteract event) {
        if (cannotInteract(event.getEntity(), user -> event.getHand() == RopeArmEntity.HAND
                && RopeArmEntity.allowsRemoteEntityUse(user, event.getTarget()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void entitySpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (cannotInteract(event.getEntity(), user -> event.getHand() == RopeArmEntity.HAND
                && RopeArmEntity.allowsRemoteEntityUse(user, event.getTarget()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void useItem(LivingEntityUseItemEvent.Start event) {
        if (cannotInteract(event.getEntity(), user -> RopeArmEntity.allowsRemoteItemUseStart(user, event.getItem()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        BodyTravelEffect.end(event.getEntity());
        RopeArmEntity.end(event.getEntity());
    }

    @SubscribeEvent
    public static void travelDimension(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof LivingEntity living) {
            BodyTravelEffect.end(living);
            RopeArmEntity.end(living);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        BodyTravelEffect.end(event.getEntity());
        RopeArmEntity.end(event.getEntity());
    }

    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        RopeArmEntity.forgetAll();
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity living) BodyTravelEffect.end(living);
    }
}
