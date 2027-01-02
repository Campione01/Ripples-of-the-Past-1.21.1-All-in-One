package rotp.addons.tusk.util;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class ExecutionDeathLock {
    private static final Map<LivingEntity, Hold> HOLDS = new IdentityHashMap<>();

    private ExecutionDeathLock() {
    }

    public static boolean held(LivingEntity victim) {
        return victim.level() instanceof ServerLevel && HOLDS.containsKey(victim);
    }

    public static boolean pendingDeath(LivingEntity victim) {
        Hold hold = victim.level() instanceof ServerLevel ? HOLDS.get(victim) : null;
        return hold != null && hold.lethalSource != null;
    }

    public static void acquire(LivingEntity victim, TuskEntity stand) {
        if (victim.level() instanceof ServerLevel && victim.isAlive()) {
            HOLDS.computeIfAbsent(victim, ignored -> new Hold()).stands.add(stand);
        }
    }

    public static void release(LivingEntity victim, TuskEntity stand) {
        Hold hold = HOLDS.get(victim);
        if (hold == null || !hold.stands.remove(stand) || !hold.stands.isEmpty()) {
            return;
        }
        HOLDS.remove(victim);
        if (hold.lethalSource != null && !victim.isRemoved()) {
            victim.setHealth(0.0F);
            victim.die(hold.lethalSource);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel)) {
            return;
        }
        Hold hold = HOLDS.get(victim);
        float damage = event.getNewDamage();
        if (hold != null && damage > 0.0F && damage >= victim.getHealth() + victim.getAbsorptionAmount()) {
            hold.lethalSource = event.getSource();
            event.setNewDamage(Math.max(0.0F, victim.getHealth() - 1.0F));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel)) {
            return;
        }
        Hold hold = HOLDS.get(victim);
        if (hold != null) {
            hold.lethalSource = event.getSource();
            event.setCanceled(true);
            victim.setHealth(1.0F);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (LivingEntity victim : List.copyOf(HOLDS.keySet())) {
            Hold hold = HOLDS.get(victim);
            if (hold == null || victim.getServer() != event.getServer()) {
                continue;
            }
            for (TuskEntity stand : List.copyOf(hold.stands)) {
                if (victim.isRemoved() || !stand.isAlive() || stand.isRemoved() || !stand.executionHolds(victim)) {
                    release(victim, stand);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        HOLDS.keySet().removeIf(victim -> victim.getServer() == event.getServer());
    }

    private static final class Hold {
        private final Set<TuskEntity> stands = Collections.newSetFromMap(new IdentityHashMap<>());
        private DamageSource lethalSource;
    }
}
