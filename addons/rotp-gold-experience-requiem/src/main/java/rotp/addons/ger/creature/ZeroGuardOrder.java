package rotp.addons.ger.creature;

import java.util.HashMap;
import java.util.HashSet;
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
import rotp.core.api.timestop.StoppedTime;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * 歸零護衛 (Zero Guard): the creature keeps within {@link #KEEP} blocks of its ward (its issuer, or a friend of his
 * given) and takes hits for its ward within {@link #REACH} blocks. The creature's Requiem reflection can then answer
 * the hit. A ward gone, dead or elsewhere ends the order.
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
    // Each ward's guards, while their orders run in that level.
    private static final Map<ServerLevel, Map<UUID, Set<UUID>>> GUARDS = new HashMap<>();
    private static final ThreadLocal<Set<LivingEntity>> REDIRECT_WARDS = ThreadLocal.withInitial(HashSet::new);

    @Override
    public void start(OrderContext order, boolean resumed) {
        registerGuard(order);
    }

    @Override
    @Nullable
    public OrderEndReason tick(OrderContext order) {
        return order.creature().tickCount % CHECK_INTERVAL == 0 && !registerGuard(order)
                ? OrderEndReason.TARGET_LOST : null;
    }

    private static boolean registerGuard(OrderContext order) {
        Mob creature = order.creature();
        Entity ward = ward(order);
        if (!(creature.level() instanceof ServerLevel level)
                || !(ward instanceof LivingEntity) || !ward.isAlive() || ward.level() != level) {
            return false;
        }
        Set<UUID> guards = GUARDS.computeIfAbsent(level, ignored -> new HashMap<>())
                .computeIfAbsent(ward.getUUID(), ignored -> new LinkedHashSet<>());
        if (guards.add(creature.getUUID())) {
            order.request(MoveDirective.follow(ward, SPEED, 1.0D, KEEP));
        }
        return true;
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        suspend(order);
    }

    @Override
    public void suspend(OrderContext order) {
        Mob creature = order.creature();
        if (creature.level() instanceof ServerLevel level) {
            Map<UUID, Set<UUID>> wards = GUARDS.get(level);
            if (wards != null) {
                UUID ward = order.param().shape() == OrderParam.Shape.ENTITY ? order.param().entityId() : order.issuer();
                wards.computeIfPresent(ward, (id, guards) -> {
                    guards.remove(creature.getUUID());
                    return guards.isEmpty() ? null : guards;
                });
                if (wards.isEmpty()) {
                    GUARDS.remove(level);
                }
            }
        }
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
        return creature.level() == ward.level()
                && GUARDS.getOrDefault(ward.level(), Map.of())
                        .getOrDefault(ward.getUUID(), Set.of()).contains(creature.getUUID());
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof LivingEntity && event.getLevel() instanceof ServerLevel level) {
            Map<UUID, Set<UUID>> wards = GUARDS.get(level);
            if (wards != null) {
                UUID id = entity.getUUID();
                wards.remove(id);
                if (entity instanceof Mob) {
                    wards.values().removeIf(guards -> guards.remove(id) && guards.isEmpty());
                }
                if (wards.isEmpty()) {
                    GUARDS.remove(level);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GUARDS.keySet().removeIf(level -> level.getServer() == event.getServer());
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onWardHurt(LivingIncomingDamageEvent event) {
        LivingEntity ward = event.getEntity();
        if (!(ward.level() instanceof ServerLevel level)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == ward) {
            return;
        }
        Set<UUID> guards = GUARDS.getOrDefault(level, Map.of()).get(ward.getUUID());
        if (guards == null) {
            return;
        }
        Set<LivingEntity> visited = REDIRECT_WARDS.get();
        if (!visited.add(ward)) {
            return;
        }
        try {
            for (UUID id : guards) {
                if (level.getEntity(id) instanceof Mob guard && guard.isAlive() && guard != attacker && !StoppedTime.holds(guard)
                        && !visited.contains(guard) && guard.distanceToSqr(ward) <= REACH * REACH) {
                    event.setCanceled(true);
                    guard.hurt(event.getSource(), event.getAmount());
                    return;
                }
            }
        }
        finally {
            visited.remove(ward);
            if (visited.isEmpty()) {
                REDIRECT_WARDS.remove();
            }
        }
    }
}
