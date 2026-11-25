package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.TargetDirective;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * 歸巢 (the snake from Baby Face's remnant goes back to Melone): goes to the origin of its source, the entity given; it
 * attacks it, unless that is its owner's or a friend, a player its owner may not harm, or it cannot fight, and then it
 * stays with it. Ends with the origin.
 */
public final class HomingOrder implements OrderBehaviour {
    static final double SPEED = 1.2D;
    static final double NEAR = 2.0D;
    static final double FAR = 4.0D;
    private static final int AIM_INTERVAL = 10;

    @Override
    public void start(OrderContext order, boolean resumed) {
        LivingEntity origin = origin(order);
        if (origin != null) {
            aim(order, origin);
        }
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        LivingEntity origin = origin(order);
        if (origin == null) {
            return OrderEndReason.TARGET_LOST;
        }
        if (order.creature().tickCount % AIM_INTERVAL == 0) {
            aim(order, origin);
        }
        return null;
    }

    private static void aim(OrderContext order, LivingEntity origin) {
        Mob creature = order.creature();
        if (strikes(order, creature, origin)) {
            order.release(ControlSlot.MOVE);
            ControlHandle held = order.handle(ControlSlot.TARGET);
            if (held == null || ((TargetDirective) held.directive()).target() != origin) {
                order.request(TargetDirective.of(origin));
            }
        }
        else {
            order.release(ControlSlot.TARGET);
            ControlHandle held = order.handle(ControlSlot.MOVE);
            if (held == null || ((MoveDirective) held.directive()).entity() != origin) {
                order.request(MoveDirective.follow(origin, SPEED, NEAR, FAR));
            }
        }
    }

    /** Whether the creature goes for its origin rather than staying with it. */
    static boolean strikes(OrderContext order, Mob creature, LivingEntity origin) {
        if (!CreatureTraits.hasAny(MobControlState.get(creature).traits(), CreatureTraits.CAN_ATTACK | CreatureTraits.HAS_STAND)
                || CreatureBonds.relation(creature, origin).isFriendly()) {
            return false;
        }
        ServerPlayer issuer = order.issuerPlayer();
        return !(origin instanceof Player player) || issuer == null || issuer.canHarmPlayer(player);
    }

    @Nullable
    private static LivingEntity origin(OrderContext order) {
        Entity entity = order.paramEntity();
        return entity instanceof LivingEntity living && living.isAlive() && living.level() == order.creature().level()
                ? living : null;
    }
}
