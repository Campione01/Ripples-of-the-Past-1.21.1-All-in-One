package rotp.addons.frosttraveler.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.frosttraveler.FrostTravelerAddon;
import rotp.addons.frosttraveler.entity.SprayDose;
import rotp.addons.frosttraveler.overwrite.SprayDoseOverwriteProvider;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.util.functions.DamageUtil;

/** Provenance for Cream Starter's temporary effects on another body. */
@EventBusSubscriber(modid = FrostTravelerAddon.MOD_ID)
public final class CreamOngoingEffects {
    private static final Map<LivingEntity, TargetEffects> TARGETS = new MapMaker().weakKeys().makeMap();
    private static final ThreadLocal<PendingEffect> APPLYING = new ThreadLocal<>();
    private static final ThreadLocal<MobEffectInstance> REBUILDING = new ThreadLocal<>();
    private static final String SPRAY_HISTORY = "rotp_zcs:SprayHistory";
    // A recorded application never changes, so the history saved after every dose encodes each one only once.
    private static final Map<Application, CompoundTag> SAVED_APPLICATIONS = new MapMaker().weakKeys().makeMap();

    private CreamOngoingEffects() {}

    public static void apply(LivingEntity target, LivingEntity user, MobEffectInstance effect) {
        apply(target, user, effect, null);
    }

    public static void applySpray(LivingEntity target, LivingEntity user, MobEffectInstance effect,
            UUID projectile, boolean healing) {
        TargetEffects effects = TARGETS.computeIfAbsent(target, ignored -> new TargetEffects());
        apply(target, user, effect, new Shot(projectile, healing, ++effects.generation, null));
    }

