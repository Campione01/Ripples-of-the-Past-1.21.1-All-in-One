package rotp.core.impl.stands.goldexperience.orders;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.Relation;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/**
 * 偵察: a flier goes to the point and keeps over it; every second the monsters and the foes within
 * {@link #SPOT_RADIUS} blocks of it glow for {@link #GLOW_TICKS} ticks.
 */
public final class ScoutOrder implements OrderBehaviour {
    public static final double SPOT_RADIUS = 12.0D;
    public static final int GLOW_TICKS = 200;
    static final double HOLD_RADIUS = 3.0D;
    private static final int SCAN_INTERVAL = 20;

    @Override
    public void start(OrderContext order, boolean resumed) {
        Vec3 point = order.param().position();
        if (point != null) {
            order.request(MoveDirective.to(point, 1.2D, HOLD_RADIUS));
        }
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        Mob creature = order.creature();
        if (creature.tickCount % SCAN_INTERVAL == 0) {
            for (LivingEntity spotted : creature.level().getEntitiesOfClass(LivingEntity.class,
                    creature.getBoundingBox().inflate(SPOT_RADIUS), other -> isFoe(creature, other))) {
                spotted.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false), creature);
            }
        }
        return null;
    }

    private static boolean isFoe(Mob creature, LivingEntity other) {
        if (other == creature || !other.isAlive() || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(other)) {
            return false;
        }
        Relation relation = CreatureBonds.relation(creature, other);
        return relation == Relation.HOSTILE || other instanceof Enemy && !relation.isFriendly();
    }
}
