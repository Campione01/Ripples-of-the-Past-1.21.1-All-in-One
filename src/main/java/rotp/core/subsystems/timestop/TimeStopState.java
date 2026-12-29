package rotp.core.subsystems.timestop;

import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import rotp.core.JojoModConfig;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspensionInvalidationEvent;
import rotp.core.api.timestop.TimeStopAudioContext;
import rotp.core.api.timestop.TimeStopAudioCue;
import rotp.core.api.timestop.TimeStopAudioDecision;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.api.timestop.TimeStopLifecycleEvent.RemovalReason;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.customobjects.entity_projectile.SpaceRipperStingyEyesEntity;
import rotp.core.event.ModEventHooks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mixin.timestop.ServerLevelBlockEventsInvoker;
import rotp.core.modcompat.ModInteractionUtil;
import rotp.core.network.s2c.TrDirectEntityDataPacket;
import rotp.core.network.s2c.TrRefreshMovementInTimeStopPacket;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.network.s2c.TrTimeStopMovementGrantPacket;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.util.functions.DamageUtil;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.functions.UtilFunctions;
import rotp.core.util.functions_network.NetworkUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class TimeStopState {
    // Read from PlaySoundEvent too, which can come off the client thread.
    private static final Map<Integer, TimeStopState.Instance> CLIENT_INSTANCES = new ConcurrentHashMap<>();
    private static final Map<Integer, ClientSegment> CLIENT_SEGMENTS = new ConcurrentHashMap<>();
    private static final Map<Integer, Instance> CLIENT_PHYSICS_INSTANCES = new ConcurrentHashMap<>();
    private static final Map<Integer, List<Long>> CLIENT_MOVEMENT_GRANTS = new ConcurrentHashMap<>();
    private static final Map<Integer, Set<Long>> CLIENT_TARGET_RELEASES = new ConcurrentHashMap<>();
    // For this many client ticks a stop that may be extended stays shown past its own countdown, waiting for the packet that
    // extends or ends it; a packet that never comes must not hold the picture for good.
    public static final int EXTENSION_WAIT_LIMIT_TICKS = 40;
    private static final Map<Integer, Integer> CLIENT_EXTENSION_WAITS = new ConcurrentHashMap<>();
    @Nullable private static Level clientPhysicsLevel;
    private static final AtomicLong SEGMENT_TOKENS = new AtomicLong();
    public static final double TIME_STOP_SPRINT_FLOAT_START_THRESHOLD = 0.0D;
    public static final double TIME_STOP_SPRINT_FLOAT_LIFT_VELOCITY = 0.2D;
    public static final double TIME_STOP_SPRINT_FLOAT_STEADY_VELOCITY = 0.1D;
    public static final double TIME_STOP_SPRINT_FLOAT_LIFT_MULTIPLIER = 1.5D;
    private static boolean gamerulesFrozen;
    private static boolean previousDaylightCycle;
    private static boolean previousWeatherCycle;

    private final ServerLevel level;
    private final Map<Integer, TimeStopState.Instance> instances = new HashMap<>();
    private final Collection<Instance> instanceView = Collections.unmodifiableCollection(instances.values());
    private final Map<Integer, SuspensibleStop> suspensions = new HashMap<>();
    private final Map<Integer, OvertimeStop> overtimeStops = new HashMap<>();
    private final Map<UUID, TrTimeStopPlayerStatePacket> lastAwareness = new HashMap<>();
    // Server-only: stops a game test holds with no user (rotp.core.gametest.GameTestTimeStops); empty outside tests.
    private final IntOpenHashSet heldWithoutUser = new IntOpenHashSet();
    // Server-only: the ability that started each instance, like 1.16 TimeStopInstance.action.
    private final Map<Integer, AbilityId> timeStopStarters = new HashMap<>();
    // Server-only: the stamina each instance's start actually took, and the part of it no early end gives back.
    private final Map<Integer, StartCharge> timeStopStartCharges = new HashMap<>();
    // Server-only: the game time each instance began stopping time. A held stop's ticksPassed starts below 0 (the
    // opening settle, already frozen), so it cannot give the start that rule G1 compares with a rewind's point.
    private final Map<Integer, Long> timeStopStartTimes = new HashMap<>();
    private final Map<Integer, Long> movementSegments = new HashMap<>();
    private final Map<LivingEntity, MovementGrant> movementGrants = new WeakHashMap<>();
    private final Map<LivingEntity, Set<Long>> targetReleases = new WeakHashMap<>();
    private final Map<Integer, FrozenEntityState> frozenEntities = new HashMap<>();
    private final Map<Integer, List<Runnable>> onTimeResume = new HashMap<>();
    private final Set<UUID> playersVisionFrozen = new HashSet<>();
    private final IntOpenHashSet dirtyEntityData = new IntOpenHashSet();
    private final Map<UUID, Map<Integer, Map<Integer, SynchedEntityData.DataValue<?>>>> delayedEntityData = new HashMap<>();
    final TimeStopRedstoneHold redstoneHold;

    public TimeStopState(ServerLevel level) {
        this.level = level;
        this.redstoneHold = new TimeStopRedstoneHold(level);
    }

    public Collection<Instance> getInstances() {
        return instanceView;
    }

    public Optional<Instance> getInstance(int id) {
        return Optional.ofNullable(instances.get(id));
    }

    /**
     * The exact ability recorded for this server-side stop, available during overtime eligibility.
     * Stops committed without an ability have no recorded starter.
     */
    public Optional<AbilityId> getCommittedStartingAbility(int instanceId) {
        return Optional.ofNullable(timeStopStarters.get(instanceId));
    }

    public Optional<Instance> getLongestInstanceIn(ChunkPos chunkPos) {
        return instances.values().stream()
                .filter(Instance::isActive)
                .filter(instance -> instance.covers(chunkPos))
                .max(Comparator.comparingInt(Instance::ticksLeft));
    }

    public boolean isTimeStopped(ChunkPos chunkPos) {
        return instances.values().stream().anyMatch(instance -> instance.isActive() && instance.covers(chunkPos));
    }

    public boolean isTimeStopped(Entity entity) {
        return isTimeStopped(new ChunkPos(entity.blockPosition()));
    }

    public int getTimeStopTicks(ChunkPos chunkPos) {
        return instances.values().stream()
                .filter(Instance::isActive)
                .filter(instance -> instance.covers(chunkPos))
                .mapToInt(Instance::ticksLeft)
                .max()
                .orElse(0);
    }

    public void putInstance(Instance instance) {
        tryPutInstance(instance);
    }

    public boolean tryPutInstance(Instance instance) {
        TimeStopLifecycleEvent.PreStart event =
                ModEventHooks.onTimeStopPreStart(level, instance);
        return commitPreStart(event);
    }

    /**
     * For game tests (rotp.core.gametest.GameTestTimeStops): puts a stop with no user (a negative user id) that the
     * lifecycle keeps until its time runs out or it is removed, where a stop without a living user of a time stop
     * ability is ended at its next lifecycle tick.
     */
    @ApiStatus.Internal
    public boolean tryPutInstanceHeldWithoutUser(Instance instance) {
        if (instance.userId() >= 0) {
            throw new IllegalArgumentException("A stop held without a user has no user id: " + instance.userId());
        }
        heldWithoutUser.add(instance.id());
        if (!tryPutInstance(instance)) {
            heldWithoutUser.remove(instance.id());
            return false;
        }
        return true;
    }

    @ApiStatus.Internal
    public boolean commitPreStart(TimeStopLifecycleEvent.PreStart event) {
        return commitPreStart(event, null);
    }

    /**
     * Commits the instance and remembers the ability that started it, so the instance
     * ends, and its cooldown lands, on that ability whatever its moveset name.
     */
    @ApiStatus.Internal
    public boolean commitPreStart(TimeStopLifecycleEvent.PreStart event, @Nullable Ability startingAbility) {
        return commitPreStart(event, startingAbility, 0.0F);
    }

    /**
     * Also records the stamina the start actually took. An early end refunds a share of
     * that record, and nothing when no charge was recorded.
     */
    @ApiStatus.Internal
    public boolean commitPreStart(TimeStopLifecycleEvent.PreStart event, @Nullable Ability startingAbility,
            float chargedStartCost) {
        return commitPreStart(event, startingAbility, chargedStartCost, 0.0F);
    }

    /**
     * The owner's rule for an early end (2026-10-14): the unused share of what the start took comes back,
     * except unrefundableStartCost, the price of the shortest stop (a double press's) under the same
     * policy and multiplier, which is never given back.
     */
    @ApiStatus.Internal
    public boolean commitPreStart(TimeStopLifecycleEvent.PreStart event, @Nullable Ability startingAbility,
            float chargedStartCost, float unrefundableStartCost) {
        return commitPreStart(event, startingAbility, chargedStartCost, unrefundableStartCost, null);
    }

    @ApiStatus.Internal
    public boolean commitPreStart(TimeStopLifecycleEvent.PreStart event, @Nullable Ability startingAbility,
            float chargedStartCost, float unrefundableStartCost, @Nullable ServerPlayer suspensionOwner) {
        if (event == null || event.isCanceled() || event.getLevel() != level) {
            return false;
        }
        Instance instance = event.getInstance();
        if (startingAbility != null && TimeStopRestrictions.isHeldByAbsoluteStop(getLivingEntityById(instance.userId()))) {
            return false;
        }
        SuspensibleStop existing = suspensions.get(instance.userId());
        Instance running = instances.get(instance.id());
        if ((running != null && running.absolute()) || (existing != null && !event.isSwiftReentry())) {
            return false;
        }
        if (startingAbility != null) {
            timeStopStarters.put(instance.id(), startingAbility.abilityId);
        }
        else {
            timeStopStarters.remove(instance.id());
        }
        if (chargedStartCost > 0.0F && Float.isFinite(chargedStartCost)) {
            timeStopStartCharges.put(instance.id(), new StartCharge(chargedStartCost,
                    Float.isFinite(unrefundableStartCost) ? Math.max(unrefundableStartCost, 0.0F) : chargedStartCost,
                    instance.totalTicks()));
        }
        else {
            timeStopStartCharges.remove(instance.id());
        }
        if (suspensionOwner != null && startingAbility instanceof TimeStopAbility timeStop) {
            var settings = JojoModConfig.getCommonConfigInstance(false).timeStopSuspensionSettings();
            if (settings.maxSuspensions() > 0) {
                suspensions.put(instance.userId(), new SuspensibleStop(suspensionOwner, timeStop, instance,
                        new TemporalSuspension(settings, level.getGameTime()), timeStopStartCharges.get(instance.id()),
                        level.getGameTime()));
            }
        }
        commitInstance(instance, event.isSwiftReentry());
        if (suspensionOwner != null && suspensions.containsKey(instance.userId())) {
            publishSuspension(suspensions.get(instance.userId()));
        }
        return true;
    }

    public boolean hasSuspendedStop(LivingEntity user) {
        SuspensibleStop stop = suspensions.get(user.getId());
        return stop != null && stop.owner == user && stop.flow.phase(level.getGameTime()) == Phase.SUSPENDED;
    }

    public boolean hasSuspensionSession(LivingEntity user) {
        SuspensibleStop stop = suspensions.get(user.getId());
        return stop != null && stop.owner == user;
    }

    @Nullable
    public TemporalSuspension.Snapshot suspensionSnapshot(ServerPlayer player, TimeStopAbility ability) {
        SuspensibleStop stop = suspensionOf(player);
        return stop != null && stop.ability == ability ? suspensionSnapshot(stop) : null;
    }

    private TemporalSuspension.Snapshot suspensionSnapshot(SuspensibleStop stop) {
        Instance active = instances.get(stop.owner.getId());
        return stop.flow.snapshot(level.getGameTime(), active != null ? active.ticksLeft() : 0);
    }

    private void publishSuspension(SuspensibleStop stop) {
        var snapshot = suspensionSnapshot(stop);
        stop.publishedPhase = snapshot.phase();
        if (snapshot.phase() != Phase.SUSPENDED) stop.holdPaused = false;
        TrTemporalSuspensionPacket.send(stop.owner, stop.ability.abilityId, snapshot);
    }

    public boolean handleSuspensionInput(ServerPlayer player, TimeStopAbility ability, Action action) {
        if (TimeStopRestrictions.isHeldByAbsoluteStop(player)) return false;
        SuspensibleStop stop = suspensionOf(player);
        if (stop == null || stop.ability != ability || !player.isAlive()) {
            return false;
        }
        long now = level.getGameTime();
        if (stop.flow.expired(now)) {
            finishSuspension(stop, null);
            return false;
        }
        return switch (action) {
            case TEMP_CANCEL -> suspendStop(stop, now);
            case SWIFT -> swiftStop(stop, now);
            case FINAL_CANCEL -> {
                if (stop.flow.phase(now) == Phase.SUSPENDED) {
                    finishSuspension(stop, null);
                    yield true;
                }
                yield suspensionSnapshot(stop).normalAction() == Action.FINAL_CANCEL
                        && requestManualResume(player);
            }
            case BASE -> false;
        };
    }

    private boolean suspendStop(SuspensibleStop stop, long now) {
        int id = stop.owner.getId();
        Instance active = instances.get(id);
        if (active == null || !stop.flow.suspend(now, active.ticksPassed(), active.ticksLeft())) {
            return false;
        }
        stop.lastSegment = active;
        stop.lastStartedAt = getStartGameTime(active);
        playResumeSound(active, true);
        removeInstanceInternal(id, RemovalReason.SUSPENDED);
        publishSuspension(stop);
        return true;
    }

    private boolean swiftStop(SuspensibleStop stop, long now) {
        ServerPlayer player = stop.owner;
        int id = player.getId();
        StandPower power = PowerClass.STAND.get(player);
        if (!stop.flow.canResume(now) || instances.containsKey(id)
                || power != stop.power || power.getAbility(stop.ability.name()) != stop.ability
                || !stop.ability.canSwiftReenter(power, player)) {
            return false;
        }
        int remaining = stop.flow.storedDurationTicks();
        ChunkPos center = player.chunkPosition();
        Instance draft = stop.original.withTiming(remaining, remaining)
                .withArea(center, stop.original.chunkRange()).withStartupDelay(0)
                .withStaminaCostTick(stop.lastSegment.staminaCostTick())
                .withResumeSoundAndVoiceLineUserIds(id, id);
        TimeStopLifecycleEvent.PreStart event = ModEventHooks.onTimeStopPreStart(level, draft, true);
        if (event.isCanceled()) {
            if (event.isHostileVeto()) {
                finishSuspension(stop, stop.lastSegment.withRefundUnusedStartCost(false));
            }
            return false;
        }
        if (suspensions.get(id) != stop || TimeStopRestrictions.isHeldByAbsoluteStop(player) || !stop.flow.resume(now)) {
            return false;
        }
        Instance resumed = event.getInstance().withTiming(remaining, remaining)
                .withArea(center, stop.original.chunkRange()).withStartupDelay(0)
                .withVisualRoute(stop.original.visualRoute()).withStaminaCostTick(stop.lastSegment.staminaCostTick());
        var other = getLongestInstanceIn(center).orElse(null);
        if (!resumed.absolute() && other != null && !other.absolute() && other.ticksLeft() > remaining) {
            resumed = resumed.withResumeSoundAndVoiceLineUserIds(other.resumeSoundUserId(), -1);
        }
        event.setInstance(resumed);
        stop.segmentToken = SEGMENT_TOKENS.incrementAndGet();
        stop.resumeSoundPlayed = false;
        player.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, remaining, 0, false, false, true));
        commitPreStart(event, stop.ability);
        if (suspensions.get(id) == stop) {
            publishSuspension(stop);
        }
        return true;
    }

    private void tickSuspensions() {
        for (SuspensibleStop stop : List.copyOf(suspensions.values())) {
            long now = level.getGameTime();
            suspensionOf(stop.owner);
            if (!stop.owner.isAlive() || stop.owner.isRemoved() || stop.owner.level() != level
                    || stop.power.getAbility(stop.ability.name()) != stop.ability || !stop.ability.isAbilityUnlocked(stop.power)) {
                endSuspension(stop.owner);
                continue;
            }
            Phase phase = stop.flow.phase(now);
            boolean paused = phase == Phase.SUSPENDED && TimeStopRestrictions.isHeldByAbsoluteStop(stop.owner);
            if (!paused && stop.flow.expired(now)) {
                finishSuspension(stop, null);
                continue;
            }
            if (stop.publishedPhase != phase || stop.holdPaused != paused) {
                stop.holdPaused = paused;
                publishSuspension(stop);
            }
            // LevelTickEvent.Pre runs before the clock advances. Publish the current balance before offsetting that tick.
            if (paused) stop.flow.holdPausedTick();
        }
    }

    public void endSuspension(ServerPlayer player) {
        SuspensibleStop stop = suspensionOf(player);
        if (stop == null) {
            return;
        }
        if (instances.containsKey(player.getId())) {
            removeInstanceInternal(player.getId(), RemovalReason.INTERRUPTED);
            if (player.level() != level) {
                player.removeEffect(ModStatusEffects.TIME_STOP);
            }
        }
        else {
            finishSuspension(stop, null);
        }
    }

    @SubscribeEvent
    public static void onSuspensionInvalidated(TemporalSuspensionInvalidationEvent event) {
        ServerPlayer player = event.player();
        var type = ModDataAttachmentTypes.TIME_STOP.get();
        if (player.serverLevel().hasData(type)) {
            player.serverLevel().getData(type).endSuspension(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSuspensionOwnerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.serverLevel().hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            player.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get()).endSuspension(player);
        }
    }

    private void finishSuspension(SuspensibleStop stop, @Nullable Instance ended) {
        if (!stop.flow.finish(ended != null ? ended.ticksPassed() : 0)) {
            return;
        }
        suspensions.remove(stop.owner.getId(), stop);
        int used = stop.flow.usedTicks();
        int trainingTicks = getTrainingTicks(stop.original.id(), used);
        overtimeStops.remove(stop.original.id());
        if (ended == null || ended.refundUnusedStartCost()) {
            refundUnusedTimeStopStartCost(stop.power, stop.original, used, stop.startCharge);
        }
        TimeStopLearning.onTimeStopEnded(stop.power, stop.ability, trainingTicks);
        TimeStopCooldowns.setSuspendedTimeStopCooldown(stop.power, stop.ability, used, stop.flow.surchargeTicks());
        publishSuspension(stop);
    }

    @ApiStatus.Internal
    public void endAbsoluteStopForDepartingOwner(LivingEntity user) {
        Instance stop = instances.get(user.getId());
        if (stop != null && stop.absolute() && stop.userId() == user.getId()) {
            removeInstanceInternal(stop.id(), RemovalReason.INTERRUPTED);
        }
    }

    private void commitInstance(Instance instance, boolean swiftReentry) {
        boolean firstInstance = instances.isEmpty();
        if (!firstInstance) {
            removeSoundsIfCrosses(instance);
        }
        if (firstInstance) {
            freezeTimeStopGamerulesIfNeeded();
        }
        Instance replaced = instances.put(instance.id(), instance);
        TimeStopScheduledTickHold.refresh(level, true);
        // a running stop put again (extended or cut by an add-on) keeps its first start
        if (replaced == null || !replaced.isActive() || !timeStopStartTimes.containsKey(instance.id())) {
            timeStopStartTimes.put(instance.id(), level.getGameTime());
            SuspensibleStop suspended = suspensions.get(instance.id());
            movementSegments.put(instance.id(), suspended != null ? suspended.segmentToken : SEGMENT_TOKENS.incrementAndGet());
        }
        if (replaced != null) {
            reconcileFrozenEntities();
        }
        LivingEntity owner = getLivingEntityById(instance.userId());
        if (!swiftReentry) {
            overtimeStops.remove(instance.id());
            ResourceLocation standType = instance.standTypeId().orElse(null);
            if (standType != null && owner != null && isOvertimeOwner(owner, instance.userId(), standType)) {
                TimeStopOvertimePolicy policy = TimeStopBehaviorPolicies.overtime(standType, owner, instance);
                if (policy != null) {
                    overtimeStops.put(instance.id(), new OvertimeStop(owner, policy));
                }
            }
        }
        if (owner != null && owner.level() == level && authorizedSegments(owner) == null
                && owner.hasEffect(ModStatusEffects.TIME_STOP)) {
            captureMovementGrant(owner);
        }
        reconcileEntitiesForInstance(instance);
        if (replaced != null) {
            ModEventHooks.onTimeStopRemoved(
                    level, replaced, RemovalReason.REPLACED);
        }
        if (instances.get(instance.id()) == instance) {
            syncAddedInstanceToAll(instance);
            if (instance.absolute() && owner != null && owner.level() == level) {
                interruptCoveredStops(instance, owner.chunkPosition());
            }
            ModEventHooks.onTimeStopAdded(level, instance, swiftReentry);
        }
    }

    private void interruptCoveredStops(Instance intruding, ChunkPos ownerChunk) {
        var interrupted = instances.values().stream()
                .filter(other -> other.isActive() && !other.absolute() && other.userId() != intruding.userId()
                        && other.covers(ownerChunk))
                .toList();
        for (Instance other : interrupted) {
            if (instances.get(other.id()) != other) {
                continue;
            }
            instances.put(other.id(), other.withRefundUnusedStartCost(false));
            removeInstanceInternal(other.id(), RemovalReason.INTERRUPTED);
            if (getLivingEntityById(other.userId()) instanceof ServerPlayer player) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.time_stop_intruded"), true);
            }
            NeoForge.EVENT_BUS.post(new TimeStopLifecycleEvent.Intruded(level, other, intruding));
        }
    }

    private boolean isOvertimeOwner(LivingEntity owner, int userId, ResourceLocation standType) {
        if (!owner.isAlive() || owner.level() != level || level.getEntity(userId) != owner
                || EntitySimulations.isSimulated(owner)) {
            return false;
        }
        StandPower power = PowerClass.STAND.get(owner);
        return power != null && power.hasPower() && standType.equals(power.getPowerType().getId());
    }

    private void removeSoundsIfCrosses(Instance newInstance) {
        for (var entry : instances.entrySet()) {
            Instance existing = entry.getValue();
            if (!existing.absolute() && existing.ticksLeft() < newInstance.ticksLeft()
                    && newInstance.covers(existing.centerPos())) {
                entry.setValue(existing.withResumeSoundAndVoiceLineUserIds(-1, -1));
            }
        }
    }

    public Awareness canPlayerSeeAndMove(ServerPlayer player) {
        return isTargetReleased(player) ? Awareness.FREE : awarenessWithoutTargetRelease(player);
    }

    @ApiStatus.Internal
    public Awareness canPlayerSeeAndMoveAt(ServerPlayer player, ChunkPos chunk) {
        return isTargetReleased(player, chunk) ? Awareness.FREE : awarenessWithoutTargetRelease(player, chunk);
    }

    private Awareness awarenessWithoutTargetRelease(ServerPlayer player) {
        return awarenessWithoutTargetRelease(player, player.chunkPosition());
    }

    private Awareness awarenessWithoutTargetRelease(ServerPlayer player, ChunkPos chunk) {
        if (!isTimeStopped(chunk)) {
            return Awareness.FREE;
        }
        boolean legacyMove = canPlayerMoveInStoppedTime(player);
        Boolean absoluteMove = absoluteMovement(player, chunk, instances.values());
        boolean canMove = absoluteMove != null ? absoluteMove : legacyMove;
        boolean canSee = canMove || canPlayerSeeInStoppedTime(player, legacyMove);
        return new Awareness(canSee, canMove);
    }

    public void sendPlayerAwareness(ServerPlayer player) {
        sendPlayerAwareness(player, true);
    }

    /**
     * Whether the client must retain a still frame under the current covering stop; none for a game mode that ignores time stop, nor
     * for the owner of the server, whom an ordinary stop does not hold.
     */
    public boolean shouldFreezePlayerView(ServerPlayer player) {
        return isTimeStopped(player)
                && !gameModeIgnoresTimeStop(player)
                && !isTargetReleased(player)
                && !Boolean.TRUE.equals(absoluteMovement(player, player.chunkPosition(), instances.values()))
                && !isMovingServerOwner(player)
                && !TimeStopStands.isControlledAndMoving(player)
                && TimeStopFrozenView.shouldFreeze(player);
    }

    // canPlayerMoveInStoppedTime lets him move in an ordinary stop, as in 1.16; an absolute stop binds him like anyone and holds his view
    private boolean isMovingServerOwner(ServerPlayer player) {
        return isServerOwner(player) && absoluteMovement(player, player.chunkPosition(), instances.values()) == null;
    }

    private void sendPlayerAwareness(ServerPlayer player, boolean force) {
        Awareness ordinaryAwareness = awarenessWithoutTargetRelease(player);
        Awareness awareness = isTargetReleased(player) ? Awareness.FREE : ordinaryAwareness;
        boolean frozenView = shouldFreezePlayerView(player);
        var packet = new TrTimeStopPlayerStatePacket(awareness.canSee(), awareness.canMove(), frozenView,
                ordinaryAwareness.canMove(), level.dimension());
        var last = lastAwareness.put(player.getUUID(), packet);
        if (force || !packet.equals(last)) {
            PacketDistributor.sendToPlayer(player, packet);
            updateFrozenVisionState(player, awareness.canSee());
        }
    }

    public void sendPlayerAwarenessRestore(ServerPlayer player) {
        lastAwareness.remove(player.getUUID());
        PacketDistributor.sendToPlayer(player, new TrTimeStopPlayerStatePacket(true, true, false, level.dimension()));
        unfreezePlayerVision(player);
    }

    public void resendCurrentStateToPlayer(ServerPlayer player) {
        clearClientInstancesForPlayer(player);
        resendActiveInstancesToPlayer(player);
        if (!restoreOwnedMovementGrant(player)) {
            syncMovementGrant(player, player);
        }
        SuspensibleStop stop = suspensions.get(player.getId());
        if (stop != null && stop.owner == player) {
            publishSuspension(stop);
        }
        if (isTimeStopped(player)) {
            sendPlayerAwareness(player);
        }
        else {
            sendPlayerAwarenessRestore(player);
        }
    }

    public void resendActiveInstancesToPlayer(ServerPlayer player) {
        ChunkPos playerChunk = new ChunkPos(player.blockPosition());
        for (Instance instance : instances.values()) {
            if (instance.isActive()) {
                PacketDistributor.sendToPlayer(player,
                        timeStopInstancePacket(instance, instance.covers(playerChunk), mayExtend(instance)));
            }
        }
    }

    public void clearActiveInstancesFromPlayer(ServerPlayer player) {
        clearClientInstancesForPlayer(player);
        lastAwareness.remove(player.getUUID());
        PacketDistributor.sendToPlayer(player, new TrTimeStopPlayerStatePacket(true, true, false, level.dimension()));
        clearFrozenVisionForPlayer(player);
    }

    private void updateAllPlayerAwareness() {
        for (ServerPlayer player : level.players()) {
            sendPlayerAwareness(player);
        }
    }

    private ServerPlayer getServerPlayerByEntityId(int entityId) {
        for (ServerPlayer player : level.players()) {
            if (player.getId() == entityId) {
                return player;
            }
        }
        return null;
    }

    @Nullable
    LivingEntity getLivingEntityById(int entityId) {
        Entity entity = level.getEntity(entityId);
        if (entity == null && entityId >= 0) {
            // 1.16 TimeStopInstance held its user: a player keeps the same entity (and id) in another
            // dimension, so the stop goes on and settles on them. Other entities get a new id there.
            for (ServerLevel otherLevel : level.getServer().getAllLevels()) {
                if (otherLevel != level && otherLevel.getEntity(entityId) instanceof Player player) {
                    return player;
                }
            }
        }
        return entity instanceof LivingEntity living ? living : null;
    }

    public boolean shouldFreeze(Entity entity) {
        return !isTargetReleased(entity) && shouldFreezeWithoutTargetRelease(entity);
    }

    /** Project only this body's coverage. A linked owner still stands in its real chunk. */
    @ApiStatus.Internal
    public boolean shouldFreezeAt(Entity entity, ChunkPos chunk) {
        if (chunk.equals(entity.chunkPosition())) return shouldFreeze(entity);
        if (entity.isRemoved() || isTargetReleased(entity, chunk)) return false;
        Boolean absolute = absoluteMovement(entity, chunk, instances.values());
        if (absolute != null) return !absolute;
        if (entity instanceof LivingEntity living && living.hasEffect(ModStatusEffects.TIME_STOP)) return false;
        LivingEntity boundOwner = ownerBoundTo(entity);
        return boundOwner != null ? shouldFreezeWithoutTargetRelease(boundOwner)
                : isTimeStopped(chunk) && !canMoveUnderOrdinaryStop(entity);
    }

    boolean shouldFreezeWithoutTargetRelease(Entity entity) {
        if (entity.isRemoved()) {
            return false;
        }
        Boolean absoluteMove = absoluteServerMovement(entity);
        if (absoluteMove != null) {
            return !absoluteMove;
        }
        if (!isFreezable(entity)) {
            return false;
        }
        LivingEntity boundOwner = ownerBoundTo(entity);
        if (boundOwner != null) {
            return shouldFreezeWithoutTargetRelease(boundOwner);
        }
        return isTimeStopped(entity) && !canEntityMoveInStoppedTime(entity);
    }

    @ApiStatus.Internal
    public @Nullable Boolean absoluteServerMovement(Entity entity) {
        return absoluteMovement(entity, entity.chunkPosition(), instances.values());
    }

    /** The absolute-stop movement decision on the client, or null where ordinary rules apply. */
    @ApiStatus.Internal
    public static @Nullable Boolean absoluteClientMovement(Entity entity) {
        return entity.level() == clientPhysicsLevel
                ? absoluteMovement(entity, entity.chunkPosition(), CLIENT_PHYSICS_INSTANCES.values()) : null;
    }

    private static @Nullable Boolean absoluteMovement(Entity entity, ChunkPos chunk, Collection<Instance> active) {
        boolean covered = false;
        for (Instance stop : active) {
            if (!stop.absolute() || !stop.isActive() || !stop.covers(chunk)) {
                continue;
            }
            if (!covered && (entity instanceof Player player && gameModeIgnoresTimeStop(player)
                    || WorldStateExemptions.isExemptFromAbsoluteStop(entity))) {
                return true;
            }
            covered = true;
            if (!isBoundToAbsoluteUser(entity, stop.userId())) {
                return false;
            }
        }
        return covered ? Boolean.TRUE : null;
    }

    private static boolean isBoundToAbsoluteUser(Entity entity, int userId) {
        if (entity == null || userId < 0) {
            return false;
        }
        if (entity.getId() == userId) {
            return true;
        }
        if (entity instanceof StandEntity stand) {
            return isBoundToAbsoluteUser(stand.getUser(), userId);
        }
        if (entity instanceof OwnerBoundProjectileEntity projectile) {
            return isBoundToAbsoluteUser(projectile.getOwner(), userId);
        }
        if (entity instanceof KnifeEntity knife) {
            return isBoundToAbsoluteUser(knife.getOwner(), userId);
        }
        LivingEntity boundOwner = ownerBoundTo(entity);
        return boundOwner != null && boundOwner.getId() == userId;
    }

    // 1.16 OwnerBoundProjectileEntity.canUpdate: bound to its owner, the projectile updates exactly when the owner does.
    @Nullable
    private static LivingEntity ownerBoundTo(Entity entity) {
        return entity instanceof SpaceRipperStingyEyesEntity eyeBeam ? eyeBeam.getOwnerBoundTo() : null;
    }

    /**
     * {@link #shouldFreeze} for an entity in its own server level; false on the client and where time never stopped.
     */
    public static boolean shouldFreezeOnServer(Entity entity) {
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        return serverLevel.hasData(attachmentType) && serverLevel.getData(attachmentType).shouldFreeze(entity);
    }

    public static boolean shouldFreezeClientEntity(Entity entity) {
        return !isClientTargetReleased(entity) && shouldFreezeClientEntityWithoutTargetRelease(entity);
    }

    private static boolean shouldFreezeClientEntityWithoutTargetRelease(Entity entity) {
        if (entity == null || entity.isRemoved()) {
            return false;
        }
        Boolean absoluteMove = absoluteClientMovement(entity);
        if (absoluteMove != null) {
            return !absoluteMove;
        }
        LivingEntity boundOwner = ownerBoundTo(entity);
        if (boundOwner != null) {
            return shouldFreezeClientEntityWithoutTargetRelease(boundOwner);
        }
        return isTimeStoppedClientEntity(entity) && !canEntityMoveInStoppedTimeClient(entity);
    }

    /** Entity interpolation uses the local player's ordinary awareness when following an owner. */
    @ApiStatus.Internal
    public static boolean shouldFreezeClientPresentation(@Nullable Entity entity, @Nullable Player localPlayer,
            boolean localCanMoveWithoutRelease) {
        return !isClientTargetReleased(entity)
                && shouldFreezeClientPresentationWithoutRelease(entity, localPlayer, localCanMoveWithoutRelease);
    }

    private static boolean shouldFreezeClientPresentationWithoutRelease(@Nullable Entity entity,
            @Nullable Player localPlayer, boolean localCanMove) {
        if (entity == null || entity.isRemoved()) {
            return false;
        }
        Boolean absoluteMove = absoluteClientMovement(entity);
        if (absoluteMove != null) {
            return !absoluteMove;
        }
        LivingEntity boundOwner = ownerBoundTo(entity);
        if (boundOwner != null) {
            return shouldFreezeClientPresentationWithoutRelease(boundOwner, localPlayer, localCanMove);
        }
        if (!isTimeStoppedClientEntity(entity)) {
            return false;
        }
        if (entity == localPlayer) {
            return !localCanMove;
        }
        if (TimeStopEntityMovementAuthorizers.canMoveInStoppedTime(entity)) {
            return false;
        }
        if (entity instanceof StandEntity stand) {
            return stand.getUser() == null
                    || shouldFreezeClientPresentationWithoutRelease(stand.getUser(), localPlayer, localCanMove);
        }
        if (entity instanceof SoulEntity soul) {
            return soul.getOriginEntity() == null
                    || shouldFreezeClientPresentationWithoutRelease(soul.getOriginEntity(), localPlayer, localCanMove);
        }
        if (TimeStopVehicles.canMoveOnClient(entity)) {
            return false;
        }
        if (entity instanceof KnifeEntity knife) {
            return !knife.canMoveInStoppedTime();
        }
        if (entity instanceof OwnerBoundProjectileEntity ownerBound) {
            return !ownerBound.canTickInStoppedTime()
                    && (ownerBound.getOwner() == null
                        || shouldFreezeClientPresentationWithoutRelease(ownerBound.getOwner(), localPlayer, localCanMove));
        }
        if (entity instanceof Player player && gameModeIgnoresTimeStop(player)) {
            return false;
        }
        if (JojoModConfig.getCommonConfigInstance(entity.level().isClientSide()).endermenBeyondTimeSpace.get()
                && ModInteractionUtil.isEntityEnderman(entity)) {
            return false;
        }
        return !(entity instanceof LivingEntity living && living.hasEffect(ModStatusEffects.TIME_STOP));
    }

    public static boolean isClientTargetReleased(@Nullable Entity entity) {
        if (!(entity instanceof LivingEntity) || entity.level() != clientPhysicsLevel) {
            return false;
        }
        Set<Long> released = CLIENT_TARGET_RELEASES.get(entity.getId());
        return released != null && releasedFromCoveringStops(entity.chunkPosition(), CLIENT_PHYSICS_INSTANCES.values(),
                released, stop -> getClientSegment(stop.id()).segmentToken());
    }

    private boolean isTargetReleased(Entity entity) {
        return isTargetReleased(entity, entity.chunkPosition());
    }

    private boolean isTargetReleased(Entity entity, ChunkPos chunk) {
        Set<Long> released = targetReleases.get(entity);
        return released != null && releasedFromCoveringStops(chunk, instances.values(), released,
                this::getMovementSegmentToken);
    }

    private static boolean releasedFromCoveringStops(ChunkPos chunk, Collection<Instance> active, Set<Long> released,
            ToLongFunction<Instance> token) {
        boolean covered = false;
        for (Instance stop : active) {
            if (stop.isActive() && stop.covers(chunk)) {
                if (stop.absolute() || !released.contains(token.applyAsLong(stop))) {
                    return false;
                }
                covered = true;
            }
        }
        return covered;
    }

    private static boolean isTimeStoppedClientEntity(Entity entity) {
        return isClientPhysicsCovered(entity.level(), entity.chunkPosition());
    }

    private static boolean canEntityMoveInStoppedTimeClient(Entity entity) {
        if (!isTimeStoppedClientEntity(entity)) {
            return true;
        }
        if (TimeStopEntityMovementAuthorizers.canMoveInStoppedTime(entity)
                || TimeStopVehicles.canMoveOnClient(entity)) {
            return true;
        }
        if (entity instanceof KnifeEntity knife) {
            return knife.canMoveInStoppedTime();
        }
        if (entity instanceof OwnerBoundProjectileEntity ownerBound) {
            if (ownerBound.canTickInStoppedTime()) {
                return true;
            }
            LivingEntity owner = ownerBound.getOwner();
            return owner != null && canEntityMoveInStoppedTimeClient(owner);
        }
        if (entity instanceof StandEntity stand && stand.getUser() != null) {
            return canEntityMoveInStoppedTimeClient(stand.getUser());
        }
        if (entity instanceof SoulEntity soul && soul.getOriginEntity() != null) {
            return canEntityMoveInStoppedTimeClient(soul.getOriginEntity());
        }
        // 1.16 updateEntityTimeStop in the client world: canPlayerMoveInStoppedTime(player, false), the game mode rule
        if (entity instanceof Player player && gameModeIgnoresTimeStop(player)) {
            return true;
        }
        if (JojoModConfig.getCommonConfigInstance(entity.level().isClientSide()).endermenBeyondTimeSpace.get()
                && ModInteractionUtil.isEntityEnderman(entity)) {
            return true;
        }
        return entity instanceof LivingEntity living
                && (living.hasEffect(ModStatusEffects.TIME_STOP) || hasTimeStopMovement(living));
    }

    public boolean shouldInterruptEarly(Entity entity) {
        return shouldFreeze(entity)
                && !(entity instanceof net.minecraft.world.entity.item.ItemEntity);
    }

    public boolean interruptTickEarly(Entity entity) {
        if (EntitySimulations.isSimulated(entity)) {
            return false;
        }
        TimeStopVehicles.beforeServerTick(this, entity);
        if (!shouldInterruptEarly(entity)) {
            return false;
        }
        freezeEntity(entity);
        applyFrozenPosition(entity);
        applyInterruptedFreezeState(entity);
        return true;
    }

    public void freezeEntity(Entity entity) {
        if (!isFreezable(entity) || frozenEntities.containsKey(entity.getId()) || EntitySimulations.isSimulated(entity)) {
            return;
        }
        // The motion stays on the entity, as in 1.16 (a stopped entity just did not tick): knockback and pushes
        // taken in stopped time stack onto it and the entity flies when time resumes.
        frozenEntities.put(entity.getId(), new FrozenEntityState(
                entity.position(),
                entity.fallDistance,
                entity instanceof Mob mob ? keepOldNoAi(mob) : null));
        entity.fallDistance = 0;
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
        }
    }

    // A mob back from disk in stopped time reads no AI from the stop before; what it was is on the mob, as 1.16 PrevNoAi.
    private static boolean keepOldNoAi(Mob mob) {
        var saved = ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get();
        if (mob.hasData(saved)) {
            return mob.getData(saved);
        }
        boolean wasNoAi = mob.isNoAi();
        mob.setData(saved, wasNoAi);
        return wasNoAi;
    }

    /**
     * A mob saved while frozen joins its level again, its chunk back or the server up after a crash: with no stop to hold
     * it, it gets its old AI back here. A stop that still holds it freezes it again and restores it as it ends.
     */
    @ApiStatus.Internal
    public static void restoreLoadedMobIfNoStopHoldsIt(Mob mob, ServerLevel level) {
        var saved = ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get();
        if (!mob.hasData(saved)) {
            return;
        }
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        if (!level.hasData(attachmentType) || !level.getData(attachmentType).shouldFreeze(mob)) {
            mob.setNoAi(mob.getData(saved));
            mob.removeData(saved);
        }
    }

    @ApiStatus.Internal
    public void updateGrabbedEntityPosition(LivingEntity entity) {
        if (entity.level() != level || !shouldFreeze(entity) || EntitySimulations.isSimulated(entity)) {
            return;
        }
        freezeEntity(entity);
        FrozenEntityState state = frozenEntities.get(entity.getId());
        if (state != null) {
            frozenEntities.put(entity.getId(), new FrozenEntityState(
                    entity.position(), 0.0F, state.wasNoAi()));
        }
    }

    /**
     * For an add-on that moves an entity of this level on purpose while time may be stopped around it (a rewind, a
     * dodge, a teleport): call it right after the move. While the entity stays frozen in stopped time, the freeze
     * holds it where it now is (it put it back where it froze on every tick before); its motion, fall distance and AI
     * state stay as they were frozen. An entity the move took out of stopped time (or out of every stop's reach) is
     * released at once, as time resuming releases it. Server side; nothing happens to an entity no stop covers.
     * @return whether the entity stays frozen
     */
    public boolean repinOrRelease(Entity entity) {
        if (entity.level() != level || EntitySimulations.isSimulated(entity)) {
            return false;
        }
        if (!shouldFreeze(entity)) {
            unfreezeEntity(entity);
            return false;
        }
        FrozenEntityState state = frozenEntities.get(entity.getId());
        if (state == null) {
            freezeEntity(entity);
        }
        else {
            frozenEntities.put(entity.getId(), new FrozenEntityState(entity.position(), state.fallDistance(), state.wasNoAi()));
        }
        return frozenEntities.containsKey(entity.getId());
    }

    /**
     * Rule G1, for a rewind (RewindAppliedEvent): ends every stop of this level that began after the rewind's point
     * and whose chunks meet its region, as an interrupted stop ends; older stops go on.
     * @return how many stops it ended
     */
    public int endStopsBegunAfter(long rewindPoint, AABB region) {
        return endStopsBegunAfter(rewindPoint, region, stopper -> false);
    }

    /** {@link #endStopsBegunAfter(long, AABB)} but for the stops of stoppers the rewind did not reach ({@code spared}). */
    public int endStopsBegunAfter(long rewindPoint, AABB region, Predicate<Entity> spared) {
        List<Integer> ended = new ArrayList<>();
        for (Instance instance : instances.values()) {
            if (endsOnRewind(instance, rewindPoint, region, spared)) {
                ended.add(instance.id());
            }
        }
        for (int id : ended) {
            removeInstance(id, RemovalReason.INTERRUPTED);
        }
        int count = ended.size();
        for (SuspensibleStop stop : List.copyOf(suspensions.values())) {
            if (!stop.lastSegment.absolute() && hasSuspendedStop(stop.owner) && stop.lastStartedAt > rewindPoint
                    && meetsRegion(stop.lastSegment, region) && !spared.test(stop.owner)) {
                finishSuspension(stop, null);
                count++;
            }
        }
        return count;
    }

    /**
     * Rule G1 for one stop of this level: whether a rewind to this point in this region ends it, as
     * {@link #endStopsBegunAfter} decides. For a rewind that must know before it posts its RewindAppliedEvent which
     * stops go on (what they hold stays as it is).
     */
    public boolean endsOnRewind(Instance instance, long rewindPoint, AABB region) {
        return endsOnRewind(instance, rewindPoint, region, stopper -> false);
    }

    /** {@link #endsOnRewind(Instance, long, AABB)} but a stop of a stopper the rewind did not reach ({@code spared}) goes on. */
    public boolean endsOnRewind(Instance instance, long rewindPoint, AABB region, Predicate<Entity> spared) {
        if (instance.absolute() || getStartGameTime(instance) <= rewindPoint || !meetsRegion(instance, region)) {
            return false;
        }
        LivingEntity stopper = getLivingEntityById(instance.userId());
        return stopper == null || !spared.test(stopper);
    }

    /**
     * A Stand nullification (StandNullificationEvent): ends every stop of this level whose chunks meet the region, but
     * those spared, as an interrupted stop ends and without the owner's early-end refund (owner Q5); its cooldown and
     * its training still come.
     * @return how many stops it ended
     */
    @ApiStatus.Internal
    public int interruptWithoutRefund(AABB region, Predicate<Instance> spared) {
        List<Integer> ended = new ArrayList<>();
        for (Instance instance : instances.values()) {
            if (!instance.absolute() && meetsRegion(instance, region) && !spared.test(instance)) {
                ended.add(instance.id());
            }
        }
        for (int id : ended) {
            Instance instance = instances.get(id);
            if (instance != null && !instance.absolute()) {
                interruptWithoutRefund(instance);
            }
        }
        int count = ended.size();
        for (SuspensibleStop stop : List.copyOf(suspensions.values())) {
            if (!stop.lastSegment.absolute() && hasSuspendedStop(stop.owner) && meetsRegion(stop.lastSegment, region) && !spared.test(stop.lastSegment)) {
                finishSuspension(stop, stop.lastSegment.withRefundUnusedStartCost(false));
                count++;
            }
        }
        return count;
    }

    boolean cancelWorldEffect(Instance stop) {
        if (instances.get(stop.id()) != stop || stop.absolute() || !stop.isActive()) {
            return false;
        }
        interruptWithoutRefund(stop);
        return true;
    }

    private void interruptWithoutRefund(Instance stop) {
        instances.put(stop.id(), stop.withRefundUnusedStartCost(false));
        removeInstanceInternal(stop.id(), RemovalReason.INTERRUPTED);
    }

    boolean alterWorldEffect(Instance stop, int ticks) {
        if (instances.get(stop.id()) != stop || stop.absolute() || !stop.isActive()) {
            return false;
        }
        int total = (int) Math.min(TimeStopLifecycleEvent.MAX_TOTAL_TICKS,
                Math.max(stop.totalTicks(), (long) Math.max(stop.ticksPassed(), 0) + ticks));
        Instance updated = stop.withTiming(ticks, total);
        instances.put(stop.id(), updated);
        if (ticks == 0) {
            removeInstanceInternal(stop.id(), RemovalReason.EXPIRED);
            return true;
        }

        // A lengthened stop must also keep the movement the owner already had for this cast.
        LivingEntity owner = getLivingEntityById(stop.userId());
        if (ticks > stop.ticksLeft() && owner != null && owner.level() == level
                && owner.hasEffect(ModStatusEffects.TIME_STOP)) {
            extendOwnerMovement(owner, ticks + Math.max(0, -stop.ticksPassed()));
        }
        if (instances.get(stop.id()) == updated) {
            syncInstanceToAll(updated);
            SuspensibleStop suspension = suspensions.get(stop.id());
            if (suspension != null) {
                publishSuspension(suspension);
            }
        }
        return true;
    }

    /**
     * The level's game time the stop began stopping time: when it was first committed, a held stop's opening included
     * (its ticksPassed starts below 0 there). Server side.
     */
    public long getStartGameTime(Instance instance) {
        Long started = timeStopStartTimes.get(instance.id());
        return started != null ? started : level.getGameTime() - Math.max(instance.ticksPassed(), 0);
    }

    private static boolean meetsRegion(Instance instance, AABB region) {
        if (instance.chunkRange() <= 0) {
            return true;
        }
        int reach = instance.chunkRange() - 1;
        ChunkPos center = instance.centerPos();
        return (center.x - reach) * 16.0 < region.maxX && (center.x + reach + 1) * 16.0 > region.minX
                && (center.z - reach) * 16.0 < region.maxZ && (center.z + reach + 1) * 16.0 > region.minZ;
    }

    /** {@link #repinOrRelease} in the entity's own server level; false on the client and where time never stopped. */
    public static boolean repinOrReleaseOnServer(Entity entity) {
        if (!(entity.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        return serverLevel.hasData(attachmentType) && serverLevel.getData(attachmentType).repinOrRelease(entity);
    }

    /**
     * Knockback on a stopped entity adds up on its waiting motion instead of halving it (1.16 stackKnockbackInstead).
     * An angled hit keeps its angle: 1.16 punches knocked back by strength * cos(xRot) and added strength * -sin(xRot)
     * upwards on their own, which the port does after the vanilla knockback a stopped entity never reaches.
     */
    @ApiStatus.Internal
    public static void stackKnockbackWhileStopped(LivingKnockBackEvent event) {
        LivingEntity target = event.getEntity();
        float strength = event.getStrength();
        // not a hit the guard passes to the Stand: that knockback reaches the user already changed
        DamageSource source = DamageSourceModified.currentKnockbackSource(target);
        if (source instanceof DamageSourceModified angled && angled.jojo_ripples$knockbackXRotDeg() != 0) {
            angled.jojo_ripples$setKnockbackXRotAppliedStrength(strength);
            strength = angledKnockbackHorizontal(strength, angled.jojo_ripples$knockbackXRotDeg());
        }
        event.setCanceled(true);
        DamageUtil.applyKnockbackStack(target, strength, event.getRatioX(), event.getRatioZ());
        DamageSourceModified.afterKnockbackApplied(target, source);
        lastStackedKnockback = new WeakReference<>(event);
    }

    // the knockback event stackKnockbackWhileStopped last took over; weak, so it keeps no entity alive
    private static WeakReference<LivingKnockBackEvent> lastStackedKnockback = new WeakReference<>(null);

    /**
     * Whether stackKnockbackWhileStopped took this knockback over. 1.16 DamageUtil.knockback3d still added its 3D push
     * to a knockback stacked on a stopped target (LivingUtilCap.didStackKnockbackInstead).
     */
    @ApiStatus.Internal
    public static boolean stackedKnockbackInstead(LivingKnockBackEvent event) {
        return event != null && lastStackedKnockback.get() == event;
    }

    /** 1.16 StandEntityPunch: the ground part of an angled knockback, none at a right angle. */
    static float angledKnockbackHorizontal(float strength, float xRotDeg) {
        return Math.abs(xRotDeg) < 90F ? strength * Mth.cos(xRotDeg * MathUtil.DEG_TO_RAD) : 0;
    }

    public void unfreezeEntity(Entity entity) {
        if (EntitySimulations.isSimulated(entity)) {
            return;
        }
        FrozenEntityState state = frozenEntities.remove(entity.getId());
        if (state == null) {
            return;
        }
        entity.fallDistance = state.fallDistance();
        if (entity instanceof Mob mob && state.wasNoAi() != null) {
            mob.setNoAi(state.wasNoAi());
            mob.removeData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI.get());
        }
        runQueuedOnTimeResume(entity);
    }

    public void queueOnTimeResume(Entity entity, Runnable action) {
        if (entity == null || action == null || EntitySimulations.isSimulated(entity)) {
            return;
        }
        if (!shouldFreeze(entity)) {
            action.run();
            return;
        }
        onTimeResume.computeIfAbsent(entity.getId(), ignored -> new ArrayList<>()).add(action);
    }

    private void runQueuedOnTimeResume(Entity entity) {
        List<Runnable> queued = onTimeResume.remove(entity.getId());
        if (queued != null) {
            for (Runnable action : queued) {
                action.run();
            }
        }
    }

    public void reconcileFrozenEntity(Entity entity) {
        if (EntitySimulations.isSimulated(entity)) {
            return;
        }
        TimeStopVehicles.syncRoadRollerMovement(this, entity);
        if (entity.level() == level && entity.getEntityData().isDirty() && !playersVisionFrozen.isEmpty()) {
            dirtyEntityData.add(entity.getId());
        }
        if (!isFreezable(entity)) {
            unfreezeEntity(entity);
            return;
        }
        if (shouldFreeze(entity)) {
            freezeEntity(entity);
            FrozenEntityState state = frozenEntities.get(entity.getId());
            if (state != null) {
                entity.setPos(state.position());
                applyInterruptedFreezeState(entity);
            }
        }
        else {
            unfreezeEntity(entity);
        }
    }

    public void refreshTimeStopEffectState(LivingEntity entity) {
        if (entity.level() != level || EntitySimulations.isSimulated(entity)) {
            return;
        }
        reconcileFrozenEntity(entity);
        if (entity instanceof ServerPlayer player) {
            if (isTimeStopped(player)) {
                sendPlayerAwareness(player);
            }
            else {
                sendPlayerAwarenessRestore(player);
            }
        }
    }

    /** Releases this body from known foreign ordinary stops covering it for the rest of their current segments. */
    @ApiStatus.Internal
    public void releaseTargetFromOtherStandStops(LivingEntity target, Predicate<UUID> protectedOwner) {
        if (target.level() != level || !target.isAlive() || EntitySimulations.isSimulated(target)) {
            return;
        }
        boolean changed = false;
        ChunkPos chunk = target.chunkPosition();
        for (Instance stop : instances.values()) {
            if (stop.isActive() && !stop.absolute() && stop.userId() != target.getId() && stop.covers(chunk)) {
                LivingEntity owner = getLivingEntityById(stop.userId());
                long segment = getMovementSegmentToken(stop);
                if (owner != null && !owner.getUUID().equals(target.getUUID()) && !protectedOwner.test(owner.getUUID())
                        && segment != 0L) {
                    changed |= targetReleases.computeIfAbsent(target, ignored -> new HashSet<>()).add(segment);
                }
            }
        }
        if (changed) {
            broadcastMovementGrants(target);
            refreshTimeStopEffectState(target);
            if (target.level() == level && !target.isRemoved() && isTargetReleased(target)) {
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,
                        new TrRefreshMovementInTimeStopPacket(target.getId(), chunk, true));
            }
        }
    }

    public void removeInstance(int id) {
        removeInstance(id, RemovalReason.EXPLICIT);
    }

    /** Ability-driven removal. Absolute instances are settled only by their owner or lifecycle. */
    public void removeInstance(int id, RemovalReason reason) {
        Instance instance = instances.get(id);
        if (instance == null || !instance.absolute()) {
            removeInstanceInternal(id, reason);
        }
    }

    private void removeInstanceInternal(int id, RemovalReason reason) {
        Objects.requireNonNull(reason);
        Instance removed = instances.remove(id);
        endMovementSegment(id);
        heldWithoutUser.remove(id);
        if (removed != null) {
            TimeStopScheduledTickHold.refresh(level, true);
            if (reason == RemovalReason.SUSPENDED) {
                timeStopStarters.remove(id);
                timeStopStartCharges.remove(id);
                timeStopStartTimes.remove(id);
            }
            else {
                applyTimeStopCooldown(removed);
            }
            removeTimeStopEffectIfNoActiveInstance(removed);
            reconcileFrozenEntities();
            restoreTimeStopGamerulesIfNoActiveInstances();
            syncRemovedInstanceToAll(id, reason == RemovalReason.SUSPENDED ? suspensions.get(id) : null);
            updateAllPlayerAwareness();
            pruneViewersIfNoStopLeft();
            ModEventHooks.onTimeStopRemoved(level, removed, reason);
        }
    }

    // a viewer gone before the last stop ended meets neither the awareness pass above nor the data sync, which needs a stop
    private void pruneViewersIfNoStopLeft() {
        if (instances.isEmpty() && !playersVisionFrozen.isEmpty()) {
            pruneFrozenVisionPlayers();
        }
    }

    // 1.16 TimeStopHandler.reset (the last player leaving) only dropped the stops: no cooldown or training. The
    // owner's early-end refund still gives back the unused share of each start.
    @ApiStatus.Internal
    public void reset() {
        for (SuspensibleStop stop : List.copyOf(suspensions.values())) {
            endSuspension(stop.owner);
        }
        List<Instance> removedInstances = new ArrayList<>(instances.values());
        instances.clear();
        TimeStopScheduledTickHold.refresh(level, true);
        movementSegments.clear();
        targetReleases.clear();
        overtimeStops.clear();
        for (LivingEntity user : List.copyOf(movementGrants.keySet())) {
            updateMovementGrant(user, null);
        }
        heldWithoutUser.clear();
        for (Instance removed : removedInstances) {
            LivingEntity user = getLivingEntityById(removed.userId());
            StandPower power = user != null ? PowerClass.STAND.get(user) : null;
            StartCharge charge = timeStopStartCharges.get(removed.id());
            if (power != null && power.hasPower() && charge != null) {
                refundUnusedTimeStopStartCost(power, removed, Math.max(removed.ticksPassed(), 0), charge);
            }
        }
        timeStopStarters.clear();
        timeStopStartCharges.clear();
        timeStopStartTimes.clear();
        for (Instance removed : removedInstances) {
            removeTimeStopEffectIfNoActiveInstance(removed);
        }
        reconcileFrozenEntities();
        restoreTimeStopGamerulesIfNoActiveInstances();
        for (Instance removed : removedInstances) {
            syncRemovedInstanceToAll(removed.id());
        }
        updateAllPlayerAwareness();
        pruneFrozenVisionPlayers();
        for (Instance removed : removedInstances) {
            ModEventHooks.onTimeStopRemoved(
                    level, removed, RemovalReason.RESET);
        }
    }

    /**
     * 1.16 TimeResume: the first press leaves 11 ticks, so the resume sound plays on the next tick and time resumes
     * about 0.55 s after the press. A second press, or a first one with 11 ticks or fewer left, resumes at once.
     */
    /** Requests a manual resume from this stop's owner in their own level. */
    public boolean requestManualResume(LivingEntity user) {
        if (TimeStopRestrictions.isHeldByAbsoluteStop(user)) return false;
        Instance instance = instances.get(user.getId());
        return user.level() == level && instance != null && instance.userId() == user.getId()
                && requestManualResume(instance);
    }

    /** Legacy resume by ID. Absolute stops require the owner overload. */
    public boolean requestManualResume(int id) {
        Instance instance = instances.get(id);
        return instance != null && !instance.absolute()
                && !TimeStopRestrictions.isHeldByAbsoluteStop(getLivingEntityById(instance.userId()))
                && requestManualResume(instance);
    }

    private boolean requestManualResume(Instance instance) {
        int id = instance.id();
        if (!instance.isActive()) {
            return false;
        }
        int ticks = manualResumeTicks(instance);
        boolean deferredAudio = !instance.ticksManuallySet() && overtimeStops.containsKey(id);
        // 1.16 setTicksLeft: a stop first cut from over 30 ticks to under 30 still says its resume line
        boolean forceResumeVoiceLine = !instance.ticksManuallySet()
                && (deferredAudio || instance.ticksLeft() > Instance.TIME_RESUME_VOICELINE_TICKS
                        && ticks < Instance.TIME_RESUME_VOICELINE_TICKS);
        Instance updated = instance.withTicksLeft(ticks, true, forceResumeVoiceLine);
        if (ticks <= 0 && (deferredAudio || instance.ticksLeft() > Instance.TIME_RESUME_SOUND_TICKS)) {
            // resumed before the resume sound's tick (11 left, or two presses in one tick): play it now
            playResumeSound(updated, true);
        }
        instances.put(id, updated);
        if (!updated.isActive()) TimeStopScheduledTickHold.refresh(level, true);
        syncInstanceToAll(updated);
        SuspensibleStop stop = suspensions.get(id);
        if (stop != null && stop.flow.beginEnding()) {
            publishSuspension(stop);
        }
        return true;
    }

    /** 1.16 TimeResume.perform: 11 ticks on the first press, 0 on a second one or with 11 or fewer left. */
    static int manualResumeTicks(Instance instance) {
        return !instance.ticksManuallySet() && instance.ticksLeft() > Instance.TIME_RESUME_FIRST_CLICK_TICKS
                ? Instance.TIME_RESUME_FIRST_CLICK_TICKS
                : 0;
    }

    public void tickLifecycle() {
        List<PendingRemoval> pendingRemovals = new ArrayList<>();
        List<PendingOvertime> pendingOvertimes = new ArrayList<>();
        List<ForecastCheck> forecasts = new ArrayList<>();
        var iter = instances.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Instance previous = entry.getValue();
            Instance instance = previous.tickDown();
            OvertimeStop overtime = overtimeStops.get(instance.id());
            boolean deferredAudio = overtime != null && !instance.ticksManuallySet();
            boolean offersOvertime = deferredAudio && instance.ticksLeft() == 0 && canOfferOvertime(instance, overtime);
            boolean manualResume = instance.ticksManuallySet() && instance.ticksLeft() <= 0;
            boolean shouldEnd = !manualResume && shouldEndTimeStop(instance, offersOvertime);
            if (instance.isActive() && !shouldEnd) {
                if (!deferredAudio) {
                    boolean forcedResumeVoiceLinePlayed = playResumeVoiceLine(instance);
                    if (forcedResumeVoiceLinePlayed) {
                        instance = instance.withForceResumeVoiceLine(false);
                    }
                    playResumeSound(instance);
                }
                applySprintFloat(instance);
                entry.setValue(instance);
                boolean settled = previous.isStartupSettling() && !instance.isStartupSettling();
                if (overtime != null) {
                    forecasts.add(new ForecastCheck(instance, overtime, settled));
                }
                else if (settled) {
                    syncInstanceToAll(instance);
                }
            }
            else if (!shouldEnd && offersOvertime) {
                pendingOvertimes.add(new PendingOvertime(previous, instance, overtime));
            }
            else {
                playEndingAudio(instance, shouldEnd, deferredAudio);
                iter.remove();
                pendingRemovals.add(tickRemoval(instance, shouldEnd));
            }
        }
        for (PendingOvertime pending : pendingOvertimes) {
            resolveOvertime(pending, pendingRemovals);
        }
        for (ForecastCheck check : forecasts) {
            syncExtensionForecast(check);
        }
        if (!pendingRemovals.isEmpty()) {
            TimeStopScheduledTickHold.refresh(level, true);
            applyTimeStopCooldowns(pendingRemovals.stream()
                    .map(PendingRemoval::instance)
                    .toList());
            for (PendingRemoval removal : pendingRemovals) {
                removeTimeStopEffectIfNoActiveInstance(
                        removal.instance());
            }
            reconcileFrozenEntities();
            restoreTimeStopGamerulesIfNoActiveInstances();
            for (PendingRemoval removal : pendingRemovals) {
                syncRemovedInstanceToAll(removal.instance().id());
            }
            updateAllPlayerAwareness();
        }
        if (!instances.isEmpty() && !playersVisionFrozen.isEmpty()) {
            manualEntitiesDataSync();
        }
        pruneViewersIfNoStopLeft();
        for (PendingRemoval removal : pendingRemovals) {
            ModEventHooks.onTimeStopRemoved(
                    level, removal.instance(), removal.reason());
        }
    }

    private boolean canOfferOvertime(Instance instance, OvertimeStop overtime) {
        int limit = TimeStopLifecycleEvent.MAX_TOTAL_TICKS - TimeStopOvertimePolicy.EXTENSION_TICKS;
        ResourceLocation standType = instance.standTypeId().orElse(null);
        return instance.totalTicks() <= limit && elapsedSessionTicks(instance) <= limit && standType != null
                && isOvertimeOwner(overtime.owner, instance.userId(), standType);
    }

    private long elapsedSessionTicks(Instance instance) {
        SuspensibleStop stop = suspensions.get(instance.id());
        return (long) instance.ticksPassed() + (stop != null ? stop.flow.usedTicks() : 0);
    }

    private void resolveOvertime(PendingOvertime pending, List<PendingRemoval> pendingRemovals) {
        Instance expired = pending.expiring();
        int id = expired.id();
        OvertimeStop overtime = pending.overtime();
        if (instances.get(id) != pending.previous() || overtimeStops.get(id) != overtime) {
            return;
        }
        boolean paid = false;
        if (canOfferOvertime(expired, overtime)) {
            try {
                paid = overtime.policy.payForExtension(overtime.owner, expired, overtime.priorExtensions);
            }
            catch (RuntimeException error) {
                JojoMod.getLogger().error("Time-stop overtime purchase for {} failed.", expired.standTypeId().orElse(null), error);
            }
        }
        if (instances.get(id) != pending.previous()) {
            return;
        }
        if (paid && canOfferOvertime(expired, overtime)) {
            int ticks = TimeStopOvertimePolicy.EXTENSION_TICKS;
            Instance extended = expired.withTiming(ticks, expired.totalTicks() + ticks).withStaminaCostTick(0.0F);
            if (overtime.priorExtensions == 0) {
                overtime.trainingTickLimit = (int) elapsedSessionTicks(expired);
            }
            overtime.priorExtensions++;
            instances.put(id, extended);
            extendOwnerMovement(overtime.owner, ticks);
            if (instances.get(id) == extended) {
                syncInstanceToAll(extended);
                SuspensibleStop stop = suspensions.get(id);
                if (stop != null) {
                    publishSuspension(stop);
                }
            }
        }
        else {
            playEndingAudio(expired, false, true);
            if (instances.remove(id, pending.previous())) {
                pendingRemovals.add(tickRemoval(expired, false));
            }
        }
    }

    // What an owner can buy changes while a segment runs (a kill, a refund, a realm entered), and a client that is not told when it
    // does finds out at the boundary, where the packet that extends the stop is the first it hears of it: the forecast is asked every
    // tick, and the stop is sent again to every player when the answer is not the one they were last given. Like the purchase, it is
    // asked after the loop, so that a policy cannot change the stops while they are iterated.
    private void syncExtensionForecast(ForecastCheck check) {
        Instance instance = check.instance();
        OvertimeStop overtime = check.overtime();
        if (instances.get(instance.id()) != instance || overtimeStops.get(instance.id()) != overtime) {
            return;
        }
        boolean mayExtend = mayExtend(instance);
        if (check.resend() || mayExtend != overtime.mayExtendSent) {
            syncInstanceToAll(instance, mayExtend);
        }
    }

    private void extendOwnerMovement(LivingEntity owner, int ticks) {
        // Lifecycle runs before the owner ticks its effects, including on the purchase tick.
        int duration = ticks + 1;
        MobEffectInstance effect = owner.getEffect(ModStatusEffects.TIME_STOP);
        if (effect == null) {
            owner.forceAddEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, duration, 0, false, false, true), null);
        }
        else if (!effect.isInfiniteDuration() && effect.getDuration() < duration) {
            // Refresh the same effect and keep its already-authorized foreign segment tokens.
            effect.update(new MobEffectInstance(ModStatusEffects.TIME_STOP, duration, effect.getAmplifier(),
                    effect.isAmbient(), effect.isVisible(), effect.showIcon()));
            owner.forceAddEffect(effect, null);
        }
        MobEffectInstance currentEffect = owner.getEffect(ModStatusEffects.TIME_STOP);
        if (currentEffect != null && authorizedSegments(owner) == null) {
            updateMovementGrant(owner, new MovementGrant(currentEffect, List.of()));
        }
    }

    private void playEndingAudio(Instance expired, boolean interrupted, boolean deferredAudio) {
        if (interrupted) {
            return;
        }
        if (deferredAudio || expired.forceResumeVoiceLine()) {
            playResumeVoiceLine(deferredAudio ? expired.withForceResumeVoiceLine(true) : expired);
        }
        if (!expired.ticksManuallySet() && (deferredAudio || swiftSegment(expired) != null)) {
            playResumeSound(expired, true);
        }
    }

    private PendingRemoval tickRemoval(Instance expired, boolean interrupted) {
        heldWithoutUser.remove(expired.id());
        endMovementSegment(expired.id());
        RemovalReason reason = interrupted ? RemovalReason.INTERRUPTED
                : expired.ticksManuallySet() ? RemovalReason.MANUAL_RESUME : RemovalReason.EXPIRED;
        return new PendingRemoval(expired, reason);
    }

    private void applySprintFloat(Instance instance) {
        ServerPlayer player = getServerPlayerByEntityId(instance.userId());
        if (player == null || !usesLegacySprintFloat(level) || instance.isStartupSettling() || !canPlayerMoveInStoppedTime(player)
                || !instance.covers(new ChunkPos(player.blockPosition()))) {
            clearTimeStopFloat(player);
            return;
        }
        applyTimeStopFloat(player, isTimeStopFloatInput(player));
    }

    public static boolean applyTimeStopFloat(Player player, boolean inputHeld) {
        if (TimeStopRestrictions.isHeldByAbsoluteStop(player)) {
            clearTimeStopFloat(player);
            return false;
        }
        PlayerMovementInputData input = PlayerMovementInputData.get(player);
        if (input == null) {
            return false;
        }
        if (!inputHeld || player.getAbilities().flying || player.onGround()) {
            input.timeStopFloatActive = false;
            return false;
        }
        Vec3 motion = player.getDeltaMovement();
        if (!input.timeStopFloatActive) {
            if (motion.y > TIME_STOP_SPRINT_FLOAT_START_THRESHOLD) {
                return false;
            }
            input.timeStopFloatActive = true;
        }
        double upwardVelocity = roundaboutTimeStopFloatVelocity(motion.y);
        player.setDeltaMovement(motion.x, upwardVelocity, motion.z);
        player.hasImpulse = true;
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.hurtMarked = true;
        }
        player.fallDistance = 0.0F;
        return true;
    }

    private static double roundaboutTimeStopFloatVelocity(double currentYVelocity) {
        double liftVelocity = TIME_STOP_SPRINT_FLOAT_LIFT_VELOCITY * TIME_STOP_SPRINT_FLOAT_LIFT_MULTIPLIER;
        double steadyVelocity = TIME_STOP_SPRINT_FLOAT_STEADY_VELOCITY * TIME_STOP_SPRINT_FLOAT_LIFT_MULTIPLIER;
        double upwardVelocity = liftVelocity;
        double recoveredVelocity = currentYVelocity + liftVelocity;
        if (recoveredVelocity >= steadyVelocity) {
            upwardVelocity = steadyVelocity;
        }
        return Math.max(currentYVelocity, upwardVelocity);
    }

    public static double travelGravityForTimeStopFloat(Player player, double gravity) {
        PlayerMovementInputData input = PlayerMovementInputData.get(player);
        if (usesLegacySprintFloat(player.level()) && getOwnMovementStop(player) != null
                && input != null && input.timeStopFloatActive && !player.onGround() && !player.getAbilities().flying) {
            player.fallDistance = 0.0F;
            return 0.0D;
        }
        return gravity;
    }

    public static void clearTimeStopFloat(Player player) {
        PlayerMovementInputData input = PlayerMovementInputData.get(player);
        if (input != null) {
            input.timeStopFloatActive = false;
        }
    }

    public static boolean usesLegacySprintFloat(Level level) {
        return JojoModConfig.getCommonConfigInstance(level.isClientSide()).ownerMovementMode.get()
                == JojoModConfig.TimeStopMovementMode.LEGACY_SPRINT_FLOAT;
    }

    private static boolean isTimeStopFloatInput(Player player) {
        PlayerMovementInputData input = PlayerMovementInputData.get(player);
        return input != null && input.sprint && input.jumping;
    }

    private void updateFrozenVisionState(ServerPlayer player, boolean canSee) {
        if (canSee) {
            unfreezePlayerVision(player);
        }
        else {
            if (playersVisionFrozen.add(player.getUUID()) && playersVisionFrozen.size() == 1) {
                // Capture data that was already dirty when the first viewer froze.
                for (Entity entity : level.getAllEntities()) {
                    if (entity.getEntityData().isDirty()) {
                        dirtyEntityData.add(entity.getId());
                    }
                }
            }
        }
    }

    private void unfreezePlayerVision(ServerPlayer player) {
        UUID playerId = player.getUUID();
        if (removeFrozenViewer(playerId) || delayedEntityData.containsKey(playerId)) {
            sendDataOnTimeStopUnfreeze(player);
        }
    }

    private void clearFrozenVisionForPlayer(ServerPlayer player) {
        UUID playerId = player.getUUID();
        removeFrozenViewer(playerId);
        delayedEntityData.remove(playerId);
    }

    private boolean removeFrozenViewer(UUID playerId) {
        boolean removed = playersVisionFrozen.remove(playerId);
        if (playersVisionFrozen.isEmpty()) {
            dirtyEntityData.clear();
        }
        return removed;
    }

    @ApiStatus.Internal
    public static void onEntityDataDirty(Entity entity) {
        if (entity.level() instanceof ServerLevel level && level.getServer().isSameThread()
                && !EntitySimulations.isSimulated(entity)) {
            var key = ModDataAttachmentTypes.TIME_STOP.get();
            if (level.hasData(key)) {
                TimeStopState state = level.getData(key);
                if (!state.playersVisionFrozen.isEmpty()) {
                    state.dirtyEntityData.add(entity.getId());
                }
            }
        }
    }

    private void manualEntitiesDataSync() {
        pruneFrozenVisionPlayers();
        if (dirtyEntityData.isEmpty()) {
            return;
        }
        int[] pending = dirtyEntityData.toIntArray();
        dirtyEntityData.clear();
        for (int entityId : pending) {
            Entity entity = level.getEntity(entityId);
            if (entity == null || entity.isRemoved()) {
                continue;
            }
            SynchedEntityData entityData = entity.getEntityData();
            if (!entityData.isDirty()) {
                continue;
            }
            List<ServerPlayer> trackingPlayers = NetworkUtil.getTrackingPlayers(entity)
                    .map(connection -> connection.getPlayer())
                    .toList();
            if (trackingPlayers.stream().noneMatch(player -> playersVisionFrozen.contains(player.getUUID()))) {
                // A viewer may start tracking this still-dirty entity before the stop ends.
                dirtyEntityData.add(entityId);
                continue;
            }
            List<SynchedEntityData.DataValue<?>> packedData = entityData.packDirty();
            if (packedData == null || packedData.isEmpty()) {
                continue;
            }
            for (ServerPlayer tracking : trackingPlayers) {
                if (playersVisionFrozen.contains(tracking.getUUID())) {
                    addDataForTimeStopUnfreeze(tracking, entity, packedData);
                }
                else {
                    PacketDistributor.sendToPlayer(tracking, new TrDirectEntityDataPacket(entity.getId(), packedData));
                }
            }
        }
    }

    private void addDataForTimeStopUnfreeze(ServerPlayer player, Entity entity, List<SynchedEntityData.DataValue<?>> newData) {
        Map<Integer, Map<Integer, SynchedEntityData.DataValue<?>>> entitiesData = delayedEntityData
                .computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
        Map<Integer, SynchedEntityData.DataValue<?>> dataByAccessor = entitiesData
                .computeIfAbsent(entity.getId(), ignored -> new HashMap<>());
        for (SynchedEntityData.DataValue<?> dataValue : newData) {
            dataByAccessor.put(dataValue.id(), dataValue);
        }
    }

    private void sendDataOnTimeStopUnfreeze(ServerPlayer player) {
        Map<Integer, Map<Integer, SynchedEntityData.DataValue<?>>> entitiesData = delayedEntityData.remove(player.getUUID());
        if (entitiesData == null || entitiesData.isEmpty()) {
            return;
        }
        for (var entry : entitiesData.entrySet()) {
            Map<Integer, SynchedEntityData.DataValue<?>> data = entry.getValue();
            if (!data.isEmpty()) {
                PacketDistributor.sendToPlayer(player, new TrDirectEntityDataPacket(entry.getKey(), new ArrayList<>(data.values())));
            }
        }
    }

    private void pruneFrozenVisionPlayers() {
        playersVisionFrozen.removeIf(playerId -> !isPlayerInLevel(playerId));
        delayedEntityData.keySet().removeIf(playerId -> !isPlayerInLevel(playerId));
        if (playersVisionFrozen.isEmpty()) {
            dirtyEntityData.clear();
        }
    }

    private boolean isPlayerInLevel(UUID playerId) {
        for (ServerPlayer player : level.players()) {
            if (player.getUUID().equals(playerId)) {
                return true;
            }
        }
        return false;
    }

    private void freezeTimeStopGamerulesIfNeeded() {
        MinecraftServer server = level.getServer();
        if (gamerulesFrozen || hasActiveTimeStopInAnyLevel(server)) {
            return;
        }
        GameRules gameRules = server.overworld().getGameRules();
        previousDaylightCycle = gameRules.getBoolean(GameRules.RULE_DAYLIGHT);
        gameRules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        previousWeatherCycle = gameRules.getBoolean(GameRules.RULE_WEATHER_CYCLE);
        gameRules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        gamerulesFrozen = true;
    }

    private void restoreTimeStopGamerulesIfNoActiveInstances() {
        MinecraftServer server = level.getServer();
        if (!gamerulesFrozen || hasActiveTimeStopInAnyLevel(server)) {
            return;
        }
        GameRules gameRules = server.overworld().getGameRules();
        gameRules.getRule(GameRules.RULE_DAYLIGHT).set(previousDaylightCycle, server);
        gameRules.getRule(GameRules.RULE_WEATHER_CYCLE).set(previousWeatherCycle, server);
        gamerulesFrozen = false;
    }

    private static boolean hasActiveTimeStopInAnyLevel(MinecraftServer server) {
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        for (ServerLevel serverLevel : server.getAllLevels()) {
            if (serverLevel.hasData(attachmentType)
                    && serverLevel.getData(attachmentType).instances.values().stream().anyMatch(Instance::isActive)) {
                return true;
            }
        }
        return false;
    }

    private void reconcileFrozenEntities() {
        for (Integer entityId : new ArrayList<>(frozenEntities.keySet())) {
            Entity entity = level.getEntity(entityId);
            if (entity == null || entity.isRemoved()) {
                frozenEntities.remove(entityId);
                onTimeResume.remove(entityId);
                continue;
            }
            if (shouldFreeze(entity)) {
                FrozenEntityState state = frozenEntities.get(entityId);
                if (state != null) {
                    entity.setPos(state.position());
                }
                applyInterruptedFreezeState(entity);
            }
            else {
                unfreezeEntity(entity);
            }
        }
    }

    private void reconcileEntitiesForInstance(Instance instance) {
        for (Entity entity : UtilFunctions.getEntities(level)) {
            if (instance.covers(new ChunkPos(entity.blockPosition()))) {
                if (instance.absolute() && TimeStopRestrictions.isHeldByAbsoluteStop(entity)) {
                    entity.getExistingData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                            .ifPresent(EntityActionInputState::discardBlockedBuffers);
                }
                reconcileFrozenEntity(entity);
            }
        }
    }

    private void applyTimeStopCooldown(Instance removed) {
        applyTimeStopCooldowns(List.of(removed));
    }

    private int getTrainingTicks(int instanceId, int ticksPassed) {
        OvertimeStop overtime = overtimeStops.get(instanceId);
        return overtime != null ? Math.min(ticksPassed, overtime.trainingTickLimit) : ticksPassed;
    }

    private void applyTimeStopCooldowns(List<Instance> removedInstances) {
        List<TimeStopSettlement> settlements =
                new ArrayList<>(removedInstances.size());
        Map<StandPower, Integer> cooldownTicks =
                new IdentityHashMap<>();
        Map<StandPower, String> cooldownAbilities =
                new IdentityHashMap<>();
        // the ability whose use the longest stop was, for the no-cooldown mode's fatigue (none for a stop no ability began)
        Map<StandPower, Ability> fatigueAbilities =
                new IdentityHashMap<>();
        for (Instance removed : removedInstances) {
            SuspensibleStop suspendedStop = suspensions.get(removed.id());
            if (suspendedStop != null) {
                finishSuspension(suspendedStop, removed);
                continue;
            }
            LivingEntity user = getLivingEntityById(removed.userId());
            StandPower power =
                    user != null ? PowerClass.STAND.get(user) : null;
            if (power != null && power.hasPower()) {
                int effectiveTicksPassed =
                        Math.max(removed.ticksPassed(), 0);
                settlements.add(new TimeStopSettlement(
                        power, removed, effectiveTicksPassed,
                        getTrainingTicks(removed.id(), effectiveTicksPassed),
                        getStartingAbility(removed, power),
                        timeStopStartCharges.get(removed.id())));
                Integer previousTicks = cooldownTicks.get(power);
                if (previousTicks == null || effectiveTicksPassed > previousTicks) {
                    cooldownTicks.put(power, effectiveTicksPassed);
                    cooldownAbilities.put(power, getCooldownAbilityName(removed, power));
                    Ability starter = timeStopStarters.containsKey(removed.id()) ? getStartingAbility(removed, power) : null;
                    if (starter != null) {
                        fatigueAbilities.put(power, starter);
                    }
                    else {
                        fatigueAbilities.remove(power);
                    }
                }
            }
        }
        for (Instance removed : removedInstances) {
            if (!instances.containsKey(removed.id())) {
                overtimeStops.remove(removed.id());
                timeStopStarters.remove(removed.id());
                timeStopStartCharges.remove(removed.id());
                timeStopStartTimes.remove(removed.id());
            }
        }
        for (TimeStopSettlement settlement : settlements) {
            refundUnusedTimeStopStartCost(
                    settlement.power(),
                    settlement.instance(),
                    settlement.effectiveTicksPassed(),
                    settlement.startCharge());
        }
        // 1.16 TimeStopInstance.onRemoved: the learning goes to the time stop that started it.
        for (TimeStopSettlement settlement : settlements) {
            TimeStopLearning.onTimeStopEnded(
                    settlement.power(),
                    settlement.timeStop(),
                    settlement.trainingTicks());
        }
        for (Map.Entry<StandPower, Integer> cooldown
                : cooldownTicks.entrySet()) {
            StandPower power = cooldown.getKey();
            // the stop's start paid its repeat (TimeStopAbility); its end adds the cooldown it skips to its fatigue
            StandAbilityFatigue.withoutFatigue(() -> TimeStopCooldowns.setTimeStopCooldownsOnTimeStopEnd(
                    power,
                    cooldownAbilities.get(cooldown.getKey()),
                    cooldown.getValue()));
            Ability fatigued = fatigueAbilities.get(power);
            if (fatigued != null) {
                StandAbilityFatigue.addFatigue(power, fatigued,
                        TimeStopCooldowns.timeStopCooldown(power, cooldown.getValue()));
            }
        }
    }

    /**
     * 1.16 TimeStopInstance.onRemoved put the cooldown on the TimeStop action that
     * started the instance, so an add-on time stop is cooled down under its own name.
     */
    private String getCooldownAbilityName(Instance removed, StandPower power) {
        AbilityId starter = timeStopStarters.get(removed.id());
        if (starter != null && starter.powerTypeId() != null) {
            return starter.nameInMoveset();
        }
        Ability timeStop = getMovesetTimeStopAbility(power);
        return timeStop != null ? timeStop.name() : TimeStopCooldowns.TIME_STOP;
    }

    /**
     * The ability whose unlock keeps the instance running. 1.16 TimeStopInstance.tick
     * checked the action that started it, not a fixed name, so Shadow The World's
     * "shadow_world_time_stop" and Catch the Rainbow's rain stop keep their instance.
     */
    @Nullable
    private Ability getStartingAbility(Instance instance, StandPower power) {
        AbilityId starter = timeStopStarters.get(instance.id());
        if (starter == null || starter.powerTypeId() == null) {
            return getMovesetTimeStopAbility(power);
        }
        Ability ability = power.getMoveset().getAbility(starter.nameInMoveset());
        return ability != null && starter.equals(ability.abilityId) ? ability : null;
    }

    /**
     * For instances started without an ability (API callers): the moveset's "time_stop",
     * otherwise its first time-stop ability under any name.
     */
    @Nullable
    private static Ability getMovesetTimeStopAbility(StandPower power) {
        Ability timeStop = power.getMoveset().getAbility(TimeStopLearning.TIME_STOP);
        if (timeStop != null) {
            return timeStop;
        }
        for (Ability ability : power.getMoveset().abilities.values()) {
            if (ability instanceof TimeStopAbility) {
                return ability;
            }
        }
        return null;
    }

    /**
     * The time stop a Stand trains and is costed by when no ability is at hand.
     */
    @ApiStatus.Internal
    @Nullable
    public static Ability getDefaultTimeStopAbility(@Nullable StandPower power) {
        return power != null ? getMovesetTimeStopAbility(power) : null;
    }

	private void refundUnusedTimeStopStartCost(StandPower power, Instance removed, int effectiveTicksPassed,
			@Nullable StartCharge startCharge) {
		if (!removed.refundUnusedStartCost()) {
			return;
		}
		if (power.isStaminaInfinite() || startCharge == null) {
			return;
		}
		// a share of what the start took (policy and multiplier included), never repriced at the end
		float refund = getUnusedStartCostRefund(startCharge.charged(), startCharge.unrefundable(),
				startCharge.durationTicks(), effectiveTicksPassed);
		if (refund > 0.0F) {
			power.setStamina(power.getStamina() + refund);
		}
	}

	/**
	 * (charged - unrefundable) x unused ticks / total ticks, never below 0; nothing without a recorded charge.
	 * The owner's example: a full 200-tick stop that cost 1000, whose shortest stop costs 100, resumed after 10 ticks
	 * gives back 900 x 190 / 200 = 855; the shortest stop itself gives back nothing.
	 */
	static float getUnusedStartCostRefund(float chargedStartCost, float unrefundableStartCost, int totalTicks,
			int effectiveTicksPassed) {
		if (!(chargedStartCost > 0.0F) || !Float.isFinite(chargedStartCost) || totalTicks <= 0
				|| !Float.isFinite(unrefundableStartCost)) {
			return 0.0F;
		}
		float refundable = chargedStartCost - Math.max(unrefundableStartCost, 0.0F);
		int elapsedTicks = Math.max(0, Math.min(effectiveTicksPassed, totalTicks));
		if (!(refundable > 0.0F) || elapsedTicks >= totalTicks) {
			return 0.0F;
		}
		return refundable * (float) (totalTicks - elapsedTicks) / (float) totalTicks;
	}

    private void removeTimeStopEffectIfNoActiveInstance(Instance removed) {
        LivingEntity user = getLivingEntityById(removed.userId());
        if (user instanceof Player player) {
            clearTimeStopFloat(player);
        }
        if (user != null && user.hasEffect(ModStatusEffects.TIME_STOP)
                && instances.values().stream().noneMatch(instance -> instance.isActive() && instance.userId() == removed.userId())) {
            user.removeEffect(ModStatusEffects.TIME_STOP);
        }
    }

    private boolean shouldEndTimeStop(Instance instance, boolean settleStaminaBeforeOvertime) {
        if (instance.userId() < 0 && !heldWithoutUser.isEmpty() && heldWithoutUser.contains(instance.id())) {
            return false;
        }
        LivingEntity user = getLivingEntityById(instance.userId());
        if (user == null || !user.isAlive() || (instance.absolute() && user.level() != level)) {
            return true;
        }
        StandPower power = PowerClass.STAND.get(user);
        if (power == null || !power.hasPower()) {
            return true;
        }
        Ability timeStop = getStartingAbility(instance, power);
        if (timeStop == null || !timeStop.isAbilityUnlocked(power)) {
            return true;
        }
        if (instance.isStartupSettling()) {
            return false;
        }
        float staminaCostTick = instance.staminaCostTick();
        if (staminaCostTick > 0) {
            staminaCostTick *= PlayerClientBroadcastedSettings.getTimeStopStaminaCostMultiplier(power);
            boolean heldByAbsolute = Boolean.FALSE.equals(absoluteServerMovement(user));
            // 1.16 took the stopper's regeneration back; the no-cooldown mode leaves him its stopped-time share.
            // A frozen owner has no regeneration tick to offset, or to settle a deferred debit.
            if (!heldByAbsolute && StandAbilityFatigue.regenKeptDuringUse(power) <= 0.0F) {
                staminaCostTick += power.getStaminaTickGain();
            }
            if (!power.consumeStamina(staminaCostTick, !settleStaminaBeforeOvertime && !heldByAbsolute)) {
                power.setStamina(0);
                return true;
            }
        }
        return false;
    }

    @Nullable
    private SuspensibleStop swiftSegment(Instance instance) {
        SuspensibleStop stop = suspensions.get(instance.id());
        return stop != null && stop.flow.segmentOrdinal() > 1 ? stop : null;
    }

    private boolean playResumeVoiceLine(Instance instance) {
        SuspensibleStop swift = swiftSegment(instance);
        int voiceEligibilityTicks = swift != null ? swift.original.totalTicks() : instance.totalTicks();
        if (instance.resumeVoiceLineUserId() < 0 || voiceEligibilityTicks < 100
                || hasForeignAbsoluteStopAtCenter(instance)) {
            return false;
        }
        if (instance.ticksLeft() == Instance.TIME_RESUME_SOUND_TICKS) {
            return false;
        }
        if (instance.ticksLeft() != Instance.TIME_RESUME_VOICELINE_TICKS && !instance.forceResumeVoiceLine()) {
            return false;
        }
        LivingEntity resumeVoiceLineUser = getLivingEntityById(instance.resumeVoiceLineUserId());
        StandPower power = resumeVoiceLineUser != null ? PowerClass.STAND.get(resumeVoiceLineUser) : null;
        TimeStopAudioDecision decision = resumeVoiceLineUser != null
                ? TimeStopBehaviorPolicies.resolveAudio(
                        instance.standTypeId().orElse(null),
                        new TimeStopAudioContext(
                                TimeStopAudioCue.RESUME_VOICE,
                                resumeVoiceLineUser,
                                power,
                                null,
                                instance,
                                false))
                : TimeStopAudioDecision.silent();
        Holder<SoundEvent> voiceLine = switch (decision.kind()) {
            case PASS -> power != null
                    ? getResumeVoiceLine(instance, power)
                    : null;
            case SOUND -> decision.sound();
            case SILENT -> null;
        };
        if (resumeVoiceLineUser != null && power != null && decision.kind() != TimeStopAudioDecision.Kind.SILENT) {
            // 1.16 sayVoiceLine without interrupting: a line still being said keeps playing
            JojoModUtil.sayVoiceLine(
                    resumeVoiceLineUser,
                    voiceLine,
                    ModSoundEvents.VOICELINE_TIME_RESUME,
                    1.0F,
                    1.0F,
                    200,
                    false);
        }
        return instance.forceResumeVoiceLine();
    }

    @Nullable
    private Holder<SoundEvent> getResumeVoiceLine(Instance instance, StandPower power) {
        if (power.getPowerType() == ModStands.STAR_PLATINUM.get()) {
            return ModSoundEvents.JOTARO_TIME_RESUMES;
        }
		if (power.getPowerType() == ModStands.THE_WORLD.get()) {
			return instance.ticksManuallySet() ? ModSoundEvents.DIO_TIME_RESUMES : ModSoundEvents.DIO_TIMES_UP;
		}
		return null;
	}

	private void playResumeSound(Instance instance) {
        playResumeSound(instance, false);
    }

    private boolean hasForeignAbsoluteStopAtCenter(Instance instance) {
        for (Instance other : instances.values()) {
            if (other.absolute() && other.isActive() && other.userId() != instance.userId()
                    && other.covers(instance.centerPos())) {
                return true;
            }
        }
        return false;
    }

	private void playResumeSound(Instance instance, boolean force) {
        if (force
                || instance.ticksLeft()
                        == Instance.TIME_RESUME_SOUND_TICKS) {
            if (instance.resumeSoundUserId() < 0 || hasForeignAbsoluteStopAtCenter(instance)) {
                return;
            }
            SuspensibleStop stop = suspensions.get(instance.id());
            if (stop != null && stop.resumeSoundPlayed) {
                return;
            }
            LivingEntity user = getLivingEntityById(instance.userId());
            LivingEntity resumeSoundUser = getLivingEntityById(instance.resumeSoundUserId());
            StandPower power = resumeSoundUser != null ? PowerClass.STAND.get(resumeSoundUser) : null;
            if (user != null && power != null) {
                TimeStopAudioDecision decision =
                        TimeStopBehaviorPolicies.resolveAudio(
                                instance.standTypeId().orElse(null),
                                new TimeStopAudioContext(
                                        TimeStopAudioCue.RESUME_SOUND,
                                        resumeSoundUser,
                                        power,
                                        null,
                                        instance,
                                        false));
                Holder<SoundEvent> resumeSound = switch (decision.kind()) {
                    case PASS -> getTimeResumeSound(power);
                    case SOUND -> decision.sound();
                    case SILENT -> null;
                };
                if (resumeSound != null) {
                    if (stop != null) {
                        stop.resumeSoundPlayed = true;
                    }
                    StandUtil.broadcastSoundWithCondition(
                            level,
                            user.position(),
                            resumeSound,
                            false,
                            power,
                            SoundSource.AMBIENT,
                            5.0F,
                            1.0F,
                            player -> instance.covers(
                                            new ChunkPos(
                                                    player.blockPosition()))
                                    && canPlayerSeeInStoppedTime(player));
                }
            }
        }
    }

    private static Holder<SoundEvent> getTimeResumeSound(StandPower power) {
        return power != null && power.getPowerType() == ModStands.STAR_PLATINUM.get()
                ? ModSoundEvents.STAR_PLATINUM_TIME_RESUME
                : ModSoundEvents.THE_WORLD_TIME_RESUME;
    }

    public void syncInstanceToAll(Instance instance) {
        syncInstanceToAll(instance, mayExtend(instance));
    }

    private void syncInstanceToAll(Instance instance, boolean mayExtend) {
        rememberMayExtend(instance, mayExtend);
        for (var player : level.players()) {
            PacketDistributor.sendToPlayer(player, timeStopInstancePacket(instance, false, mayExtend));
        }
    }

    private void syncAddedInstanceToAll(Instance instance) {
        boolean mayExtend = mayExtend(instance);
        rememberMayExtend(instance, mayExtend);
        for (var player : level.players()) {
            PacketDistributor.sendToPlayer(player, timeStopInstancePacket(instance, true, mayExtend));
            sendPlayerAwareness(player);
        }
    }

    // Only a packet to every player is what the others were told; the stop sent to one player who joins is not.
    private void rememberMayExtend(Instance instance, boolean mayExtend) {
        OvertimeStop overtime = overtimeStops.get(instance.id());
        if (overtime != null) {
            overtime.mayExtendSent = mayExtend;
        }
    }

    public void syncRemovedInstanceToAll(int id) {
        syncRemovedInstanceToAll(id, null);
    }

    private void syncRemovedInstanceToAll(int id, @Nullable SuspensibleStop suspended) {
        for (var player : level.players()) {
            if (suspended == null) {
                syncRemovedInstanceToPlayer(player, id);
            }
            else {
                PacketDistributor.sendToPlayer(player, removedTimeStopInstancePacket(id,
                        SegmentPresentation.SUSPEND_END, suspended.segmentToken));
            }
        }
    }

    private TrTimeStopInstancePacket timeStopInstancePacket(Instance instance, boolean openingVisual, boolean mayExtend) {
        SuspensibleStop stop = suspensions.get(instance.id());
        SegmentPresentation presentation = stop != null && stop.flow.segmentOrdinal() > 1
                ? SegmentPresentation.SWIFT_STEADY : SegmentPresentation.FULL_OPENING;
        return new TrTimeStopInstancePacket(
                instance.id(),
                instance.ticksLeft(),
                instance.totalTicks(),
                instance.centerPos().x,
                instance.centerPos().z,
                instance.chunkRange(),
                instance.userId(),
                instance.visualRoute(),
                instance.standTypeId(),
                instance.selectedSkin(),
                instance.resumeSoundUserId(),
                instance.resumeVoiceLineUserId(),
                instance.ticksManuallySet(),
                instance.forceResumeVoiceLine(),
                instance.staminaCostTick(),
                instance.ticksPassed(),
                instance.refundUnusedStartCost(),
                false,
                openingVisual && presentation == SegmentPresentation.FULL_OPENING,
                presentation,
                getMovementSegmentToken(instance),
                instance.absolute(),
                mayExtend);
    }

    // The server extends the stop of an overtime owner in the tick its time runs out, and the packet that does reaches a client one
    // tick after the countdown the client keeps for the stop has run out: a client is told beforehand that the packet will come, and
    // keeps the picture of the stop for it. It is told so only for a stop that will be extended: the policy forecasts, now, whether
    // its owner can buy the next segment. The owner's means change while the segment runs, so the forecast is asked every tick and
    // the stop is sent again when it changes (syncExtensionForecast); a wrong forecast changes the picture, and never the purchase
    // (resolveOvertime asks payForExtension alone). A forecast that keeps failing is logged once, not every tick.
    private boolean mayExtend(Instance instance) {
        OvertimeStop overtime = overtimeStops.get(instance.id());
        if (overtime == null || instance.ticksManuallySet() || !canOfferOvertime(instance, overtime)) {
            return false;
        }
        try {
            boolean affordable = overtime.policy.canPayForExtension(overtime.owner, instance, overtime.priorExtensions);
            overtime.forecastFailed = false;
            return affordable;
        }
        catch (RuntimeException error) {
            if (!overtime.forecastFailed) {
                JojoMod.getLogger().error("Time-stop overtime forecast for {} failed.", instance.standTypeId().orElse(null), error);
            }
            overtime.forecastFailed = true;
            return false;
        }
    }

    private void syncRemovedInstanceToPlayer(ServerPlayer player, int id) {
        PacketDistributor.sendToPlayer(player, removedTimeStopInstancePacket(id));
    }

    private void clearClientInstancesForPlayer(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, removedTimeStopInstancePacket(-1));
    }

    private static TrTimeStopInstancePacket removedTimeStopInstancePacket(int id) {
        return removedTimeStopInstancePacket(id, SegmentPresentation.FULL_OPENING, 0);
    }

    private static TrTimeStopInstancePacket removedTimeStopInstancePacket(int id, SegmentPresentation presentation, long token) {
        return new TrTimeStopInstancePacket(id, 0, 0, 0, 0, 0, -1, "", Optional.empty(), Optional.empty(), -1, -1,
                false, false, 0, 0, true, true, false, presentation, token);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLevelTick(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level) {
            TimeStopScheduledTickHold.refresh(level, false);
            var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
            if (level.hasData(attachmentType)) {
                TimeStopState state = level.getData(attachmentType);
                state.tickOnLevelTick();
            }
        }
    }

    @ApiStatus.Internal
    public void tickOnLevelTick() {
        if (!suspensions.isEmpty()) {
            tickSuspensions();
        }
        if (!instances.isEmpty()) {
            tickLifecycle();
            for (ServerPlayer player : level.players()) {
                sendPlayerAwareness(player, false);
            }
            lastAwareness.keySet().removeIf(id -> !isPlayerInLevel(id));
        }
        if (instances.isEmpty()) {
            lastAwareness.clear();
        }
        drainRedstoneIfTimeResumed();
    }

    // Every way a stop ends leaves the level here within a tick, ahead of that tick's block ticks and block events.
    private void drainRedstoneIfTimeResumed() {
        redstoneHold.drain();
    }

    /** Legacy hook. The actual queue now owns the delay, priority and order together. */
    @ApiStatus.Internal
    public static void noteScheduledTick(ServerLevel tickLevel, BlockPos pos, Object type, boolean fluid, long triggerTick) {
        TimeStopScheduledTickHold.refreshAt(tickLevel, pos, fluid);
    }

    /** Legacy callback for a tick already collected when a stop began. */
    @ApiStatus.Internal
    public void noteFrozenTickDue(BlockPos pos, Object type, boolean fluid) {
        TimeStopScheduledTickHold.refreshAt(level, pos, fluid);
    }

    boolean hasActiveStop() {
        return instances.values().stream().anyMatch(Instance::isActive);
    }

    /** Whether stopped time keeps this neighbour update from its block until it resumes. */
    @ApiStatus.Internal
    public static boolean holdNeighborUpdate(Level updatedLevel, BlockState receiver, BlockPos pos, Block source, BlockPos sourcePos,
            boolean movedByPiston) {
        if (!(updatedLevel instanceof ServerLevel serverLevel)) {
            return false;
        }
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        if (!serverLevel.hasData(attachmentType) && !TimeFlowFields.hasFields(serverLevel.getServer())) return false;
        ChunkPos chunk = new ChunkPos(pos);
        boolean still = TimeFlowFields.isStill(serverLevel, chunk);
        if (!still && !serverLevel.hasData(attachmentType)) return false;
        TimeStopState state = serverLevel.getData(attachmentType);
        return (still || !state.instances.isEmpty() && state.isTimeStopped(chunk))
                && state.redstoneHold.hold(receiver, pos, source, sourcePos, movedByPiston);
    }

    /** How many entities' data changes wait for a frozen viewer. */
    @ApiStatus.Internal
    public int heldEntityDataCount() {
        return dirtyEntityData.size();
    }

    /** The held neighbour updates' blocks, in the order they will run. */
    @ApiStatus.Internal
    public List<BlockPos> heldNeighborUpdates() {
        return redstoneHold.heldPositions();
    }

    /**
     * No tick follows, and a level's block events are not saved: stops end as when the last player leaves, then what
     * waited for them runs now, so the save holds a world that was told.
     */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        var attachmentType = ModDataAttachmentTypes.TIME_STOP.get();
        for (ServerLevel serverLevel : event.getServer().getAllLevels()) {
            if (serverLevel.hasData(attachmentType)) {
                TimeStopState state = serverLevel.getData(attachmentType);
                if (!state.instances.isEmpty()) {
                    state.reset();
                }
                state.drainRedstoneIfTimeResumed();
                ((ServerLevelBlockEventsInvoker) serverLevel).jojo_ripples$runBlockEvents();
            }
        }
    }

    public static Optional<Instance> getClientInstance(int id) {
        return Optional.ofNullable(CLIENT_INSTANCES.get(id));
    }

    public static ClientSegment getClientSegment(int id) {
        return CLIENT_SEGMENTS.getOrDefault(id, ClientSegment.LEGACY);
    }

    public static Optional<Instance> getClientDisplayInstance(ChunkPos localPlayerChunk) {
        Instance selected = null;
        for (Instance instance : CLIENT_INSTANCES.values()) {
            if (!instance.isActive() || !instance.covers(localPlayerChunk)) {
                continue;
            }
            if (selected == null || instance.ticksLeft() > selected.ticksLeft()) {
                selected = instance;
            }
        }
        return Optional.ofNullable(selected);
    }

    public static void putClientInstance(Instance instance) {
        putClientInstance(instance, ClientSegment.LEGACY);
    }

    public static void bindClientPhysicsLevel(@Nullable Level level) {
        if (clientPhysicsLevel != level) {
            clearClientInstances();
            CLIENT_MOVEMENT_GRANTS.clear();
            CLIENT_TARGET_RELEASES.clear();
            clientPhysicsLevel = level;
        }
    }

    public static void putClientInstance(Level level, Instance instance) {
        putClientInstance(level, instance, ClientSegment.LEGACY);
    }

    public static void putClientInstance(Level level, Instance instance, ClientSegment segment) {
        bindClientPhysicsLevel(level);
        if (instance.isActive()) {
            CLIENT_PHYSICS_INSTANCES.put(instance.id(), instance);
        }
        else {
            CLIENT_PHYSICS_INSTANCES.remove(instance.id());
        }
        putClientInstance(instance, segment);
    }

    public static boolean isClientPhysicsCovered(Level level, ChunkPos chunk) {
        return clientPhysicsLevel == level
                && CLIENT_PHYSICS_INSTANCES.values().stream().anyMatch(instance -> instance.covers(chunk));
    }

    public static Optional<Instance> getClientPhysicsInstance(Level level, int id) {
        return clientPhysicsLevel == level ? Optional.ofNullable(CLIENT_PHYSICS_INSTANCES.get(id)) : Optional.empty();
    }

    public static void putClientMovementGrant(Level level, int id, @Nullable List<Long> foreignSegments) {
        bindClientPhysicsLevel(level);
        if (foreignSegments != null) {
            CLIENT_MOVEMENT_GRANTS.put(id, List.copyOf(foreignSegments));
        }
        else {
            CLIENT_MOVEMENT_GRANTS.remove(id);
        }
    }

    public static void putClientTargetReleases(Level level, int id, Set<Long> releasedSegments) {
        bindClientPhysicsLevel(level);
        if (releasedSegments.isEmpty()) {
            CLIENT_TARGET_RELEASES.remove(id);
        }
        else {
            CLIENT_TARGET_RELEASES.put(id, Set.copyOf(releasedSegments));
        }
    }

    public static void putClientInstance(Instance instance, ClientSegment segment) {
        CLIENT_EXTENSION_WAITS.remove(instance.id());
        Instance previous = CLIENT_INSTANCES.get(instance.id());
        if (previous != null && previous.isActive() && instance.isActive() && instance.ticksPassed() <= 0
                && getClientSegment(instance.id()).sameSegment(segment)) {
            instance = new Instance(
                    instance.id(),
                    instance.ticksLeft(),
                    instance.totalTicks(),
                    instance.centerPos(),
                    instance.chunkRange(),
                    instance.userId(),
                    instance.visualRoute(),
                    instance.standTypeId(),
                    instance.selectedSkin(),
                    instance.resumeSoundUserId(),
                    instance.resumeVoiceLineUserId(),
                    instance.ticksManuallySet(),
                    instance.forceResumeVoiceLine(),
                    instance.staminaCostTick(),
                    previous.ticksPassed(),
                    instance.refundUnusedStartCost(),
                    instance.absolute());
        }
        CLIENT_INSTANCES.put(instance.id(), instance);
        ClientSegment replaced = CLIENT_SEGMENTS.put(instance.id(), segment);
        if (replaced != null && replaced.segmentToken() != segment.segmentToken()) {
            expireClientTargetReleases(replaced);
        }
    }

    public static void removeClientInstance(int id) {
        CLIENT_EXTENSION_WAITS.remove(id);
        CLIENT_INSTANCES.remove(id);
        CLIENT_PHYSICS_INSTANCES.remove(id);
        ClientSegment removed = CLIENT_SEGMENTS.remove(id);
        if (removed != null) {
            expireClientTargetReleases(removed);
        }
    }

    private static void expireClientTargetReleases(ClientSegment segment) {
        long token = segment.segmentToken();
        CLIENT_TARGET_RELEASES.replaceAll((id, released) -> {
            if (!released.contains(token)) {
                return released;
            }
            Set<Long> remaining = new HashSet<>(released);
            remaining.remove(token);
            return Set.copyOf(remaining);
        });
        CLIENT_TARGET_RELEASES.values().removeIf(Set::isEmpty);
    }

    public static void tickClientInstances() {
        var iter = CLIENT_INSTANCES.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Instance ticked = entry.getValue().tickDown();
            if (ticked.isActive()) {
                entry.setValue(ticked);
            }
            else if (!waitsForExtension(entry.getKey())) {
                iter.remove();
            }
        }
    }

    // A stop of an overtime owner is extended in the tick its time runs out, and the packet that says so comes to a client one
    // tick after its own countdown has: the stop is kept as it was until that packet, or the one that ends it, comes.
    private static boolean waitsForExtension(int id) {
        if (!getClientSegment(id).mayExtend()) {
            return false;
        }
        if (CLIENT_EXTENSION_WAITS.merge(id, 1, Integer::sum) <= EXTENSION_WAIT_LIMIT_TICKS) {
            return true;
        }
        CLIENT_EXTENSION_WAITS.remove(id);
        return false;
    }

    public static void clearClientInstances() {
        CLIENT_INSTANCES.clear();
        CLIENT_PHYSICS_INSTANCES.clear();
        CLIENT_SEGMENTS.clear();
        CLIENT_EXTENSION_WAITS.clear();
    }

    public ServerLevel level() {
        return level;
    }

    private void applyInterruptedFreezeState(Entity entity) {
        entity.fallDistance = 0;
        if (entity instanceof LivingEntity living && living.invulnerableTime > 0) {
            living.invulnerableTime--;
        }
    }

    private void applyFrozenPosition(Entity entity) {
        FrozenEntityState state = frozenEntities.get(entity.getId());
        if (state != null) {
            entity.setPos(state.position());
        }
    }

    private boolean isFreezable(Entity entity) {
        return !entity.isRemoved()
                && (!(entity instanceof LivingEntity living && living.hasEffect(ModStatusEffects.TIME_STOP))
                    || Boolean.FALSE.equals(absoluteServerMovement(entity)));
    }

    public static void captureMovementGrant(LivingEntity user) {
        if (user.level() instanceof ServerLevel level && !EntitySimulations.isSimulated(user)) {
            MobEffectInstance effect = user.getEffect(ModStatusEffects.TIME_STOP);
            if (effect == null) {
                return;
            }
            TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            List<Long> covered = state.instances.values().stream()
                    .filter(Instance::isActive).filter(stop -> stop.covers(user.chunkPosition()))
                    .map(state::getMovementSegmentToken).toList();
            state.updateMovementGrant(user, new MovementGrant(effect, covered));
        }
    }

    public static void revokeMovementGrant(LivingEntity user) {
        if (user.level() instanceof ServerLevel level && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            state.updateMovementGrant(user, null);
        }
    }

    public static void revokeInvalidMovementGrant(LivingEntity user) {
        if (user.level() instanceof ServerLevel level && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            if (state.authorizedSegments(user) == null) {
                state.updateMovementGrant(user, null);
            }
        }
    }

    private void updateMovementGrant(LivingEntity user, @Nullable MovementGrant grant) {
        if (grant != null) {
            movementGrants.put(user, grant);
        }
        else if (movementGrants.remove(user) == null) {
            return;
        }
        broadcastMovementGrants(user);
    }

    private void broadcastMovementGrants(LivingEntity user) {
        if (user.level() == level && !user.isRemoved()) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(user,
                    movementGrantPacket(user));
        }
    }

    private boolean restoreOwnedMovementGrant(ServerPlayer player) {
        if (player.level() != level || authorizedSegments(player) != null) {
            return false;
        }
        MobEffectInstance effect = player.getEffect(ModStatusEffects.TIME_STOP);
        if (effect != null && instances.values().stream().anyMatch(
                instance -> instance.isActive() && instance.userId() == player.getId())) {
            // The surviving cast proves ownership here. It does not renew foreign grants.
            updateMovementGrant(player, new MovementGrant(effect, List.of()));
            return true;
        }
        return false;
    }

    public void syncMovementGrant(ServerPlayer viewer, LivingEntity user) {
        if (authorizedSegments(user) != null || targetReleases.containsKey(user)) {
            PacketDistributor.sendToPlayer(viewer, movementGrantPacket(user));
        }
    }

    private TrTimeStopMovementGrantPacket movementGrantPacket(LivingEntity user) {
        return new TrTimeStopMovementGrantPacket(user.getId(), level.dimension().location(),
                authorizedSegments(user), targetReleases.getOrDefault(user, Set.of()));
    }

    private void endMovementSegment(int id) {
        Long segment = movementSegments.remove(id);
        if (segment != null) {
            targetReleases.values().removeIf(released -> {
                released.remove(segment);
                return released.isEmpty();
            });
        }
    }

    private @Nullable List<Long> authorizedSegments(LivingEntity user) {
        MovementGrant grant = movementGrants.get(user);
        return grant != null && grant.effect() == user.getEffect(ModStatusEffects.TIME_STOP) ? grant.segmentTokens() : null;
    }

    @SubscribeEvent
    public static void onMovementGrantEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity user
                && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            state.movementGrants.remove(user);
            state.targetReleases.remove(user);
            state.endAbsoluteStopForDepartingOwner(user);
        }
        else if (event.getLevel() == clientPhysicsLevel) {
            CLIENT_MOVEMENT_GRANTS.remove(event.getEntity().getId());
            CLIENT_TARGET_RELEASES.remove(event.getEntity().getId());
        }
    }

    public static @Nullable Instance getMovementStop(LivingEntity user) {
        ChunkPos chunk = user.chunkPosition();
        return user.level().isClientSide() ? getClientMovementStop(user, chunk) : getServerMovementStop(user, chunk);
    }

    static @Nullable Instance getServerMovementStop(LivingEntity user, ChunkPos requiredChunk) {
        if (!canUseMovementGrant(user) || !(user.level() instanceof ServerLevel level)
                || !level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            return null;
        }
        TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        if (Boolean.FALSE.equals(absoluteMovement(user, requiredChunk, state.instances.values()))) {
            return null;
        }
        List<Long> allowed = state.authorizedSegments(user);
        return allowed == null ? null : selectGrantedStop(user, requiredChunk, state.instances.values(), allowed,
                state::getMovementSegmentToken);
    }

    static @Nullable Instance getClientMovementStop(LivingEntity user, ChunkPos requiredChunk) {
        if (!canUseMovementGrant(user) || user.level() != clientPhysicsLevel) {
            return null;
        }
        if (Boolean.FALSE.equals(absoluteMovement(user, requiredChunk, CLIENT_PHYSICS_INSTANCES.values()))) {
            return null;
        }
        List<Long> allowed = CLIENT_MOVEMENT_GRANTS.get(user.getId());
        return allowed == null ? null : selectGrantedStop(user, requiredChunk, CLIENT_PHYSICS_INSTANCES.values(), allowed,
                instance -> getClientSegment(instance.id()).segmentToken());
    }

    private static boolean canUseMovementGrant(LivingEntity user) {
        return user.isAlive() && !(user instanceof Player player && gameModeIgnoresTimeStop(player));
    }

    private static @Nullable Instance selectGrantedStop(LivingEntity user, ChunkPos requiredChunk, Collection<Instance> active,
            List<Long> allowed, ToLongFunction<Instance> token) {
        Predicate<Instance> ownedByUser = instance -> instance.userId() == user.getId();
        Instance own = selectMovementStop(user, active, ownedByUser);
        if (own != null) {
            return own.covers(requiredChunk) ? own
                    : selectMovementStop(user, active, instance -> ownedByUser.test(instance) && instance.covers(requiredChunk));
        }
        if (allowed.isEmpty() || !hasTimeStopAbility(user)) {
            return null;
        }
        // Filter joint coverage before ranking remaining time. The client has snapshots, not the server's clock.
        return selectMovementStop(user, active, instance -> instance.covers(requiredChunk) && allowed.contains(token.applyAsLong(instance)));
    }

    public static boolean hasTimeStopMovement(Entity entity) {
        return entity instanceof LivingEntity living && getMovementStop(living) != null;
    }

    public static @Nullable Instance getOwnMovementStop(LivingEntity user) {
        Collection<Instance> active;
        if (user.level() == clientPhysicsLevel && user.level().isClientSide()) {
            active = CLIENT_PHYSICS_INSTANCES.values();
        }
        else if (user.level() instanceof ServerLevel level && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            active = level.getData(ModDataAttachmentTypes.TIME_STOP.get()).instances.values();
        }
        else {
            return null;
        }
        if (Boolean.FALSE.equals(absoluteMovement(user, user.chunkPosition(), active))) {
            return null;
        }
        return selectMovementStop(user, active, instance -> instance.userId() == user.getId());
    }

    private static @Nullable Instance selectMovementStop(LivingEntity user, Collection<Instance> active, Predicate<Instance> allowed) {
        ChunkPos chunk = user.chunkPosition();
        return active.stream().filter(Instance::isActive).filter(instance -> instance.covers(chunk)).filter(allowed)
                .max(Comparator.comparingInt(Instance::ticksLeft).thenComparingInt(Instance::id)).orElse(null);
    }

    private record MovementGrant(MobEffectInstance effect, List<Long> segmentTokens) {}

    public long getMovementSegmentToken(Instance instance) {
        return movementSegments.getOrDefault(instance.id(), 0L);
    }

    public static boolean canPlayerSeeInStoppedTime(ServerPlayer player) {
        return canPlayerSeeInStoppedTime(player, canPlayerMoveInStoppedTime(player));
    }

    private static boolean canPlayerSeeInStoppedTime(ServerPlayer player, boolean canMove) {
        return canMove
                || hasTimeStopAbility(player)
                || TimeStopAwarenessProviders.resolve(player).canSee()
                || TimeStopStands.isControlledAndMoving(player);
    }

    private static boolean canPlayerMoveInStoppedTime(ServerPlayer player) {
        return player.hasEffect(ModStatusEffects.TIME_STOP)
                || gameModeIgnoresTimeStop(player)
                || isServerOwner(player)
                || TimeStopAwarenessProviders.resolve(player).canMove();
    }

    private static volatile Predicate<ServerPlayer> serverOwner = player -> player.server.isSingleplayerOwner(player.getGameProfile());

    private static boolean isServerOwner(ServerPlayer player) {
        return serverOwner.test(player);
    }

    /** For game tests, whose server has no owner: who owns it, until the returned action puts the real check back. */
    static Runnable overrideServerOwnerForGameTest(Predicate<ServerPlayer> owner) {
        Predicate<ServerPlayer> previous = serverOwner;
        serverOwner = owner;
        return () -> serverOwner = previous;
    }

    public static boolean gameModeIgnoresTimeStop(Player player) {
        return JojoModUtil.getActualGameModeWhilePossessing(player)
                .map(gameMode -> gameMode == GameType.CREATIVE || gameMode == GameType.SPECTATOR)
                .orElseGet(() -> player.isCreative() || player.isSpectator());
    }

    private boolean canEntityMoveInStoppedTime(Entity entity) {
        if (!isTimeStopped(entity)) {
            return true;
        }
        return canMoveUnderOrdinaryStop(entity);
    }

    private boolean canMoveUnderOrdinaryStop(Entity entity) {
        if (TimeStopEntityMovementAuthorizers.canMoveInStoppedTime(entity)
                || TimeStopVehicles.canMoveOnServer(this, entity)) {
            return true;
        }
        if (entity instanceof KnifeEntity knife) {
            return knife.canMoveInStoppedTime();
        }
        if (entity instanceof OwnerBoundProjectileEntity ownerBound) {
            if (ownerBound.canTickInStoppedTime()) {
                return true;
            }
            LivingEntity owner = ownerBound.getOwner();
            return owner != null && canEntityMoveInStoppedTime(owner);
        }
        if (entity instanceof StandEntity stand && stand.getUser() != null) {
            return canEntityMoveInStoppedTime(stand.getUser());
        }
        if (entity instanceof SoulEntity soul && soul.getOriginEntity() != null) {
            return canEntityMoveInStoppedTime(soul.getOriginEntity());
        }
        if (entity instanceof ServerPlayer player) {
            return canPlayerMoveInStoppedTime(player);
        }
        if (JojoModConfig.getCommonConfigInstance(entity.level().isClientSide()).endermenBeyondTimeSpace.get()
                && ModInteractionUtil.isEntityEnderman(entity)) {
            return true;
        }
        return entity instanceof LivingEntity living && living.hasEffect(ModStatusEffects.TIME_STOP);
    }

    private static boolean hasTimeStopAbility(LivingEntity entity) {
        StandPower standPower = PowerClass.STAND.get(entity);
        if (standPower == null || !standPower.hasPower()) {
            return false;
        }
        return standPower.getMoveset().abilities.values().stream()
                .anyMatch(ability -> ability.canUserSeeInStoppedTime(entity, standPower)
                        && ability.isAbilityUnlocked(standPower));
    }

    public record Awareness(boolean canSee, boolean canMove) {
        public static final Awareness FREE = new Awareness(true, true);
    }

    private record FrozenEntityState(Vec3 position, float fallDistance, @Nullable Boolean wasNoAi) {}

    private record PendingRemoval(
            Instance instance, RemovalReason reason) {}

    private record TimeStopSettlement(
            StandPower power,
            Instance instance,
            int effectiveTicksPassed,
            int trainingTicks,
            @Nullable Ability timeStop,
            @Nullable StartCharge startCharge) {}

    private record StartCharge(float charged, float unrefundable, int durationTicks) {}

    private record PendingOvertime(Instance previous, Instance expiring, OvertimeStop overtime) {}

    private record ForecastCheck(Instance instance, OvertimeStop overtime, boolean resend) {}

    private static final class OvertimeStop {
        final LivingEntity owner;
        final TimeStopOvertimePolicy policy;
        int priorExtensions;
        // The first purchase records the ordinary ticks across all segments of this activation.
        int trainingTickLimit = Integer.MAX_VALUE;
        // What every player was last told of whether the stop may be extended, and whether the forecast of it is failing now.
        boolean mayExtendSent;
        boolean forecastFailed;

        private OvertimeStop(LivingEntity owner, TimeStopOvertimePolicy policy) {
            this.owner = owner;
            this.policy = policy;
        }
    }

    public enum SegmentPresentation { FULL_OPENING, SWIFT_STEADY, SUSPEND_END }

    /** What a client knows of the segment it shows; mayExtend: the server may extend the stop when its time runs out. */
    public record ClientSegment(SegmentPresentation presentation, long segmentToken, boolean mayExtend) {
        private static final ClientSegment LEGACY = new ClientSegment(SegmentPresentation.FULL_OPENING, 0);

        public ClientSegment(SegmentPresentation presentation, long segmentToken) {
            this(presentation, segmentToken, false);
        }

        boolean sameSegment(ClientSegment other) {
            return presentation == other.presentation && segmentToken == other.segmentToken;
        }
    }

    private static final class SuspensibleStop {
        final ServerPlayer owner;
        final StandType standType;
        StandPower power;
        TimeStopAbility ability;
        final Instance original;
        final TemporalSuspension flow;
        @Nullable final StartCharge startCharge;
        Instance lastSegment;
        long lastStartedAt;
        Phase publishedPhase;
        boolean holdPaused;
        long segmentToken = SEGMENT_TOKENS.incrementAndGet();
        boolean resumeSoundPlayed;

        private SuspensibleStop(ServerPlayer owner, TimeStopAbility ability, Instance original,
                TemporalSuspension flow, @Nullable StartCharge startCharge, long startedAt) {
            this.owner = owner;
            this.power = PowerClass.STAND.get(owner);
            this.standType = power.getPowerType();
            this.ability = ability;
            this.original = original;
            this.flow = flow;
            this.startCharge = startCharge;
            this.lastSegment = original;
            this.lastStartedAt = startedAt;
        }

        /**
         * Data loaded onto the owner in place, by a rewind to a point at which this stop ran already, bring the same Stand as a
         * new object: the owner's keys ask that one, and what the stop is paid and waited for at its end is that one's.
         */
        boolean followPower() {
            StandPower now = PowerClass.STAND.get(owner);
            if (now != null && now != power && now.getPowerType() == standType
                    && now.getMoveset().getAbility(ability.name()) instanceof TimeStopAbility same) {
                power = now;
                ability = same;
                return true;
            }
            return false;
        }
    }

    @Nullable
    private SuspensibleStop suspensionOf(LivingEntity user) {
        SuspensibleStop stop = suspensions.get(user.getId());
        if (stop == null || stop.owner != user) {
            return null;
        }
        // The data can hold the effect of the segment that has been broken off since.
        if (stop.followPower() && stop.flow.phase(level.getGameTime()) == Phase.SUSPENDED
                && !instances.containsKey(user.getId())) {
            user.removeEffect(ModStatusEffects.TIME_STOP);
        }
        return stop;
    }

    public static record Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin, int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine, float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost, boolean absolute) {
        public static final int TIME_RESUME_SOUND_TICKS = 10;
        public static final int TIME_RESUME_VOICELINE_TICKS = 30;
        public static final int TIME_RESUME_FIRST_CLICK_TICKS = TIME_RESUME_SOUND_TICKS + 1;

        public Instance {
            standTypeId = standTypeId != null ? standTypeId : Optional.empty();
            selectedSkin = selectedSkin != null ? selectedSkin : Optional.empty();
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange,
                int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin,
                int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine,
                float staminaCostTick, int ticksPassed, boolean refundUnusedStartCost) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin,
                    resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine,
                    staminaCostTick, ticksPassed, refundUnusedStartCost, false);
        }

        public Instance withAbsolute(boolean absolute) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId,
                    selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet,
                    forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute, Optional<ResourceLocation> standTypeId, Optional<ResourceLocation> selectedSkin, int resumeSoundUserId, int resumeVoiceLineUserId, boolean ticksManuallySet, boolean forceResumeVoiceLine, float staminaCostTick, int ticksPassed) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, true);
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, Optional.empty(), Optional.empty(), userId, userId, false, false, 0, 0);
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute, float staminaCostTick) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, Optional.empty(), Optional.empty(), userId, userId, false, false, staminaCostTick, 0);
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute, int resumeSoundUserId, float staminaCostTick) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, Optional.empty(), Optional.empty(), resumeSoundUserId, userId, false, false, staminaCostTick, 0);
        }

        public Instance(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, int userId, String visualRoute, int resumeSoundUserId, int resumeVoiceLineUserId, float staminaCostTick) {
            this(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, Optional.empty(), Optional.empty(), resumeSoundUserId, resumeVoiceLineUserId, false, false, staminaCostTick, 0);
        }

        public static Instance of(int id, int ticksLeft, int totalTicks, ChunkPos centerPos, int chunkRange, @Nullable LivingEntity user, String visualRoute) {
            Instance instance = new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, user == null ? -1 : user.getId(), visualRoute);
            return user != null ? instance.withStandSkin(StandPower.get(user)) : instance;
        }

        public boolean covers(ChunkPos chunkPos) {
            if (chunkRange <= 0) {
                return true;
            }
            return Math.abs(chunkPos.x - centerPos.x) < chunkRange
                    && Math.abs(chunkPos.z - centerPos.z) < chunkRange;
        }

        public boolean isActive() {
            return ticksLeft > 0;
        }

        public boolean isStartupSettling() {
            return ticksPassed < 0;
        }

        public Instance withTicksLeft(int ticksLeft, boolean ticksManuallySet) {
            return withTicksLeft(ticksLeft, ticksManuallySet, false);
        }

        public Instance withTicksLeft(int ticksLeft, boolean ticksManuallySet, boolean forceResumeVoiceLine) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, this.ticksManuallySet || ticksManuallySet, this.forceResumeVoiceLine || forceResumeVoiceLine, staminaCostTick, Math.max(ticksPassed, 0), refundUnusedStartCost, absolute);
        }

        public Instance withTiming(int ticksLeft, int totalTicks) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withArea(ChunkPos centerPos, int chunkRange) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withVisualRoute(String visualRoute) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withStaminaCostTick(float staminaCostTick) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withResumeSoundUserId(int resumeSoundUserId) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withResumeSoundAndVoiceLineUserIds(int resumeSoundUserId, int resumeVoiceLineUserId) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withForceResumeVoiceLine(boolean forceResumeVoiceLine) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withRefundUnusedStartCost(boolean refundUnusedStartCost) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance withStartupDelay(int startupDelayTicks) {
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, -Math.max(startupDelayTicks, 0), refundUnusedStartCost, absolute);
        }

        public Instance withStandSkin(@Nullable StandPower power) {
            if (power == null || !power.hasPower()) {
                return this;
            }
            return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute,
                    power.getStandInstance().map(stand -> stand.getStandId()),
                    power.getSelectedSkin(),
                    resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed, refundUnusedStartCost, absolute);
        }

        public Instance tickDown() {
            if (ticksPassed < 0) {
                return new Instance(id, ticksLeft, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed + 1, refundUnusedStartCost, absolute);
            }
            return new Instance(id, ticksLeft - 1, totalTicks, centerPos, chunkRange, userId, visualRoute, standTypeId, selectedSkin, resumeSoundUserId, resumeVoiceLineUserId, ticksManuallySet, forceResumeVoiceLine, staminaCostTick, ticksPassed + 1, refundUnusedStartCost, absolute);
        }
    }
}
