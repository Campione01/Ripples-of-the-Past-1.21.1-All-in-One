package rotp.core.impl.stands.goldexperience.orders;

import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.Relation;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/**
 * 偵察: a flier goes to the point and keeps over it; every second the monsters and the foes within
 * {@link #SPOT_RADIUS} blocks of it are outlined for its issuer alone (CreatureOutlines#markFor) for
 * {@link #MARK_TICKS} ticks. Nobody else sees them, and they do not know.
 */
public final class ScoutOrder implements OrderBehaviour {
    public static final double SPOT_RADIUS = 12.0D;
    public static final int MARK_TICKS = 200;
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
        ServerPlayer issuer = creature.tickCount % SCAN_INTERVAL == 0 ? order.issuerPlayer() : null;
        if (issuer != null && issuer.level() == creature.level()) {
            List<LivingEntity> spotted = creature.level().getEntitiesOfClass(LivingEntity.class,
                    creature.getBoundingBox().inflate(SPOT_RADIUS), other -> other != issuer && isFoe(creature, other));
            CreatureOutlines.markFor(issuer, spotted, MARK_TICKS, CreatureOutlines.FOE_RGB);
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
