package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;

@EventBusSubscriber(modid = CheapTrickAddon.MOD_ID)
public final class MobAggression {
    // Values must not keep their mob or server alive. This ledger never crosses an entity reload.
    private static final Map<MinecraftServer, Map<Mob, Hostility>> HOSTILITY = new WeakHashMap<>();

    private MobAggression() {
    }

    public static void tick(MinecraftServer server, LivingEntity carrier) {
        List<LivingEntity> targets = new ArrayList<>();
        if (CheapTrickConfig.hostilityAllPlayers()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (isValidTarget(player)) {
                    targets.add(player);
                }
            }
        } else if (isValidTarget(carrier)) {
            targets.add(carrier);
        }

        if (targets.isEmpty()) {
            return;
        }

        Set<LivingEntity> targetSet = new HashSet<>(targets);
        Map<Mob, Hostility> affected = HOSTILITY.computeIfAbsent(server, ignored -> new WeakHashMap<>());
        affected.keySet().removeIf(mob -> !mob.isAlive());
        UUID carrierId = carrier.getUUID();
        double radius = CheapTrickConfig.hostilityRadius();
        boolean tamedAllowed = CheapTrickConfig.hostilityAffectsTamed();

        for (LivingEntity target : targets) {
            AABB searchBox = target.getBoundingBox().inflate(radius);
            for (Mob mob : target.level().getEntitiesOfClass(Mob.class, searchBox,
                    candidate -> candidate != target && candidate.isAlive() && !candidate.isNoAi() && canBeAggressive(candidate, tamedAllowed))) {
                Hostility changes = affected.get(mob);
                if (changes == null || !changes.carrierId.equals(carrierId)) {
                    changes = new Hostility(carrierId);
                    affected.put(mob, changes);
                }
                apply(mob, target, targetSet, changes);
                if (changes.isEmpty()) {
                    affected.remove(mob);
                }
            }
        }
    }

    public static void release(MinecraftServer server, UUID carrierId) {
        Map<Mob, Hostility> affected = HOSTILITY.get(server);
        if (affected == null) {
            return;
        }
        var iterator = affected.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Hostility changes = entry.getValue();
            if (changes.carrierId.equals(carrierId)) {
                Mob mob = entry.getKey();
                iterator.remove();
                if (mob != null && mob.isAlive()) {
                    changes.restore(mob);
                }
            }
        }
        if (affected.isEmpty()) {
            HOSTILITY.remove(server);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMobTargetChange(LivingChangeTargetEvent event) {
        if (event.getTargetType() != LivingChangeTargetEvent.LivingTargetType.MOB_TARGET
                || !(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        Map<Mob, Hostility> affected = HOSTILITY.get(level.getServer());
        Hostility changes = affected == null ? null : affected.get(mob);
        if (changes != null && !changes.settingTarget) {
            // An independent setter owns the result even if it chooses the same target.
            changes.target = null;
        }
    }

    private static boolean isValidTarget(LivingEntity player) {
        return player.isAlive() && !player.isSpectator() && !(player instanceof Player p && p.isCreative());
    }

    private static boolean canBeAggressive(Mob mob, boolean tamedAllowed) {
        if (!CheapTrickConfig.isMobCategorySupported(mob.getType().getCategory())) {
            return false;
        }
        if (!tamedAllowed && mob instanceof TamableAnimal pet && pet.isTame()) {
            return false;
        }
        return mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) || mob instanceof NeutralMob;
    }

    private static void apply(Mob mob, LivingEntity nearbyTarget, Set<LivingEntity> targetSet, Hostility changes) {
        LivingEntity currentTarget = mob.getTarget();
        boolean retainsTarget = currentTarget != null && targetSet.contains(currentTarget)
                && currentTarget.level() == mob.level();
        LivingEntity attackTarget = retainsTarget ? currentTarget : nearbyTarget;

        if (!retainsTarget && mob instanceof TamableAnimal pet && (pet.isInSittingPose() || pet.isOrderedToSit())) {
            pet.setInSittingPose(false);
            pet.setOrderedToSit(false);
        }

        if (mob instanceof NeutralMob neutralMob) {
            changes.forceAnger(mob, neutralMob, currentTarget, attackTarget);
        }

        if (mob instanceof AbstractPiglin || mob instanceof Hoglin) {
            BrainChanges brain = changes.brainChanges(mob.getBrain());
            if (!retainsTarget) {
                // These mobs read ATTACK_TARGET instead of the goal selector's target field.
                brain.write(mob, MemoryModuleType.ATTACK_TARGET, attackTarget, Long.MAX_VALUE);
                brain.write(mob, MemoryModuleType.AVOID_TARGET, null, 0);
                brain.write(mob, MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, null, 0);
            }
            if (mob instanceof AbstractPiglin) {
                // Piglins use this UUID to validate an active attack target.
                brain.write(mob, MemoryModuleType.ANGRY_AT, attackTarget.getUUID(), 600);
            }
        } else if (!retainsTarget) {
            changes.forceTarget(mob, currentTarget, attackTarget);
        }
    }

    private static boolean retaliatingAgainst(Mob mob, @Nullable LivingEntity target, int hurtTimestamp) {
        return target != null && mob.getLastHurtByMob() == target && mob.getLastHurtByMobTimestamp() != hurtTimestamp;
    }

    @Nullable
    private static <T> T stillValid(Mob mob, @Nullable T value) {
        if (value instanceof LivingEntity entity && (!entity.isAlive() || entity.level() != mob.level())) {
            return null;
        }
        return value;
    }

    private static final class Hostility {
        private final UUID carrierId;
        private TargetChange target;
        private AngerChange anger;
        private BrainChanges brain;
        private boolean settingTarget;

        private Hostility(UUID carrierId) {
            this.carrierId = carrierId;
        }

        private boolean isEmpty() {
            return target == null && anger == null && (brain == null || brain.memories.isEmpty());
        }

        private BrainChanges brainChanges(Brain<?> current) {
            if (brain == null || brain.brain.get() != current) {
                brain = new BrainChanges(current);
            }
            return brain;
        }

        private void forceTarget(Mob mob, @Nullable LivingEntity current, LivingEntity forced) {
            WeakReference<LivingEntity> previous = target != null && target.owns(mob, current)
                    ? target.previous() : new WeakReference<>(current);
            settingTarget = true;
            try {
                mob.setTarget(forced);
            } finally {
                settingTarget = false;
            }
            // NeoForge can veto or redirect this setter.
            if (mob.getTarget() == forced) {
                target = new TargetChange(previous, new WeakReference<>(forced), mob.getLastHurtByMobTimestamp());
            } else if (target != null && !target.owns(mob, mob.getTarget())) {
                target = null;
            }
        }

        private void forceAnger(Mob mob, NeutralMob neutral, @Nullable LivingEntity current, LivingEntity forced) {
            UUID previousId = neutral.getPersistentAngerTarget();
            int previousTime = neutral.getRemainingPersistentAngerTime();
            boolean refreshing = anger != null && anger.owns(mob, neutral);
            AngerBefore previous = refreshing
                    ? anger.previous() : new AngerBefore(previousId, previousTime, mob.tickCount,
                            current instanceof Player && !(mob instanceof Bee)
                                    && Objects.equals(previousId, current.getUUID()));
            neutral.setPersistentAngerTarget(forced.getUUID());
            neutral.startPersistentAngerTimer();
            UUID forcedId = neutral.getPersistentAngerTarget();
            int forcedTime = neutral.getRemainingPersistentAngerTime();
            if (forced.getUUID().equals(forcedId)
                    && (refreshing || !Objects.equals(previousId, forcedId) || previousTime != forcedTime)) {
                anger = new AngerChange(previous, new WeakReference<>(forced), forcedId, forcedTime,
                        mob.tickCount, mob.getLastHurtByMobTimestamp());
            } else {
                anger = null;
            }
        }

        private void restore(Mob mob) {
            boolean restoreTarget = target != null && target.owns(mob, mob.getTarget());
            if (anger != null && mob instanceof NeutralMob neutral && anger.owns(mob, neutral)) {
                anger.previous().restore(mob, neutral);
            }
            if (restoreTarget) {
                mob.setTarget(stillValid(mob, target.previous().get()));
            }
            if (brain != null && brain.brain.get() == mob.getBrain()) {
                brain.restore(mob);
            }
        }
    }

    private record TargetChange(WeakReference<LivingEntity> previous, WeakReference<LivingEntity> forced,
                                int hurtTimestamp) {
        private boolean owns(Mob mob, @Nullable LivingEntity current) {
            return current != null && forced.get() == current && !retaliatingAgainst(mob, current, hurtTimestamp);
        }
    }

    private record AngerBefore(@Nullable UUID target, int time, int capturedTick, boolean pausesForPlayer) {
        private void restore(Mob mob, NeutralMob neutral) {
            int remaining = pausesForPlayer || time <= 0 ? time : Math.max(0, time - (mob.tickCount - capturedTick));
            neutral.setPersistentAngerTarget(time > 0 && remaining == 0 ? null : target);
            neutral.setRemainingPersistentAngerTime(remaining);
        }
    }

    private record AngerChange(AngerBefore previous, WeakReference<LivingEntity> forcedEntity, UUID forcedTarget,
                               int forcedTime, int appliedTick, int hurtTimestamp) {
        private boolean owns(Mob mob, NeutralMob neutral) {
            if (!forcedTarget.equals(neutral.getPersistentAngerTarget())
                    || retaliatingAgainst(mob, forcedEntity.get(), hurtTimestamp)) {
                return false;
            }
            int time = neutral.getRemainingPersistentAngerTime();
            int elapsed = mob.tickCount - appliedTick;
            // Vanilla freezes the anger timer while actively targeting a player.
            return time == forcedTime || (mob instanceof Bee || !(mob.getTarget() instanceof Player))
                    && time > 0 && time == forcedTime - elapsed;
        }
    }

    private static final class BrainChanges {
        private final WeakReference<Brain<?>> brain;
        private final Map<MemoryModuleType<?>, MemoryChange<?>> memories = new HashMap<>();

        private BrainChanges(Brain<?> brain) {
            this.brain = new WeakReference<>(brain);
        }

        private void restore(Mob mob) {
            Brain<?> current = mob.getBrain();
            memories.values().forEach(memory -> memory.restore(mob, current));
        }

        @SuppressWarnings("unchecked")
        private <T> void write(Mob mob, MemoryModuleType<T> type, @Nullable T value, long duration) {
            Brain<?> current = mob.getBrain();
            ExpirableValue<?> before = memoryCell(current, type);
            if (before == null && value == null) {
                return;
            }
            MemoryChange<T> prior = (MemoryChange<T>) memories.get(type);
            MemoryBefore<T> previous = prior != null && prior.owns(before)
                    ? prior.previous() : MemoryBefore.capture(current, type, before, mob.tickCount);
            setMemory(current, type, value, duration);
            ExpirableValue<?> after = memoryCell(current, type);
            if (after != before) {
                memories.put(type, new MemoryChange<>(type, previous, Optional.ofNullable(after).map(WeakReference::new)));
            }
        }
    }

    @SuppressWarnings("deprecation")
    @Nullable
    private static ExpirableValue<?> memoryCell(Brain<?> brain, MemoryModuleType<?> type) {
        // Each setMemory creates a new cell, even when the new value and duration are equal.
        return brain.getMemories().getOrDefault(type, Optional.empty()).orElse(null);
    }

    private static <T> void setMemory(Brain<?> brain, MemoryModuleType<T> type, @Nullable T value, long duration) {
        if (value == null || duration <= 0) {
            brain.eraseMemory(type);
        } else if (duration == Long.MAX_VALUE) {
            brain.setMemory(type, value);
        } else {
            brain.setMemoryWithExpiry(type, value, duration);
        }
    }

    private record MemoryBefore<T>(Supplier<T> value, long duration, int capturedTick) {
        private static <T> MemoryBefore<T> capture(Brain<?> brain, MemoryModuleType<T> type,
                                                    @Nullable ExpirableValue<?> cell, int tick) {
            return cell == null ? new MemoryBefore<>(() -> null, 0, tick)
                    : new MemoryBefore<>(weakIfEntity(brain.getMemory(type).orElse(null)), cell.getTimeToLive(), tick);
        }

        @SuppressWarnings("unchecked")
        private static <T> Supplier<T> weakIfEntity(@Nullable T value) {
            if (value instanceof LivingEntity entity) {
                WeakReference<LivingEntity> reference = new WeakReference<>(entity);
                return () -> (T) reference.get();
            }
            return () -> value;
        }

        private long remainingAt(int tick) {
            return duration == Long.MAX_VALUE ? duration : duration - ((long) tick - capturedTick);
        }
    }

    private record MemoryChange<T>(MemoryModuleType<T> type, MemoryBefore<T> previous,
                                   Optional<WeakReference<ExpirableValue<?>>> forced) {
        private boolean owns(@Nullable ExpirableValue<?> cell) {
            return forced.isEmpty() ? cell == null : cell != null && forced.get().get() == cell;
        }

        private void restore(Mob mob, Brain<?> brain) {
            if (owns(memoryCell(brain, type))) {
                setMemory(brain, type, stillValid(mob, previous.value().get()), previous.remainingAt(mob.tickCount));
            }
        }
    }
}
