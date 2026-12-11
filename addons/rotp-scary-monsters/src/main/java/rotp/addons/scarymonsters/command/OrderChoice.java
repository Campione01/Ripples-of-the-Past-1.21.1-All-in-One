package rotp.addons.scarymonsters.command;

import java.util.Comparator;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;

/**
 * What the Disguise slot does with what its user aims at: his own dinosaur made from an object poses as its source to
 * spring on a foe who uses it; a foe draws his nearest explosive dinosaur's self-destruct. The slot reads no other key:
 * its Variation is Reveal Dinosaurs, and the other pose triggers are the dinosaur's panel's mode buttons (A18).
 */
public final class OrderChoice {
    private OrderChoice() {}

    public static boolean useDisguiseSlot(ServerPlayer owner) {
        Entity aimed = OrderAim.entity(owner, LivingEntity.class::isInstance);
        if (aimed instanceof ScaryDinosaurEntity dinosaur && owner.getUUID().equals(dinosaur.getOwnerUuid())
                && SourcePose.canPose(dinosaur)) {
            owner.displayClientMessage(CreatureOrders.issue(owner, dinosaur, DinosaurOrders.POSE_AS_SOURCE.get(),
                    OrderParam.mode(SourcePose.ON_USE)).message(), true);
            return true;
        }
        if (aimed instanceof LivingEntity target && SelfDestructOrder.mayTarget(owner, target)) {
            double range = CreatureOrders.MAX_PARAM_DISTANCE;
            var closest = owner.serverLevel().getEntitiesOfClass(ScaryDinosaurEntity.class,
                            target.getBoundingBox().inflate(range), dinosaur -> SelfDestructOrder.supports(dinosaur)
                                    && owner.getUUID().equals(dinosaur.getOwnerUuid())
                                    && dinosaur.distanceToSqr(target) <= range * range
                                    && !CreatureBonds.relation(dinosaur, target).isFriendly())
                    .stream().min(Comparator.comparingDouble(dinosaur -> dinosaur.distanceToSqr(target)));
            if (closest.isPresent()) {
                owner.displayClientMessage(CreatureOrders.issue(owner, closest.get(), DinosaurOrders.SELF_DESTRUCT.get(),
                        OrderParam.entity(target)).message(), true);
                return true;
            }
        }
        return false;
    }
}
