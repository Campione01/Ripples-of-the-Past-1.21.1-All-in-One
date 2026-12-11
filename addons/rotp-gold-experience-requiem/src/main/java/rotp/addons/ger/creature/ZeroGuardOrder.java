package rotp.addons.ger.creature;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * 歸零護衛 (Zero Guard): the creature keeps within {@link #KEEP} blocks of its ward (its issuer, or a friend of his
 * given) and takes the hits meant for him from an attacker within {@link #REACH} blocks of it: the hit lands on the
 * creature instead, whose Requiem reflection answers it. A ward gone, dead or elsewhere ends it.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class ZeroGuardOrder implements OrderBehaviour {
    public static final double SECONDS = 60.0D;
    public static final double COOLDOWN_SECONDS = 60.0D;
    public static final float STAMINA = 20.0F;
    public static final double KEEP = 2.0D;
    public static final double REACH = 3.0D;
    private static final double SPEED = 1.3D;
    private static final int CHECK_INTERVAL = 10;
    // each ward's guards, while their orders run (server thread)
    private static final Map<UUID, Set<UUID>> GUARDS = new HashMap<>();

    @Override
    public void start(OrderContext order, boolean resumed) {
        Entity ward = ward(order);
        if (ward != null) {
            GUARDS.computeIfAbsent(ward.getUUID(), id -> new LinkedHashSet<>()).add(order.creature().getUUID());
            order.request(MoveDirective.follow(ward, SPEED, 1.0D, KEEP));
        }
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        if (order.creature().tickCount % CHECK_INTERVAL == 0) {
            Entity ward = ward(order);
            if (ward == null || !ward.isAlive() || ward.level() != order.creature().level()) {
                return OrderEndReason.TARGET_LOST;
            }
        }
        return null;
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        UUID creature = order.creature().getUUID();
        GUARDS.values().forEach(guards -> guards.remove(creature));
        GUARDS.values().removeIf(Set::isEmpty);
    }

    // its issuer, or a friend of his (a player of his team, his own creature)
    @Override
    @Nullable
    public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
        if (param.shape() != OrderParam.Shape.ENTITY) {
            return null;
        }
        Entity ward = creature.level() instanceof ServerLevel level ? param.resolveEntity(level) : null;
        return ward instanceof LivingEntity living && (living == issuer || CreatureBonds.relation(creature, living).isFriendly())
                ? null : CreatureOrders.REFUSED_BAD_PARAM;
    }

    @Nullable
    private static Entity ward(OrderContext order) {
        return order.param().shape() == OrderParam.Shape.ENTITY ? order.paramEntity() : order.issuerPlayer();
    }

    /** Whether the creature guards this ward now. */
    public static boolean guards(Mob creature, Entity ward) {
        Set<UUID> guards = GUARDS.get(ward.getUUID());
        return guards != null && guards.contains(creature.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onWardHurt(LivingIncomingDamageEvent event) {
        LivingEntity ward = event.getEntity();
        Set<UUID> guards = GUARDS.get(ward.getUUID());
        if (guards == null || !(ward.level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == ward) {
            return;
        }
        for (UUID id : guards) {
            if (level.getEntity(id) instanceof Mob guard && guard.isAlive() && guard != attacker
                    && guard.distanceTo(attacker) <= REACH) {
                event.setCanceled(true);
                guard.hurt(event.getSource(), event.getAmount());
                return;
            }
        }
    }
}
