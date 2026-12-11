package rotp.addons.frosttraveler.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.util.functions.DamageUtil;

/** Provenance for Cream Starter's temporary effects on another body. */
@EventBusSubscriber(modid = FrostTravelerAddon.MOD_ID)
public final class CreamOngoingEffects {
    private static final Map<LivingEntity, TargetEffects> TARGETS = new MapMaker().weakKeys().makeMap();
    private static final ThreadLocal<PendingEffect> APPLYING = new ThreadLocal<>();

    private CreamOngoingEffects() {}

    public static void apply(LivingEntity target, LivingEntity user, MobEffectInstance effect) {
        PendingEffect previous = APPLYING.get();
        APPLYING.set(new PendingEffect(target, effect, user.getUUID()));
        try {
            target.addEffect(effect);
        } finally {
            if (previous == null) {
                APPLYING.remove();
            } else {
                APPLYING.set(previous);
            }
        }
    }

    public static void ignite(LivingEntity target, LivingEntity user, int ticks) {
        int before = target.getRemainingFireTicks();
        DamageUtil.setOnFire(target, ticks, false);
        int after = target.getRemainingFireTicks();
        if (!target.level().isClientSide() && after > before && after > 0) {
            TargetEffects effects = TARGETS.computeIfAbsent(target, ignored -> new TargetEffects());
            if (effects.fire == null || !effects.fire.matches(target.tickCount, before)) {
                effects.fire = new Burn(target.tickCount, before);
            }
            effects.fire.extend(user.getUUID(), target.tickCount, after);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEffectAdded(MobEffectEvent.Added event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide()) {
            return;
        }
        MobEffectInstance incoming = event.getEffectInstance();
        PendingEffect pending = APPLYING.get();
        UUID owner = pending != null && pending.target() == target && pending.effect() == incoming
                ? pending.owner() : null;
        TargetEffects effects = TARGETS.get(target);
        if (effects == null) {
            if (owner == null) {
                return;
            }
            effects = TARGETS.computeIfAbsent(target, ignored -> new TargetEffects());
        }
        Holder<MobEffect> type = incoming.getEffect();
        MobEffectInstance old = event.getOldEffectInstance();
        if (target.getEffect(type) != old) {
            return;
        }
        TrackedEffect tracked = effects.status.get(type);
        if (tracked != null && !tracked.observe(old, target.tickCount)) {
            effects.status.remove(type);
            tracked = null;
        }
        if (tracked == null && owner != null) {
            tracked = new TrackedEffect(old, incoming, target.tickCount);
            effects.status.put(type, tracked);
        }
        if (tracked != null) {
            tracked.record(owner, incoming);
        }
    }

    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        if (event.isContact()) {
            // Contact follows the event's exact body list even when hitboxes overlap.
            for (LivingEntity target : event.getContactBodies()) {
                endEffects(event, target);
            }
            return;
        }
        ServerLevel level = event.getLevel();
        for (var box : event.getRegions()) {
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box,
                    entity -> TARGETS.containsKey(entity) && event.isInRange(entity))) {
                endEffects(event, target);
            }
        }
    }

    private static void endEffects(StandNullificationEvent.Others event, LivingEntity target) {
        TargetEffects effects = TARGETS.get(target);
        if (effects == null || !target.isAlive()) {
            return;
        }
        for (Holder<MobEffect> type : List.copyOf(effects.status.keySet())) {
            TrackedEffect tracked = effects.status.get(type);
            MobEffectInstance current = target.getEffect(type);
            if (tracked == null) {
                continue;
            }
            if (!tracked.observe(current, target.tickCount)
                    || tracked.endOtherOwners(event, target, type, current)) {
                effects.status.remove(type, tracked);
            }
        }
        Burn fire = effects.fire;
        if (fire != null) {
            if (fire.matches(target.tickCount, target.getRemainingFireTicks())) {
                if (fire.owners.keySet().removeIf(owner -> !event.isCaster(owner))) {
                    target.setRemainingFireTicks(fire.remaining(target.tickCount));
                }
            }
            if (fire.owners.isEmpty() || !fire.matches(target.tickCount, target.getRemainingFireTicks())) {
                effects.fire = null;
            }
        }
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity target)
                || target.level().isClientSide() || target.tickCount % 20 != 0) {
            return;
        }
        TargetEffects effects = TARGETS.get(target);
        if (effects == null) {
            return;
        }
        effects.status.entrySet().removeIf(entry -> !entry.getValue().observe(target.getEffect(entry.getKey()), target.tickCount)
                || !entry.getValue().hasLiveOwner());
        if (effects.fire != null && !effects.fire.matches(target.tickCount, target.getRemainingFireTicks())) {
            effects.fire = null;
        }
        if (effects.status.isEmpty() && effects.fire == null) {
            TARGETS.remove(target);
        }
    }

    private record PendingEffect(LivingEntity target, MobEffectInstance effect, UUID owner) {}

    private static final class TargetEffects {
        private final Map<Holder<MobEffect>, TrackedEffect> status = new HashMap<>();
        @Nullable private Burn fire;
    }

    private static final class Burn {
        private final long originalEnd;
        private final Map<UUID, Long> owners = new HashMap<>();

        private Burn(int now, int originalTicks) {
            originalEnd = (long) now + Math.max(0, originalTicks);
        }

        private void extend(UUID owner, int now, int ticks) {
            owners.values().removeIf(end -> end <= now);
            owners.put(owner, (long) now + ticks);
        }

        private int remaining(int now) {
            long end = originalEnd;
            for (long owned : owners.values()) {
                end = Math.max(end, owned);
            }
            return (int) Math.max(0L, end - now);
        }

        private boolean matches(int now, int actualTicks) {
            return actualTicks > 0 && actualTicks == remaining(now);
        }
    }

    private record Application(@Nullable UUID owner, MobEffectInstance effect, int tick) {
        private boolean isLive(int now) {
            for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
                if (layer.isInfiniteDuration() || layer.getDuration() > now - tick) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Vanilla merges in place. Keep the applications and check the live chain before unwinding any of them. */
    private static final class TrackedEffect {
        private final List<Application> history = new ArrayList<>();
        private MobEffectInstance installed;
        @Nullable private MobEffectInstance expected;
        private int entityTick;
        private int effectTicks;

        private TrackedEffect(@Nullable MobEffectInstance previous, MobEffectInstance incoming, int entityTick) {
            installed = previous != null ? previous : incoming;
            expected = copy(previous);
            this.entityTick = entityTick;
            if (previous != null) {
                history.add(new Application(null, copy(previous), 0));
            }
        }

        private boolean observe(@Nullable MobEffectInstance current, int now) {
            if (current == null || current != installed) {
                return false;
            }
            int elapsed = Math.max(0, now - entityTick);
            // An application can happen immediately before or after the body's effect tick.
            if (!sameChain(current, age(copy(expected), elapsed))) {
                if (elapsed > 0 && sameChain(current, age(copy(expected), elapsed - 1))) {
                    elapsed--;
                } else if (sameChain(current, age(copy(expected), elapsed + 1))) {
                    elapsed++;
                } else {
                    return false;
                }
            }
            effectTicks += elapsed;
            entityTick = now;
            expected = copy(current);
            history.removeIf(application -> !application.isLive(effectTicks));
            return true;
        }

        private void record(@Nullable UUID owner, MobEffectInstance incoming) {
            history.add(new Application(owner, copy(incoming), effectTicks));
            expected = merge(expected, incoming);
        }

        private boolean hasLiveOwner() {
            return history.stream().anyMatch(application -> application.owner() != null);
        }

        private boolean endOtherOwners(StandNullificationEvent.Others event, LivingEntity target,
                Holder<MobEffect> type, MobEffectInstance current) {
            List<Application> remaining = history.stream()
                    .filter(application -> application.owner() == null || event.isCaster(application.owner()))
                    .toList();
            if (remaining.size() == history.size()) {
                return !hasLiveOwner();
            }
            MobEffectInstance restored = null;
            int tick = 0;
            for (Application application : remaining) {
                restored = merge(age(restored, application.tick() - tick), application.effect());
                tick = application.tick();
            }
            restored = age(restored, effectTicks - tick);
            if (restored == null) {
                return target.removeEffect(type);
            }
            if (!sameChain(current, restored)) {
                target.forceAddEffect(restored, null);
                if (target.getEffect(type) != restored) {
                    return false;
                }
                installed = restored;
                expected = copy(restored);
            }
            history.clear();
            history.addAll(remaining);
            return !hasLiveOwner();
        }
    }

    private static MobEffectInstance merge(@Nullable MobEffectInstance effect, MobEffectInstance incoming) {
        if (effect == null) {
            return copy(incoming);
        }
        effect.update(incoming);
        return effect;
    }

    @Nullable
    private static MobEffectInstance copy(@Nullable MobEffectInstance effect) {
        if (effect == null) {
            return null;
        }
        MobEffectInstance copy = new MobEffectInstance(effect);
        copy.hiddenEffect = copy(effect.hiddenEffect);
        return copy;
    }

    @Nullable
    private static MobEffectInstance age(@Nullable MobEffectInstance effect, int ticks) {
        for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
            layer.duration = layer.mapDuration(duration -> Math.max(0, duration - ticks));
        }
        while (effect != null && effect.getDuration() == 0) {
            effect = effect.hiddenEffect;
        }
        return effect;
    }

    private static boolean sameChain(@Nullable MobEffectInstance left, @Nullable MobEffectInstance right) {
        while (left != null && right != null && left.equals(right) && left.getCures().equals(right.getCures())) {
            left = left.hiddenEffect;
            right = right.hiddenEffect;
        }
        return left == null && right == null;
    }
}