    private static void apply(LivingEntity target, LivingEntity user, MobEffectInstance effect, @Nullable Shot shot) {
        PendingEffect previous = APPLYING.get();
        APPLYING.set(new PendingEffect(target, effect, user.getUUID(), shot));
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
        if (incoming == REBUILDING.get()) {
            return;
        }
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
            tracked.record(owner, incoming, owner == null ? null : pending.shot());
            effects.saveSprays(target);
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
                    || tracked.endOtherOwners(event, target, type)) {
                effects.status.remove(type, tracked);
            }
        }
        effects.saveSprays(target);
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
        if (!(event.getEntity() instanceof LivingEntity target) || target.level().isClientSide()) {
            return;
        }
        TargetEffects effects = TARGETS.get(target);
        if (effects == null) {
            return;
        }
        if (effects.hasSprays) {
            target.getPersistentData().getCompound(SPRAY_HISTORY).putInt("Clock", target.tickCount);
        }
        if (target.tickCount % 20 != 0) {
            return;
        }
        effects.status.entrySet().removeIf(entry -> !entry.getValue().observe(target.getEffect(entry.getKey()), target.tickCount)
                || !entry.getValue().hasLiveOwner());
        effects.saveSprays(target);
        if (effects.fire != null && !effects.fire.matches(target.tickCount, target.getRemainingFireTicks())) {
            effects.fire = null;
        }
        if (effects.status.isEmpty() && effects.fire == null) {
            TARGETS.remove(target);
        }
    }

    private record PendingEffect(LivingEntity target, MobEffectInstance effect, UUID owner, @Nullable Shot shot) {}

    private record Shot(UUID id, boolean healing, long order, @Nullable UUID record) {}

    public record SpraySelection(UUID shot, long generation, int remaining) {}

    /** A suppressed impact records only eligible, diluted timed layers. It never executes the hit again. */
    public static void holdSpray(LivingEntity target, LivingEntity user, List<MobEffectInstance> dose,
            UUID projectile, boolean healing, UUID record) {
        TargetEffects effects = TARGETS.computeIfAbsent(target, ignored -> new TargetEffects());
        Shot shot = new Shot(projectile, healing, ++effects.generation, record);
        for (MobEffectInstance layer : dose) {
            Holder<MobEffect> type = layer.getEffect();
            MobEffectInstance current = target.getEffect(type);
            TrackedEffect tracked = effects.status.get(type);
            if (tracked == null || !tracked.observe(current, target.tickCount)) {
                tracked = new TrackedEffect(current, null, target.tickCount);
                effects.status.put(type, tracked);
            }
            tracked.record(user.getUUID(), layer, shot);
        }
        effects.saveSprays(target);
        SprayImpacts.get(target.getServer()).bind(record, projectile, target.getUUID());
    }

    /** Inspect a copy. Asking for a quote must not age the native history or change the selected shot. */
    @Nullable
    public static SpraySelection latestSpray(LivingEntity target, boolean healing) {
        TargetEffects effects = TARGETS.get(target);
        if (effects == null || !effects.hasSprays) {
            return null;
        }
        Shot newest = null;
        int remaining = 0;
        for (var entry : effects.status.entrySet()) {
            TrackedEffect view = entry.getValue().snapshot(target, entry.getKey());
            if (view == null) {
                continue;
            }
            for (Application application : view.history) {
                Shot shot = application.shot();
                if (shot == null || shot.healing() != healing || shot.record() != null) {
                    continue;
                }
                if (newest == null || shot.order() > newest.order()) {
                    if (newest == null || !newest.id().equals(shot.id())) {
                        remaining = 0;
                    }
                    newest = shot;
                }
                if (newest.id().equals(shot.id())) {
                    remaining = Math.max(remaining, application.remaining(view.effectTicks));
                }
            }
        }
        return newest == null ? null : new SpraySelection(newest.id(), effects.generation, remaining);
    }

    public static boolean suppressSpray(LivingEntity target, UUID shot, UUID record) {
        return changeSpray(target, shot, null, record, false) == RestoreOutcome.ACTIVE;
    }

    public static RestoreOutcome restoreSpray(LivingEntity target, UUID shot, UUID record, boolean inspect) {
        return changeSpray(target, shot, record, null, inspect);
    }

    private record Change(Holder<MobEffect> type, TrackedEffect next, @Nullable MobEffectInstance before,
            @Nullable MobEffectInstance after) {}

    private static RestoreOutcome changeSpray(LivingEntity target, UUID id, @Nullable UUID from,
            @Nullable UUID to, boolean inspect) {
        TargetEffects effects = TARGETS.get(target);
        if (effects == null || !target.isAlive()) {
            return RestoreOutcome.FINISHED;
        }
        List<Change> changes = new ArrayList<>();
        for (var entry : effects.status.entrySet()) {
            if (entry.getValue().history.stream().noneMatch(a -> a.shot() != null && a.shot().id().equals(id))) {
                continue;
            }
            TrackedEffect next = entry.getValue().snapshot(target, entry.getKey());
            if (next == null) {
                return RestoreOutcome.SUPERSEDED;
            }
            boolean found = false;
            for (int i = 0; i < next.history.size(); i++) {
                Application application = next.history.get(i);
                Shot shot = application.shot();
                if (shot == null || !shot.id().equals(id)) {
                    continue;
                }
                if (!Objects.equals(shot.record(), from)) {
                    return RestoreOutcome.SUPERSEDED;
                }
                found = true;
                next.history.set(i, new Application(application.owner(), application.effect(), application.tick(),
                        new Shot(id, shot.healing(), shot.order(), to)));
            }
            if (found) {
                changes.add(new Change(entry.getKey(), next, next.installed, next.rebuild(next.history)));
            }
        }
        if (changes.isEmpty()) {
            return RestoreOutcome.FINISHED;
        }
        if (inspect) {
            return RestoreOutcome.ACTIVE;
        }
        for (int i = 0; i < changes.size(); i++) {
            Change change = changes.get(i);
            if (!change.next().install(target, change.type(), change.after())) {
                // In particular, a canceled vanilla removal must not leave a half-cleared mixed dose.
                for (int j = i - 1; j >= 0; j--) {
                    Change prior = changes.get(j);
                    prior.next().install(target, prior.type(), prior.before());
                }
                return RestoreOutcome.CONFLICT;
            }
        }
        changes.forEach(change -> effects.status.put(change.type(), change.next()));
        effects.generation++;
        effects.saveSprays(target);
        return to == null ? RestoreOutcome.RESTORED : RestoreOutcome.ACTIVE;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity target && !event.getLevel().isClientSide()
                && target.getPersistentData().contains(SPRAY_HISTORY, Tag.TAG_COMPOUND)) {
            CompoundTag data = target.getPersistentData().getCompound(SPRAY_HISTORY);
            TargetEffects effects = TARGETS.computeIfAbsent(target, ignored -> new TargetEffects());
            effects.generation = data.getLong("Generation");
            effects.hasSprays = true;
            for (Tag tag : data.getList("Chains", Tag.TAG_COMPOUND)) {
                TrackedEffect loaded = TrackedEffect.load((CompoundTag) tag, target, data.getInt("Clock"));
                if (loaded != null && loaded.hasLiveOwner()) {
                    effects.status.put(loaded.history.getFirst().effect().getEffect(), loaded);
                }
            }
            effects.saveSprays(target);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var entity = event.getEntity();
        SprayDose dose = SprayDose.of(entity);
        if (dose != null && dose.suppression() != null) {
            UUID record = dose.suppression();
            if (SprayImpacts.get(level.getServer()).recipient(record, entity.getUUID()) == null) {
                OverwriteLifecycle.complete(level.getServer(), SprayDoseOverwriteProvider.HANDLER_ID, record);
            }
        }
        if (entity instanceof LivingEntity body && body.getRemovalReason() != null
                && body.getRemovalReason().shouldDestroy()) {
            TargetEffects effects = TARGETS.remove(body);
            if (effects != null && effects.hasSprays) {
                effects.status.values().stream().flatMap(tracked -> tracked.history.stream())
                        .map(Application::shot).filter(Objects::nonNull).map(Shot::record)
                        .filter(Objects::nonNull).distinct().forEach(record -> {
                            SprayImpacts.get(level.getServer()).forget(record);
                            OverwriteLifecycle.complete(level.getServer(), SprayDoseOverwriteProvider.HANDLER_ID, record);
                        });
            }
        }
    }

    private static final class TargetEffects {
        private final Map<Holder<MobEffect>, TrackedEffect> status = new HashMap<>();
        @Nullable private Burn fire;
        private long generation;
        private boolean hasSprays;

        private void saveSprays(LivingEntity target) {
            ListTag list = new ListTag();
            for (TrackedEffect tracked : status.values()) {
                if (tracked.history.stream().anyMatch(application -> application.shot() != null)) {
                    list.add(tracked.save());
                }
            }
            if (!list.isEmpty()) {
                CompoundTag data = new CompoundTag();
                data.putLong("Generation", generation);
                data.putInt("Clock", target.tickCount);
                data.put("Chains", list);
                target.getPersistentData().put(SPRAY_HISTORY, data);
            } else if (hasSprays) {
                target.getPersistentData().remove(SPRAY_HISTORY);
            }
            hasSprays = !list.isEmpty();
        }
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

    private record Application(@Nullable UUID owner, MobEffectInstance effect, int tick, @Nullable Shot shot) {
        private boolean isLive(int now) {
            return remaining(now) > 0;
        }

        private int remaining(int now) {
            int remaining = 0;
            for (MobEffectInstance layer = effect; layer != null; layer = layer.hiddenEffect) {
                if (layer.isInfiniteDuration()) {
                    return Integer.MAX_VALUE;
                }
                remaining = Math.max(remaining, layer.getDuration() - (now - tick));
            }
            return remaining;
        }

        private CompoundTag save() {
            return SAVED_APPLICATIONS.computeIfAbsent(this, Application::encode);
        }

        private CompoundTag encode() {
            CompoundTag data = new CompoundTag();
            data.put("Effect", effect.save());
            data.putInt("Tick", tick);
            if (owner != null) {
                data.putUUID("Owner", owner);
            }
            if (shot != null) {
                data.putUUID("Shot", shot.id());
                data.putBoolean("Healing", shot.healing());
                data.putLong("Order", shot.order());
                if (shot.record() != null) {
                    data.putUUID("SuppressedBy", shot.record());
                }
            }
            return data;
        }

        @Nullable
        private static Application load(CompoundTag data) {
            if (!data.contains("Effect")) {
                return null;
            }
            MobEffectInstance effect = MobEffectInstance.CODEC.parse(NbtOps.INSTANCE, data.get("Effect"))
                    .result().orElse(null);
            if (effect == null || effect.getEffect().value().isInstantenous()) {
                return null;
            }
            UUID record = data.hasUUID("SuppressedBy") ? data.getUUID("SuppressedBy") : null;
            Shot shot = data.hasUUID("Shot") ? new Shot(data.getUUID("Shot"), data.getBoolean("Healing"),
                    data.getLong("Order"), record) : null;
            return new Application(data.hasUUID("Owner") ? data.getUUID("Owner") : null, effect, data.getInt("Tick"), shot);
        }
    }

    /** Vanilla merges in place. Keep the applications and check the live chain before unwinding any of them. */
    private static final class TrackedEffect {
        private final List<Application> history = new ArrayList<>();
        @Nullable private MobEffectInstance installed;
        @Nullable private MobEffectInstance expected;
        private int entityTick;
        private int effectTicks;

        private TrackedEffect(@Nullable MobEffectInstance previous, @Nullable MobEffectInstance incoming, int entityTick) {
            installed = previous != null ? previous : incoming;
            expected = copy(previous);
            this.entityTick = entityTick;
            if (previous != null) {
                history.add(new Application(null, copy(previous), 0, null));
            }
        }

        @Nullable
        private TrackedEffect snapshot(LivingEntity target, Holder<MobEffect> type) {
            TrackedEffect view = new TrackedEffect(null, installed, entityTick);
            view.expected = copy(expected);
            view.effectTicks = effectTicks;
            view.history.addAll(history);
            return view.observe(target.getEffect(type), target.tickCount) ? view : null;
        }

        private CompoundTag save() {
            CompoundTag data = new CompoundTag();
            data.putInt("EntityTick", entityTick);
            data.putInt("EffectTicks", effectTicks);
            ListTag list = new ListTag();
            history.forEach(application -> list.add(application.save()));
            data.put("Applications", list);
            return data;
        }

        @Nullable
        private static TrackedEffect load(CompoundTag data, LivingEntity target, int savedClock) {
            TrackedEffect loaded = new TrackedEffect(null, null, data.getInt("EntityTick"));
            loaded.effectTicks = data.getInt("EffectTicks");
            for (Tag tag : data.getList("Applications", Tag.TAG_COMPOUND)) {
                Application next = Application.load((CompoundTag) tag);
                if (next == null || !loaded.history.isEmpty()
                        && !loaded.history.getFirst().effect().getEffect().equals(next.effect().getEffect())) {
                    return null;
                }
                loaded.history.add(next);
            }
            if (loaded.history.isEmpty()) {
                return null;
            }
            loaded.installed = target.getEffect(loaded.history.getFirst().effect().getEffect());
            loaded.expected = loaded.rebuild(loaded.history);
            if (!loaded.observe(loaded.installed, savedClock)) {
                return null;
            }
            loaded.entityTick = target.tickCount;
            return loaded;
        }

        private boolean observe(@Nullable MobEffectInstance current, int now) {
            if (current != installed && current != null) {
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
            installed = current;
            expected = copy(current);
            history.removeIf(application -> !application.isLive(effectTicks));
            return true;
        }

        private void record(@Nullable UUID owner, MobEffectInstance incoming, @Nullable Shot shot) {
            history.add(new Application(owner, copy(incoming), effectTicks, shot));
            if (shot == null || shot.record() == null) {
                if (installed == null) {
                    installed = incoming;
                }
                expected = merge(expected, incoming);
            }
        }

        private boolean hasLiveOwner() {
            return history.stream().anyMatch(application -> application.owner() != null);
        }

        private boolean endOtherOwners(StandNullificationEvent.Others event, LivingEntity target,
                Holder<MobEffect> type) {
            List<Application> remaining = history.stream()
                    .filter(application -> application.owner() == null || event.isCaster(application.owner())
                            || event.sparesHelp() && application.shot() != null && type.value().isBeneficial())
                    .toList();
            if (remaining.size() == history.size()) {
                return !hasLiveOwner();
            }
            if (!install(target, type, rebuild(remaining))) {
                return false;
            }
            history.clear();
            history.addAll(remaining);
            return !hasLiveOwner();
        }

        @Nullable
        private MobEffectInstance rebuild(List<Application> applications) {
            MobEffectInstance restored = null;
            int tick = 0;
            for (Application application : applications) {
                if (application.shot() != null && application.shot().record() != null) {
                    continue;
                }
                restored = merge(age(restored, application.tick() - tick), application.effect());
                tick = application.tick();
            }
            return age(restored, effectTicks - tick);
        }

        private boolean install(LivingEntity target, Holder<MobEffect> type, @Nullable MobEffectInstance restored) {
            if (target.getEffect(type) != installed) {
                return false;
            }
            if (!sameChain(installed, restored)) {
                if (restored == null) {
                    if (!target.removeEffect(type)) {
                        return false;
                    }
                } else {
                    MobEffectInstance previous = REBUILDING.get();
                    REBUILDING.set(restored);
                    try {
                        target.forceAddEffect(restored, null);
                    } finally {
                        if (previous == null) {
                            REBUILDING.remove();
                        } else {
                            REBUILDING.set(previous);
                        }
                    }
                }
                if (target.getEffect(type) != restored) {
                    return false;
                }
                installed = restored;
                expected = copy(restored);
            }
            return true;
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
