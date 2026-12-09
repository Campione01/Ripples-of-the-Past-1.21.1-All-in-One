package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.creature.TargetDirective;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * 替身出擊: an Attack with the creature's Stand out, brought to its target by the Stand-combat approach whatever way of
 * fighting its kind has. Ends with the target, as an Attack does.
 */
public final class StandAssaultOrder implements OrderBehaviour {
    private static final int ENGAGE_INTERVAL = 10;

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (denied(order.creature())) {
            return;
        }
        LivingEntity target = target(order);
        if (target != null) {
            summon(order.creature());
            order.request(TargetDirective.of(target));
            StandCombatControl.engage(order.creature(), target, false, true);
        }
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        Mob creature = order.creature();
        if (denied(creature)) {
            return OrderEndReason.CANCELLED;
        }
        LivingEntity target = target(order);
        if (target == null) {
            return OrderEndReason.TARGET_LOST;
        }
        if (CreatureBonds.relation(creature, target).isFriendly()) {
            return OrderEndReason.TARGET_FRIENDLY;
        }
        ControlHandle held = order.handle(ControlSlot.TARGET);
        if (held == null || ((TargetDirective) held.directive()).target() != target) {
            order.request(TargetDirective.of(target));
        }
        if (creature.tickCount % ENGAGE_INTERVAL == 0) {
            summon(creature);
            StandCombatControl.engage(creature, target, false, true);
        }
        return null;
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        StandCombatControl.disengage(order.creature());
    }

    @Override
    public void suspend(OrderContext order) {
        StandCombatControl.disengage(order.creature());
    }

    @Override
    @Nullable
    public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
        return denied(creature) ? "stand_use_denied" : null;
    }

    private static boolean denied(Mob creature) {
        return MobStandAI.use(creature) == MobStandAI.Use.DENY;
    }

    static void summon(Mob creature) {
        StandPower power = StandPower.get(creature);
        if (power != null && !power.isSummoned() && MobStandAI.maySummon(creature, power)) {
            power.getPowerType().summon(creature, power);
        }
    }

    @Nullable
    private static LivingEntity target(OrderContext order) {
        Entity entity = order.paramEntity();
        return entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved() ? living : null;
    }
}
