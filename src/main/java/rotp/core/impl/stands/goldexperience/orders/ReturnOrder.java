package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.TargetDirective;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CreatureOrderState;
import rotp.core.subsystems.mobcontrol.MobControlState;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

public class ReturnOrder implements OrderBehaviour {
    private static final String LOST = "GEReturnTargetLost";
    private static final String CAST = "GEReturnCasting";
    private static final String TOUCHED = "GEReturnTouched";

    public enum Trigger { TIMER, ATTACK_TARGET, CHOSEN_ENTITY, TRAP }

    private final Trigger trigger;

    public ReturnOrder(Trigger trigger) {
        this.trigger = trigger;
    }

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (!resumed) {
            CreatureOrderState.get(order.creature()).stopAll(OrderEndReason.REPLACED,
                    held -> held != order && held.type().behaviour() instanceof ReturnOrder);
        }
        if (trigger == Trigger.CHOSEN_ENTITY && order.ticksLeft() > 0 && !order.data().getBoolean(CAST)) {
            Entity target = chosenTarget(order);
            if (target != null) {
                follow(order, target);
            }
        }
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        Mob creature = order.creature();
        if (!creature.isAlive()) {
            return OrderEndReason.CANCELLED;
        }
        if (order.data().getBoolean(CAST)) {
            GECreatedLifeformEffect record = record(order);
            if (record != null && !record.tickReturnCast(creature)) {
                return null;
            }
            return order.data().getBoolean(TOUCHED) ? OrderEndReason.COMPLETED : OrderEndReason.EXPIRED;
        }
        Entity touched = switch (trigger) {
            case TIMER -> null;
            case ATTACK_TARGET -> touching(creature, attackTarget(creature));
            case CHOSEN_ENTITY -> {
                Entity target = chosenTarget(order);
                if (target == null) {
                    order.release(ControlSlot.MOVE);
                } else if (order.handle(ControlSlot.MOVE) == null) {
                    follow(order, target);
                }
                yield touching(creature, target);
            }
            case TRAP -> (creature.tickCount & 1) == 0 ? hostileContact(creature) : null;
        };
        return touched != null ? beginReturn(order, touched, true) : null;
    }

    @Override
    public boolean ticksWhileUnloaded() {
        return true;
    }

    @Override
    @Nullable
    public OrderEndReason expire(OrderContext order) {
        if (!order.creature().isAlive()) {
            return OrderEndReason.CANCELLED;
        }
        return order.data().getBoolean(CAST) ? null : beginReturn(order, attackTarget(order.creature()), false);
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        if (order.data().getBoolean(CAST) && reason != OrderEndReason.COMPLETED && reason != OrderEndReason.EXPIRED) {
            GECreatedLifeformEffect record = GECreatedLifeformEffect.returnRecord(order.creature(), order.issuer());
            if (record != null) {
                record.cancelReturnCast();
            }
        }
    }

    @Nullable
    private static OrderEndReason beginReturn(OrderContext order, @Nullable Entity target, boolean touched) {
        GECreatedLifeformEffect record = record(order);
        if (record != null && record.useSourceAndReturn(order.creature(), target, touched)) {
            order.release(ControlSlot.MOVE);
            order.data().putBoolean(CAST, true);
            order.data().putBoolean(TOUCHED, touched);
            return null;
        }
        return touched ? OrderEndReason.COMPLETED : OrderEndReason.EXPIRED;
    }

    @Nullable
    private static GECreatedLifeformEffect record(OrderContext order) {
        ServerPlayer owner = order.issuerPlayer();
        if (owner != null && GoldExperienceLifeformRoster.revertAbility(StandPower.get(owner)) == null) {
            return null;
        }
        return GECreatedLifeformEffect.returnRecord(order.creature(), order.issuer());
    }

    @Nullable
    private static Entity chosenTarget(OrderContext order) {
        if (order.data().getBoolean(LOST)) {
            return null;
        }
        Entity target = order.paramEntity();
        if (!valid(order.creature(), target)) {
            order.data().putBoolean(LOST, true);
            return null;
        }
        return target;
    }

    private static void follow(OrderContext order, Entity target) {
        order.request(MoveDirective.follow(target, HomingOrder.SPEED, 0.0D, 0.0D));
    }

    @Nullable
    private static LivingEntity attackTarget(Mob creature) {
        MobControlState.Request request = MobControlState.get(creature).winner(ControlSlot.TARGET);
        if (request != null && request.directive() instanceof TargetDirective directive) {
            LivingEntity target = directive.target();
            return valid(creature, target) ? target : null;
        }
        return null;
    }

    @Nullable
    private static Entity touching(Mob creature, @Nullable Entity target) {
        return valid(creature, target) && contactBox(creature).intersects(target.getBoundingBox()) ? target : null;
    }

    private static boolean valid(Mob creature, @Nullable Entity target) {
        return target != null && target != creature && target.isAlive() && !target.isRemoved()
                && target.level() == creature.level();
    }

    private static AABB contactBox(Mob creature) {
        return creature.getBoundingBox().inflate(0.25D);
    }

    @Nullable
    private static LivingEntity hostileContact(Mob creature) {
        return creature.level().getEntitiesOfClass(LivingEntity.class, contactBox(creature),
                target -> valid(creature, target) && CreatureBonds.relation(creature, target) == Relation.HOSTILE)
                .stream().min(java.util.Comparator.comparingDouble(creature::distanceToSqr)).orElse(null);
    }
}
