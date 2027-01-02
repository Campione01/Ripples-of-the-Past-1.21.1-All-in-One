package rotp.addons.kingcrimson.state;

import java.util.UUID;
import java.util.List;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.temporal.TemporalSuspension;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.time.event.TimeEraseRunningEvent;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.api.time.event.TimeEraseStartEvent.StartResult;
import rotp.core.api.world.StandingPlaces;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.ActionInputBuffer;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.time.TimeFlowPlayerActions;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.network.TimeEraseTransitionPayload;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.Mode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class KingCrimsonTemporalStateService {
    private static final Logger LOGGER = LogUtils.getLogger();
    // An erase that ends inside the game's own walk over its user's effects (removeAllEffects, removeEffectsCuredBy,
    // the expiry in tickEffects) may not change them there: the walk's iterator would throw. His own effect changes
    // wait for the end of the server tick, on his state; all else of the end happens at once.
    private static boolean insideEffectWalk;

    private KingCrimsonTemporalStateService() {}

    // Owner 2026-11-11: "兩個紅王持有者的時間刪除互相獨立". Whether somebody else erases is never asked: the answer
    // would tell this holder that he is inside another's erase.
    public static boolean canStartTimeErase(
            ServerPlayer player) {
        return canStartTemporalAction(player) && KingCrimsonAddon.temporalState(player).suspension() == null;
    }

    public static boolean canStartPassiveErase(ServerPlayer player) {
        return canStartTemporalAction(player);
    }

    public static boolean canStartTimeSkip(
            ServerPlayer player) {
        return canStartTemporalAction(player);
    }

    public static boolean beginTimeErase(
            ServerPlayer player) {
        return beginTimeErase(player, EraseKind.ACTIVE);
    }

    public static boolean beginTimeErase(
            ServerPlayer player, EraseKind kind) {
        return beginTimeErase(player, kind, Integer.MAX_VALUE, false);
    }

    public static boolean beginChargedTimeErase(ServerPlayer player, int lengthTicks, boolean fullCharge) {
        return beginTimeErase(player, EraseKind.ACTIVE, lengthTicks, fullCharge);
    }

    private static boolean beginTimeErase(ServerPlayer player, EraseKind kind, int requestedLength, boolean fullCharge) {
        changeEffectsAfterTheWalk(player);
        if (kind.isPassive() ? !canStartPassiveErase(player) : !canStartTimeErase(player)) {
            return false;
        }
        // Owner 2026-11-07: the length is read once, here; a setting or a Resolve level that changes during the
        // erase counts from the next one.
        int lengthTicks = Math.min(requestedLength, eraseLengthTicks(player, kind));
        if (lengthTicks <= 0) {
            return false;
        }
        // A2-EVENTS, owner Q4: an answering ability (Gold Experience Requiem) returns the erase to zero.
        if (requestEraseStart(player, lengthTicks, false) != StartResult.ALLOWED) {
            returnEraseToZero(player, kind);
            return false;
        }

        KingCrimsonEraseSuspension suspension = null;
        if (fullCharge) {
            TemporalSuspension.Settings settings = KingCrimsonConfig.timeEraseSuspensionSettings();
            if (settings.maxSuspensions() > 0) {
                StandPower power = StandPower.get(player);
                Ability ability = power != null ? power.getAbility(KingCrimsonTimeEraseAbility.NAME) : null;
                if (ability != null) {
                    suspension = new KingCrimsonEraseSuspension(settings, player, power, ability, lengthTicks);
                }
            }
        }
        return beginEraseSegment(player, kind, lengthTicks, suspension, false);
    }

    private static StartResult requestEraseStart(ServerPlayer player, int lengthTicks, boolean swift) {
        return TimeEraseStartEvent.postForResult(player, (int) Math.ceil(lengthTicks / worldTimePerTick(player)),
                TimeEraseStartEvent.Kind.ERASE, swift);
    }

    private static boolean beginEraseSegment(ServerPlayer player, EraseKind kind, int lengthTicks,
            @Nullable KingCrimsonEraseSuspension suspension, boolean swift) {
        long startedAt = player.level().getGameTime();
        long expiresAt = startedAt + lengthTicks;
        MobEffectInstance previous =
                player.getEffect(MobEffects.INVISIBILITY);
        MobEffectInstance previousFullInvisibility =
                player.getEffect(
                        ModStatusEffects.FULL_INVISIBILITY);
        StandEntity hiddenStand = summonedStand(player);
        MobEffectInstance previousStandInvisibility =
                hiddenStand != null
                        ? hiddenStand.getEffect(
                                MobEffects.INVISIBILITY)
                        : null;
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        if (!state.beginTimeErase(
                startedAt,
                expiresAt,
                previous,
                previousFullInvisibility,
                hiddenStand != null
                        ? hiddenStand.getUUID()
                        : null,
                previousStandInvisibility,
                kind)) {
            return false;
        }
        state.noteStartPlace(player.position(), player.level().dimension().location());
        KingCrimsonEraseWard.mark(player);
        if (hiddenStand != null) {
            KingCrimsonEraseWard.mark(hiddenStand);
        }
        if (suspension != null) {
            if (swift) {
                if (!suspension.temporal.resume(KingCrimsonEraseSuspension.clock(player))) {
                    state.clearNativeState();
                    return false;
                }
                state.markSwiftErase(suspension.worldTimeCarry);
                suspension.segmentStartedAt = startedAt;
            } else {
                state.setSuspension(suspension);
            }
        }
        // A successful erase closes the user's prediction, including the reflex and last-chance routes.
        EpitaphPredictions.onUserEraseBegan(player);

        player.removeEffect(MobEffects.INVISIBILITY);
        player.removeEffect(ModStatusEffects.FULL_INVISIBILITY);
        if (hiddenStand != null) {
            hiddenStand.removeEffect(MobEffects.INVISIBILITY);
        }
        if (kind.isPassive()) {
            clearHarmfulEffects(player);
        } else {
            suspendHarmfulEffects(player, state);
        }
        // Nothing is stored up: what burned or froze him before the erase is not waiting at its end.
        player.clearFire();
        player.setTicksFrozen(0);
        addEraseEffects(
                player,
                hiddenStand,
                lengthTicks + 2);
        if (!swift) {
            player.connection.send(new ClientboundSoundEntityPacket(
                    KingCrimsonAddon.TIME_ERASE_START, SoundSource.PLAYERS, player, 1.0F, 1.0F, player.getRandom().nextLong()));
        }
        KingCrimsonAddon.syncTemporalState(player);
        if (!swift) {
            PacketDistributor.sendToPlayer(player, TimeEraseTransitionPayload.INSTANCE);
        }
        state.markLive();
        state.setShiftSession(KingCrimsonTimeEraseShiftService.begin(player));
        KingCrimsonTimeEraseProjectionService.begin(player);
        if (suspension != null) {
            suspension.sync(player, state, false);
        }
        state.setWorldEffectId(UUID.randomUUID());
        return true;
    }

    /**
     * Owner 2026-11-07: "時刪狀態下玩家不能受到任何傷害或負面buff影響，但所有buff自身持續時間也要正常流逝". A harmful effect he
     * carries is taken off for the erase, so it neither acts nor shows; the state counts its time on. An effect
     * another mod will not let go of stays and acts.
     */
    private static void suspendHarmfulEffects(
            ServerPlayer player, KingCrimsonTemporalState state) {
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
                continue;
            }
            MobEffectInstance kept = new MobEffectInstance(effect);
            if (player.removeEffect(effect.getEffect())) {
                state.suspendEffect(kept);
            }
        }
    }

    /**
     * Owner 2026-12-06: "兩次時刪觸發時都相當於攻擊未命中，因此對應的debuff等也不會附著在緋紅之王玩家身上，緋紅之王玩家自身原有debuff也自動清除".
     * The passive's two erases take the harmful effects he carries off for good: unlike the key's erase they hold
     * nothing back for their end. An effect another mod will not let go of stays and acts.
     */
    private static void clearHarmfulEffects(ServerPlayer player) {
        for (MobEffectInstance effect : List.copyOf(player.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                player.removeEffect(effect.getEffect());
            }
        }
    }

    /**
     * The length of an erase that starts now, in the world's ticks: the user's own longest (the setting's share for
     * his Resolve level), which the passive's two erases never exceed.
     */
    static int eraseLengthTicks(ServerPlayer player, EraseKind kind) {
        StandPower power = StandPower.get(player);
        int longest = KingCrimsonConfig.timeEraseMaxTicks(
                power != null ? power.getResolveLevel() : 0);
        return switch (kind) {
            case ACTIVE -> longest;
            case REFLEX -> Math.min(KingCrimsonConfig.reflexEraseTicks(), longest);
            case LAST_CHANCE -> Math.min(KingCrimsonConfig.lastChanceEraseTicks(), longest);
        };
    }

    private static void addEraseEffects(
            ServerPlayer player,
            @Nullable StandEntity hiddenStand,
            int effectTicks) {
        player.addEffect(new MobEffectInstance(
                MobEffects.INVISIBILITY,
                effectTicks,
                0,
                false,
                false,
                false));
        player.addEffect(new MobEffectInstance(
                ModStatusEffects.FULL_INVISIBILITY,
                effectTicks,
                999999,
                false,
                false,
                false));
        player.addEffect(new MobEffectInstance(
                KingCrimsonAddon.TIME_ERASE,
                effectTicks,
                0,
                false,
                false,
                true));
        if (hiddenStand != null) {
            hiddenStand.addEffect(new MobEffectInstance(
                    MobEffects.INVISIBILITY,
                    effectTicks,
                    0,
                    false,
                    false,
                    false));
        }
    }

    /**
     * Owner 2026-11-05: an erase lasts in the world's time, not in its user's own, so it shrinks as the world
     * accelerates. This is how much of the world's time passes in one server tick for this eraser: the level's rate m
     * times his own. Made in Heaven's mode A holds him at 1/m and the world runs in plain ticks; mode B leaves him at 1
     * and the world runs m times faster. Never below 1: a slowdown of his own does not stretch the erase.
     */
    static float worldTimePerTick(LivingEntity eraser) {
        float rate = LevelTimeRates.rate(LevelTimeRates.Channel.TIME, eraser.level())
                * ownTimeRate(eraser);
        return rate > 1.0F
                ? Math.min(rate, EntityTimeRates.MAX_RATE)
                : 1.0F;
    }

    /**
     * KC-MIH (A2-COMBINE): how fast a being's own time runs, the slowest rate any ability holds it to (Made in
     * Heaven's mode A: 1/m), never faster than the world's here; 1 with no provider.
     */
    static float ownTimeRate(Entity entity) {
        float rate = EntityTimeRates.rate(
                EntityTimeRates.Channel.BEING, entity);
        return rate > 0.0F && rate < 1.0F
                ? Math.max(rate, 1.0F / EntityTimeRates.MAX_RATE)
                : 1.0F;
    }

    public static boolean beginTimeSkip(
            ServerPlayer player) {
        if (!canStartTimeSkip(player)) {
            return false;
        }

        Vec3 destination = findTimeSkipDestination(player);
        SoundEvent sound = chooseTimeSkipSound(
                player.getRandom());
        return beginTimeSkip(
                player,
                destination,
                // 1.16 KCConfig timeSkipDuration
                KingCrimsonConfig.timeSkipDurationTicks(),
                sound);
    }

    private static boolean beginTimeSkip(
            ServerPlayer player,
            Vec3 destination,
            int impliedTicks,
            SoundEvent sound) {
        List<Mob> nearbyMobs = collectTimeSkipMobs(player);
        long startedAt = player.level().getGameTime();
        long expiresAt = startedAt
                + KingCrimsonPhase5Spec
                        .TIME_SKIP_INVULNERABLE_TICKS;
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        if (!state.beginTimeSkip(startedAt, expiresAt)) {
            return false;
        }

        makeNearbyMobsLoseTarget(player, destination);
        player.teleportTo(
                destination.x,
                destination.y,
                destination.z);
        // a skip into stopped time freezes the user where he lands (A2-REPIN)
        TimeStopState.repinOrReleaseOnServer(player);
        advanceImpliedTickCounters(player, impliedTicks);
        advanceImpliedMobTicks(nearbyMobs, impliedTicks);
        player.level().playSound(
                null,
                player.getX(),
                player.getY(),
                player.getZ(),
                sound,
                SoundSource.PLAYERS,
                1.0F,
                1.0F);
        KingCrimsonAddon.syncTemporalState(player);
        return true;
    }

    /** What the start of the running erase really took from its user's bar: an early end gives a share of it back. */
    public static void noteStartCharged(ServerPlayer player, float charged, float unrefundable) {
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension == null) {
            state.noteStartCharged(charged, unrefundable);
        } else {
            suspension.startCharged = charged;
            suspension.unrefundableStart = unrefundable;
        }
    }

    @Nullable
    public static Snapshot suspensionSnapshot(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return null;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        KingCrimsonEraseSuspension suspension = state.suspension();
        return suspension != null ? suspension.snapshot(player, state) : null;
    }

    public static boolean performSuspensionAction(ServerPlayer player, Action action) {
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension == null) {
            return false;
        }
        long clock = KingCrimsonEraseSuspension.clock(player);
        if (!suspension.stillOwnedBy(player) || suspension.temporal.expired(clock)) {
            invalidateSuspension(player);
            return false;
        }
        return switch (action) {
            case BASE -> false;
            case TEMP_CANCEL -> suspendErase(player, state, suspension, clock);
            case SWIFT -> resumeErase(player, state, suspension, clock);
            case FINAL_CANCEL -> {
                Snapshot snapshot = suspension.snapshot(player, state);
                if (snapshot.phase() == Phase.SUSPENDED) {
                    state.noteManualEndPress(player.level().getGameTime());
                    settleSuspension(player, state, suspension, 0, false);
                    yield true;
                }
                if (snapshot.normalAction() == Action.FINAL_CANCEL
                        && (snapshot.phase() == Phase.OPENING || snapshot.phase() == Phase.ACTIVE)
                        && state.isErasing(player.level().getGameTime())) {
                    endWithKey(player);
                    yield true;
                }
                yield false;
            }
        };
    }

    private static boolean suspendErase(ServerPlayer player, KingCrimsonTemporalState state,
            KingCrimsonEraseSuspension suspension, long clock) {
        long gameTime = player.level().getGameTime();
        if (!state.isErasing(gameTime) || state.eraseKind().isPassive() || state.isErasePaused()
                || TimeStopState.shouldFreezeOnServer(player)) {
            return false;
        }
        int used = state.elapsedWorldTicks(gameTime);
        if (!suspension.temporal.suspend(clock, used, state.eraseLengthTicks() - used)) {
            return false;
        }
        state.noteManualEndPress(gameTime);
        suspension.worldTimeCarry = state.worldTimeCarry();
        endNative(player, false, true, true);
        if (state.suspension() == suspension) {
            suspension.sync(player, state, false);
        }
        return true;
    }

    private static boolean resumeErase(ServerPlayer player, KingCrimsonTemporalState state,
            KingCrimsonEraseSuspension suspension, long clock) {
        StandPower power = suspension.power(player);
        if (!suspension.temporal.canResume(clock) || !canStartTemporalAction(player) || player.isUsingItem()
                || !power.canUsePower() || !Ability.checkPerformerStun(power).isPositive()) {
            return false;
        }
        changeEffectsAfterTheWalk(player);
        int remaining = suspension.temporal.storedDurationTicks();
        if (state.suspension() != suspension || remaining <= 0) {
            return false;
        }
        StartResult result = requestEraseStart(player, remaining, true);
        if (result == StartResult.HOSTILE_VETO) {
            settleSuspension(player, state, suspension, 0, true);
        }
        return result == StartResult.ALLOWED && state.suspension() == suspension && suspension.stillOwnedBy(player)
                && beginEraseSegment(player, EraseKind.ACTIVE, remaining, suspension, true);
    }

    public static void tickSuspension(ServerPlayer player) {
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension == null) {
            return;
        }
        if (!suspension.stillOwnedBy(player) || suspension.temporal.expired(KingCrimsonEraseSuspension.clock(player))) {
            invalidateSuspension(player);
        } else {
            suspension.sync(player, state, false);
        }
    }

    /**
     * Each tick: a player whose state came from saved data hears what holds now, and what still ran of the state before it
     * is wound up. Everybody has just been put back, so nothing of that erase is paid and nobody is put on his image.
     */
    public static void tellLoaded(ServerPlayer player) {
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        if (!state.takeLoaded()) {
            return;
        }
        KingCrimsonTemporalState replaced = state.takeReplaced();
        KingCrimsonEraseSuspension heldOn = null;
        if (replaced != null) {
            KingCrimsonEraseSuspension suspension = replaced.suspension();
            if (suspension != null && suspension.holdsOff(player, state)) {
                heldOn = suspension;
            } else if (suspension != null && suspension.temporal.finish(0)) {
                suspension.sync(player, replaced, false);
            }
            KingCrimsonTimeEraseProjectionService.close(player, replaced.takeProjectionSession());
            KingCrimsonTimeEraseShiftService.Session shift = replaced.takeShiftSession();
            if (shift != null) {
                shift.letGo(player);
            }
        }
        if (state.takeOverSince()) {
            endNative(player, false, false, heldOn != null);
            state.setSuspension(heldOn);
        }
        KingCrimsonAddon.syncTemporalState(player);
    }

    public static void invalidateSuspension(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension == null) {
            return;
        }
        if (state.mode() == Mode.TIME_ERASE && !state.eraseKind().isPassive()
                && suspension.temporal.phase(KingCrimsonEraseSuspension.clock(player)) != Phase.SUSPENDED) {
            endNative(player, false, true, false);
        } else {
            settleSuspension(player, state, suspension, 0, false);
        }
    }

    private static void settleSuspension(ServerPlayer player, KingCrimsonTemporalState state,
            KingCrimsonEraseSuspension suspension, int segmentUsed, boolean thrownOut) {
        if (state.suspension() != suspension || !suspension.temporal.finish(segmentUsed)) {
            return;
        }
        state.setSuspension(null);
        int usedTicks = suspension.temporal.usedTicks();
        StandPower power = suspension.power(player);
        setTimeEraseCooldown(player, power, suspension.ability(player), usedTicks, true,
                suspension.temporal.surchargeTicks());
        if (!thrownOut && StandPower.get(player) == power) {
            KingCrimsonEraseStamina.refundUnused(player, suspension.startCharged, suspension.unrefundableStart,
                    suspension.initialLength, usedTicks);
        }
        suspension.sync(player, state, false);
    }

    public static void tick(ServerPlayer player) {
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        state.notePosition(player.position(), TimeFlowPlayerActions.motionRate(player));
        // Thrown blood flies on after the erase it was thrown in.
        KingCrimsonBloodThrowService.tick(player);
        // What loaded data say of an erase that is over is wound up at the end of this tick (tellLoaded).
        if (state.isIdle() || state.isOverSince()) {
            return;
        }
        // T1: no erase time or upkeep passes while frozen; core ServerPlayerTimeStopTickMixin already skips
        // a frozen player's tick, a fake player is ticked by its owner
        if (state.mode() == Mode.TIME_ERASE
                && TimeStopState.shouldFreezeOnServer(player)) {
            return;
        }

        long gameTime = player.level().getGameTime();
        if (state.advanceEraseWorldTime(worldTimePerTick(player))) {
            KingCrimsonAddon.syncTemporalState(player);
            syncActiveSuspensionTiming(player, state);
        }
        if (!player.isAlive()
                || !KingCrimsonAddon.isKingCrimsonUser(player)) {
            terminate(player);
            return;
        }
        if (gameTime >= state.expiresAt()) {
            endNative(player, false, true, false);
            return;
        }

        if (state.mode() == Mode.TIME_ERASE) {
            if (!player.hasEffect(KingCrimsonAddon.TIME_ERASE)
                    || player.isUsingItem()) {
                endNative(player, false, true, false);
            } else {
                // Owner 2026-11-07 (EV1105AC section 14): another time ability may throw the eraser out of his erase
                // where he stands, "直接被強制退出時刪並顯示黃鎮的歸零特效"; the core's event carries the question.
                TimeEraseRunningEvent running =
                        TimeEraseRunningEvent.post(player, state.elapsedWorldTicks(gameTime));
                if (running.isCanceled()) {
                    throwOut(player, running.getAnsweredBy() != null);
                    return;
                }
                StandPower power = StandPower.get(player);
                Ability erase = power != null ? power.getAbility("kingcrimson_timeerase") : null;
                // 1.16 KingCrimsonTimeErase.standTickPerform: a failed upkeep ends the erase without a message.
                // KC-MIH (T3-13): the upkeep is paid in the user's own time.
                // The passive's erases are paid for at the hit, or cost nothing.
                if (!state.eraseKind().isPassive() && (erase == null || !StandAbilityStamina.consume(
                        erase, power, KingCrimsonConfig.timeEraseStaminaPerTick() * ownTimeRate(player), true))) {
                    endNative(player, false, true, false);
                    return;
                }
                if (!state.eraseKind().isPassive()) {
                    KingCrimsonEraseStamina.takeRegenerationBack(power);
                }
                KingCrimsonTimeEraseProjectionService.tick(player);
                KingCrimsonTimeEraseShiftService.Session shift = state.shiftSession();
                if (shift != null) {
                    shift.tick(player);
                }
                hideStandSummonedDuringErase(player, state);
                player.resetFallDistance();
            }
        }
    }

    // The erase goes on through a recall, so a Stand can be summoned in its course.
    private static void hideStandSummonedDuringErase(
            ServerPlayer player, KingCrimsonTemporalState state) {
        StandEntity stand = summonedStand(player);
        if (stand == null
                || stand.getUUID().equals(state.hiddenStandUuid())) {
            return;
        }
        state.takeOverHiddenStand(
                stand.getUUID(),
                stand.getEffect(MobEffects.INVISIBILITY));
        stand.removeEffect(MobEffects.INVISIBILITY);
        stand.addEffect(new MobEffectInstance(
                MobEffects.INVISIBILITY,
                (int) Math.max(
                        state.expiresAt() - player.level().getGameTime(),
                        1L) + 2,
                0,
                false,
                false,
                false));
    }

    /**
     * Whether the hit does not reach him. During an erase, the same rule governs invulnerability and this damage gate.
     * A Time Skip's ten ticks stop what invulnerability stops, but not for whoever is frozen in somebody's time stop.
     */
    public static boolean blocksDamage(
            ServerPlayer player, DamageSource source) {
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        long gameTime = player.level().getGameTime();
        if (state.isErasing(gameTime)) {
            return !KingCrimsonEraseReach.allowsDamage(player, source);
        }
        return state.isSkipping(gameTime)
                && !TimeStopState.shouldFreezeOnServer(player)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    public static void terminateOnInteraction(
            ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        if (state.mode() == Mode.TIME_ERASE
                && !deferEndWhileFrozen(player)) {
            endNative(player, false, true, false);
        }
    }

    /**
     * The owner, 2026-11-26: a push that would break the erase's charge, between the two presses of a double press, leaves
     * the second press no emergency erase (EntityActionAbility.PendingPressBreak).
     */
    public static void breakPendingErasePress(net.minecraft.world.entity.LivingEntity user,
            java.util.function.Predicate<rotp.core.powersystem.ability.WindupBreak> breaks) {
        if (!(user instanceof Player player) || !player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        StandPower power = StandPower.get(player);
        // The moveset's own lookup: Power.getAbility logs a WARN for a Stand without the erase, so after a Stand change
        // every push between two presses logged one.
        if (state.hasPendingErasePress(player.level().getGameTime()) && power != null
                && power.getMoveset().getAbility(KingCrimsonTimeEraseAbility.NAME) instanceof KingCrimsonTimeEraseAbility erase
                && breaks.test(erase.getWindupBreak())) {
            state.forgetErasePresses();
        }
    }

    public static void endWithKey(ServerPlayer player) {
        KingCrimsonAddon.temporalState(player).noteManualEndPress(player.level().getGameTime());
        terminateOnInteraction(player);
    }

    public static boolean canUseLegacyEnd(ServerPlayer player) {
        return KingCrimsonAddon.temporalState(player).suspension() == null;
    }

    /**
     * Owner rule T1 (2026-10-30): an interaction during someone else's time stop ends the erase only when time
     * resumes. True when the end was deferred.
     */
    public static boolean deferEndWhileFrozen(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return false;
        }
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        if (!state.isErasePaused()) {
            return false;
        }
        state.requestEndOnResume();
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension != null && !state.eraseKind().isPassive() && suspension.temporal.beginEnding()) {
            suspension.sync(player, state, false);
        }
        return true;
    }

    /**
     * Runs once per server tick for every erasing user, also while the user is frozen and so does not tick:
     * time spent frozen in someone's time stop is added to the erase, which goes on with what was left.
     */
    public static void tickTimeStopPause(ServerPlayer player) {
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        if (state.mode() != Mode.TIME_ERASE) {
            return;
        }
        if (player.isAlive()
                && TimeStopState.shouldFreezeOnServer(player)) {
            if (state.pauseEraseTick()) {
                KingCrimsonAddon.syncTemporalState(player);
                syncActiveSuspensionTiming(player, state);
            }
            return;
        }
        if (state.isErasePaused()) {
            boolean endRequested = state.resumeErase();
            KingCrimsonTimeEraseShiftService.Session shift = state.shiftSession();
            if (shift != null) {
                shift.afterPause();
            }
            KingCrimsonAddon.syncTemporalState(player);
            if (endRequested) {
                endNative(player, false, true, false);
            } else {
                syncActiveSuspensionTiming(player, state);
            }
        }
    }

    private static void syncActiveSuspensionTiming(ServerPlayer player, KingCrimsonTemporalState state) {
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (suspension != null && !state.eraseKind().isPassive()) {
            suspension.sync(player, state, true);
        }
    }

    /** Whether the player erases time now, on either side (the clients have his synced state). */
    public static boolean isErasing(Player player) {
        return player.hasData(KingCrimsonAddon.TEMPORAL_STATE)
                && KingCrimsonAddon.temporalState(player)
                        .isErasing(player.level().getGameTime());
    }

    public static boolean isErasePaused(Player player) {
        return player.hasData(KingCrimsonAddon.TEMPORAL_STATE)
                && KingCrimsonAddon.temporalState(player)
                        .isErasePaused();
    }

    public static void terminate(ServerPlayer player) {
        endNative(player, false, true, false);
        invalidateSuspension(player);
    }

    /**
     * A logout, before PlayerList.save: whatever runs ends, what is owed him is given back, and he is not saved where only
     * an erase kept him alive (stop 36).
     */
    public static void endAtLogout(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        boolean erased = state.mode() == Mode.TIME_ERASE;
        Vec3 start = state.startPosition();
        net.minecraft.resources.ResourceLocation startLevel = state.startLevel();
        terminate(player);
        changeEffectsAfterTheWalk(player);
        if (erased) {
            KingCrimsonSafeRejoin.settle(player, start, startLevel, false);
        }
    }

    /**
     * A login: an erase read back from a save ends at once, with neither its end sound nor its flash, since it ended when
     * he left; what a save still owed him comes back; he is not left where only the erase kept him alive (stop 36).
     */
    public static void endAtLogin(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        boolean erased = state.mode() == Mode.TIME_ERASE;
        Vec3 start = state.startPosition();
        net.minecraft.resources.ResourceLocation startLevel = state.startLevel();
        if (erased) {
            endNative(player, false, false, false);
        }
        terminate(player);
        changeEffectsAfterTheWalk(player);
        if (erased) {
            KingCrimsonSafeRejoin.settle(player, start, startLevel, true);
        }
    }

    /** From a MobEffectEvent.Remove or Expired of the erase's own effect: the end, with his effects changed later. */
    public static void terminateInsideEffectEvent(ServerPlayer player) {
        boolean before = insideEffectWalk;
        insideEffectWalk = true;
        try {
            if (KingCrimsonAddon.temporalState(player).mode() == Mode.TIME_ERASE) {
                endNative(player, false, true, false);
            }
        } finally {
            insideEffectWalk = before;
        }
    }

    /**
     * Owner 2026-11-07: no harmful effect acts on him in the erase. A stun that breaks the charge past its wind-up begins
     * the erase as it is put on, before it lands (EntityActionAbility.onStunnedInWindup, owner 2026-11-26), and so lands in
     * the erase; what lands so is taken off at the end of the server tick as what he carried at the start was.
     */
    static void noteHarmfulEffectLanded(ServerPlayer player) {
        if (player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            KingCrimsonAddon.temporalState(player).noteHarmfulEffectLanded();
        }
    }

    public static void settleHarmfulEffectsLanded(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        if (state.takeHarmfulEffectLanded() && state.mode() == Mode.TIME_ERASE) {
            if (state.eraseKind().isPassive()) {
                clearHarmfulEffects(player);
            } else {
                suspendHarmfulEffects(player, state);
            }
        }
    }

    /** At the end of the server tick, and before an erase of the same user begins. */
    public static void changeEffectsAfterTheWalk(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return;
        }
        List<MobEffectInstance> owed = KingCrimsonAddon.temporalState(player).takeOwedEffects();
        if (owed != null) {
            giveOwnEffectsBack(player, owed);
        }
    }

    // The erase's own effects go, and what was his comes back.
    private static void giveOwnEffectsBack(ServerPlayer player, List<MobEffectInstance> back) {
        if (player.isRemoved()) {
            return;
        }
        player.removeEffect(KingCrimsonAddon.TIME_ERASE);
        player.removeEffect(MobEffects.INVISIBILITY);
        player.removeEffect(ModStatusEffects.FULL_INVISIBILITY);
        for (MobEffectInstance effect : back) {
            player.addEffect(effect);
        }
    }

    /**
     * Disabler rows KC1, KC2 and KC7: a running erase is thrown out as an answering ability throws it out (nothing of his
     * exit lands, the cost is kept, the cooldown starts, what the erase suspended comes back), a running skip ends.
     * True when something ran.
     */
    public static boolean nullify(ServerPlayer player) {
        if (!player.hasData(KingCrimsonAddon.TEMPORAL_STATE)) {
            return false;
        }
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        Mode mode = state.mode();
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (mode == Mode.TIME_ERASE) {
            throwOut(player, true);
        } else if (mode != Mode.IDLE) {
            endNative(player, false, true, false);
        }
        if (suspension != null) {
            settleSuspension(player, state, suspension, 0, true);
        }
        return mode != Mode.IDLE || suspension != null;
    }

    /**
     * The erase ends at once where its user stands, and nothing of his own comes of it: a blow he began inside it is
     * called off. The cost is kept, the cooldown starts and the rest of the end runs as at any end. Whoever answered
     * shows its own effect in place of the erase's.
     */
    static void throwOut(ServerPlayer player, boolean answered) {
        // TimeEraseAttackPhaseMixin calls off the blows begun up to now; a press that still waits for its turn goes too.
        KingCrimsonTemporalState state = KingCrimsonAddon.temporalState(player);
        state.noteThrownOut(player.level().getGameTime());
        ActionInputBuffer.get(player).clear();
        endNative(player, true, !answered, false);
        KingCrimsonEraseSuspension suspension = state.suspension();
        if (answered && suspension != null) {
            settleSuspension(player, state, suspension, 0, true);
        }
    }

    static void shortenErase(ServerPlayer player, KingCrimsonTemporalState state, int ticks) {
        if (ticks == 0) {
            endNative(player, false, true, false);
            return;
        }
        state.shortenErase(player.level().getGameTime(), ticks);
        KingCrimsonAddon.syncTemporalState(player);
        syncActiveSuspensionTiming(player, state);
    }

    private static void endNative(ServerPlayer player, boolean thrownOut, boolean ownExitEffects, boolean temporary) {
        KingCrimsonTemporalState state =
                KingCrimsonAddon.temporalState(player);
        Mode previousMode = state.mode();
        if (previousMode == Mode.IDLE) {
            return;
        }

        long gameTime = player.level().getGameTime();
        int elapsedEraseTicks = previousMode == Mode.TIME_ERASE
                ? state.elapsedWorldTicks(gameTime)
                : 0;
        MobEffectInstance previousInvisibility =
                previousMode == Mode.TIME_ERASE
                        ? state.previousInvisibility(gameTime)
                        : null;
        MobEffectInstance previousFullInvisibility =
                previousMode == Mode.TIME_ERASE
                        ? state.previousFullInvisibility(gameTime)
                        : null;
        UUID hiddenStandUuid = previousMode == Mode.TIME_ERASE
                ? state.hiddenStandUuid()
                : null;
        MobEffectInstance previousStandInvisibility =
                previousMode == Mode.TIME_ERASE
                        ? state.previousStandInvisibility(gameTime)
                        : null;
        StandEntity hiddenStand = previousMode == Mode.TIME_ERASE
                ? findStand(player, hiddenStandUuid)
                : null;
        List<MobEffectInstance> suspendedEffects = previousMode == Mode.TIME_ERASE
                ? state.suspendedEffectsLeft(gameTime)
                : List.of();
        if (previousMode == Mode.TIME_ERASE) {
            if (gameTime < state.expiresAt()) {
                LOGGER.info("Time Erase of {} ended {} world ticks before its end (began at {}), by {}",
                        player.getGameProfile().getName(), state.expiresAt() - gameTime, state.startedAt(),
                        terminateCaller());
            }
            state.setWorldEffectId(null);
            KingCrimsonTimeEraseProjectionService.finish(player);
        }
        boolean liveErase = previousMode == Mode.TIME_ERASE && state.isLive();
        EraseKind endedKind = state.eraseKind();
        boolean swiftErase = state.isSwiftErase();
        KingCrimsonTimeEraseShiftService.Session shift = state.takeShiftSession();
        float startCharged = state.startCharged();
        float unrefundableStart = state.unrefundableStart();
        int eraseLength = state.paidEraseLengthTicks();
        KingCrimsonEraseSuspension suspension = state.suspension();
        state.clearNativeState();
        // Time Erase removes the caster from danger, not other entities' outcomes.

        if (previousMode == Mode.TIME_ERASE) {
            List<MobEffectInstance> back = new java.util.ArrayList<>();
            if (previousInvisibility != null) {
                back.add(previousInvisibility);
            }
            if (previousFullInvisibility != null) {
                back.add(previousFullInvisibility);
            }
            back.addAll(suspendedEffects);
            if (insideEffectWalk) {
                state.oweEffects(back);
            } else {
                giveOwnEffectsBack(player, back);
            }
            if (hiddenStand != null) {
                hiddenStand.removeEffect(MobEffects.INVISIBILITY);
                if (previousStandInvisibility != null) {
                    hiddenStand.addEffect(
                            previousStandInvisibility);
                }
            }
            // Owner 2026-11-07: the passive's two erases neither start the key's cooldown nor wait on it.
            if (!endedKind.isPassive() && !temporary) {
                if (suspension != null) {
                    settleSuspension(player, state, suspension, elapsedEraseTicks, thrownOut);
                } else {
                    setTimeEraseCooldown(player, elapsedEraseTicks);
                    if (!thrownOut) {
                        KingCrimsonEraseStamina.refundUnused(player, startCharged, unrefundableStart, eraseLength,
                                elapsedEraseTicks);
                    }
                }
            }
            if (liveErase) {
                KingCrimsonTimeEraseEnd.run(player, shift, elapsedEraseTicks, thrownOut);
            }
            if (!swiftErase) {
                stopTimeEraseStartSound(player);
            }
            if (ownExitEffects) {
                sendTimeEraseEndPresentation(player);
            }
        }
        KingCrimsonAddon.syncTemporalState(player);
    }

    private static String terminateCaller() {
        return StackWalker.getInstance().walk(frames -> frames
                .filter(frame -> !frame.getClassName().equals(KingCrimsonTemporalStateService.class.getName()))
                .limit(5)
                .map(frame -> frame.getClassName().substring(frame.getClassName().lastIndexOf('.') + 1)
                        + "." + frame.getMethodName())
                .collect(Collectors.joining(" <- ")));
    }

    /** A vetoed start keeps its cooldown and end cues even though it never enters Time Erase. */
    private static void returnEraseToZero(ServerPlayer player, EraseKind kind) {
        // The passive's cost and cooldown are its own (KingCrimsonReflexErase): the key's cooldown is not touched.
        if (!kind.isPassive()) {
            setTimeEraseCooldown(player, 0, false);
        }
        stopTimeEraseStartSound(player);
        sendTimeEraseEndPresentation(player);
    }

    /** Rule G1: end post-mark erases inside the rewind's region for players affected by the rewind. */
    public static void endErasesBegunAfter(RewindAppliedEvent event) {
        long rewindPoint = event.getRewindPoint();
        AABB region = event.getRegion();
        for (ServerPlayer player : List.copyOf(event.getLevel().players())) {
            if (!event.isExcluded(player) && !event.sparesTimeAbilityOf(player)
                    && player.hasData(KingCrimsonAddon.TEMPORAL_STATE) && region.intersects(player.getBoundingBox())) {
                KingCrimsonTemporalState state =
                        KingCrimsonAddon.temporalState(player);
                if (state.mode() == Mode.TIME_ERASE && state.startedAt() > rewindPoint) {
                    endNative(player, false, true, false);
                }
                KingCrimsonEraseSuspension suspension = state.suspension();
                if (suspension != null && suspension.segmentStartedAt > rewindPoint) {
                    invalidateSuspension(player);
                }
            }
        }
    }

    private static boolean canStartTemporalAction(
            ServerPlayer player) {
        // T1: a user frozen in someone's time stop starts neither an erase nor a skip (Epitaph's included).
        return player.isAlive()
                && KingCrimsonAddon.isKingCrimsonUser(player)
                && KingCrimsonAddon.temporalState(player).isIdle()
                && !TimeStopState.shouldFreezeOnServer(player);
    }

    private static Vec3 findTimeSkipDestination(
            ServerPlayer player) {
        boolean grounded = player.onGround();
        PlayerMovementInputData input = grounded
                ? PlayerMovementInputData.get(player)
                : null;
        return findDirectionalDestination(
                player,
                grounded,
                timeSkipDirection(
                        grounded,
                        player.getYRot(),
                        input != null ? input.left : 0.0F,
                        input != null ? input.forward : 0.0F,
                        player.getLookAngle()),
                KingCrimsonPhase5Spec.TIME_SKIP_MAX_DISTANCE
                        * StandUserSize.stand(player).rangeScale());
    }

    static Vec3 timeSkipDirection(
            boolean grounded,
            float yaw,
            float left,
            float forward,
            Vec3 airborneDirection) {
        if (!grounded) {
            return airborneDirection;
        }
        if (!Float.isFinite(yaw)
                || !Float.isFinite(left)
                || !Float.isFinite(forward)
                || Math.abs(left) > 1.0F
                || Math.abs(forward) > 1.0F) {
            return Vec3.ZERO;
        }
        double lengthSqr = (double) left * left
                + (double) forward * forward;
        if (lengthSqr < 1.0E-8D) {
            return Vec3.ZERO;
        }
        // Grounded time skip advances movement input, not the camera's pitch.
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double length = Math.sqrt(lengthSqr);
        return new Vec3(
                (left * cos - forward * sin) / length,
                0.0D,
                (left * sin + forward * cos) / length);
    }

    private static Vec3 findDirectionalDestination(
            ServerPlayer player,
            boolean grounded,
            Vec3 direction,
            double maximumDistance) {
        Vec3 origin = player.position();
        if (direction.lengthSqr() < 1.0E-8D) {
            return origin;
        }
        direction = direction.normalize();
        EntityDimensions size = player.getDimensions(player.getPose());
        Vec3 best = origin;
        for (double distance = KingCrimsonPhase5Spec.TIME_SKIP_STEP;
                distance <= maximumDistance;
                distance += KingCrimsonPhase5Spec.TIME_SKIP_STEP) {
            Vec3 candidate =
                    origin.add(direction.scale(distance));
            if (grounded && !StandingPlaces.withinBounds(player.level(), size.makeBoundingBox(candidate), origin.y)) {
                break;
            }
            if (!isLoadedCollisionFree(player, candidate)) {
                break;
            }
            // A gap can be crossed even when it cannot be the end of a grounded skip.
            Vec3 landing = grounded
                    ? StandingPlaces.find(player.level(), player, size, candidate, origin.y, 0, 3, 0,
                            feet -> feet.y <= origin.y && feet.y >= origin.y - 3)
                    : candidate;
            if (landing != null) {
                best = landing;
            }
            else if (canSkipIntoWater(player, size, candidate)) {
                best = candidate;
            }
        }
        return best;
    }

    // Time Skip keeps its height in water and over a short drop into water.
    private static boolean canSkipIntoWater(ServerPlayer player, EntityDimensions size, Vec3 feet) {
        var level = player.level();
        if (!StandingPlaces.freeWithoutLava(level, player, size, feet, player.getY())) {
            return false;
        }
        AABB box = size.makeBoundingBox(feet);
        BlockPos low = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos high = BlockPos.containing(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ));
        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            var fluid = level.getFluidState(pos);
            if (fluid.is(FluidTags.WATER) && pos.getY() + fluid.getHeight(level, pos) > feet.y) {
                return true;
            }
        }
        var hit = level.clip(new ClipContext(feet, feet.add(0, -3, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
        return hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER);
    }

    private static boolean isLoadedCollisionFree(
            ServerPlayer player, Vec3 candidate) {
        BlockPos blockPos = BlockPos.containing(candidate);
        return player.level().hasChunkAt(blockPos)
                && blockPos.getY()
                        >= player.level().getMinBuildHeight()
                && blockPos.getY() + 2
                        < player.level().getMaxBuildHeight()
                && player.level().noCollision(
                        player,
                        player.getBoundingBox().move(
                                candidate.subtract(
                                        player.position())));
    }

    static void makeNearbyMobsLoseTarget(
            ServerPlayer player, Vec3 destination) {
        player.level().getEntitiesOfClass(
                        Mob.class,
                        player.getBoundingBox().inflate(8.0D),
                        mob -> mob.getTarget() == player
                                && !TimeStopState.shouldFreezeOnServer(mob))
                .forEach(mob -> {
                    if (mob.distanceToSqr(destination)
                            > mob.distanceToSqr(player)) {
                        mob.setTarget(null);
                    }
                });
    }

    private static void advanceImpliedTickCounters(
            ServerPlayer player, int impliedTicks) {
        int ticks = Math.max(impliedTicks, 0);
        player.tickCount = saturatingAdd(player.tickCount, ticks);
        StandPower power = StandPower.get(player);
        StandEntity stand = power != null
                ? power.getSummonedStandEntity()
                : null;
        if (stand != null) {
            stand.tickCount = saturatingAdd(
                    stand.tickCount, ticks);
            stand.overlayTickCount = saturatingAdd(
                    stand.overlayTickCount, ticks);
        }
    }

    private static List<Mob> collectTimeSkipMobs(
            ServerPlayer player) {
        // RS-T3 D3 / rule G2: mob.tick() here bypasses the core's ServerLevelTimeStopTickMixin, so a mob frozen
        // in a time stop must be left out or it would live through the skipped ticks.
        return player.level().getEntitiesOfClass(
                Mob.class,
                player.getBoundingBox().inflate(32.0D),
                mob -> mob.isAlive() && !mob.isRemoved()
                        && !TimeStopState.shouldFreezeOnServer(mob));
    }

    private static void advanceImpliedMobTicks(
            List<Mob> mobs, int impliedTicks) {
        if (impliedTicks <= 0) {
            return;
        }
        for (Mob mob : mobs) {
            // KC-MIH (T3-14): a mob whose own time is held back lives through that much less of the skip.
            int ticks = (int) Math.floor(
                    impliedTicks * ownTimeRate(mob) + 1.0E-4D);
            for (int i = 0; i < ticks; i++) {
                // a mob that walks into stopped time during the skip stops there
                if (!mob.isAlive() || mob.isRemoved()
                        || TimeStopState.shouldFreezeOnServer(mob)) {
                    break;
                }
                // The 1.16.5 ability advanced nearby entities through their
                // real tick path. Keep the scope to mobs, but preserve that
                // behavior instead of approximating it with velocity-only
                // movement and a synthetic tick counter.
                mob.tick();
            }
            mob.hurtMarked = true;
            mob.hasImpulse = true;
        }
    }

    @Nullable
    private static StandEntity summonedStand(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        return power != null
                ? power.getSummonedStandEntity()
                : null;
    }

    @Nullable
    private static StandEntity findStand(
            ServerPlayer player, @Nullable UUID standUuid) {
        if (standUuid == null) {
            return null;
        }
        for (ServerLevel level : player.server.getAllLevels()) {
            Entity entity = level.getEntity(standUuid);
            if (entity instanceof StandEntity stand) {
                return stand;
            }
        }
        return null;
    }

    private static void stopTimeEraseStartSound(
            ServerPlayer source) {
        source.connection.send(new ClientboundStopSoundPacket(
                KingCrimsonAddon.id("time_erase_start"),
                SoundSource.PLAYERS));
    }

    static void sendTimeEraseEndPresentation(
            ServerPlayer source) {
        sendTimeEraseEndSound(source);
        // Owner 2026-11-07: those around hear an erase end, as in 1.16; its red flash is its user's alone.
        PacketDistributor.sendToPlayer(
                source, TimeEraseTransitionPayload.INSTANCE);
    }

    /** Those around hear an erase end, whoever erased: a player, or a creature that carries King Crimson. */
    static void sendTimeEraseEndSound(
            LivingEntity source) {
        if (!(source.level() instanceof ServerLevel level)) {
            return;
        }
        double radius = KingCrimsonPhase5Spec
                .TIME_ERASE_PRESENTATION_RADIUS;
        double radiusSqr = radius * radius;
        ClientboundSoundPacket sound = new ClientboundSoundPacket(
                KingCrimsonAddon.TIME_ERASE_END,
                SoundSource.PLAYERS,
                source.getX(),
                source.getY(),
                source.getZ(),
                1.0F,
                1.0F,
                source.getRandom().nextLong());
        for (ServerPlayer observer :
                level.players()) {
            if (observer.distanceToSqr(source) <= radiusSqr) {
                observer.connection.send(sound);
            }
        }
    }

    private static int saturatingAdd(int value, int amount) {
        return value > Integer.MAX_VALUE - amount
                ? Integer.MAX_VALUE
                : value + amount;
    }

    private static SoundEvent chooseTimeSkipSound(
            RandomSource random) {
        return random.nextBoolean()
                ? KingCrimsonAddon.KINGCRIMSON_TIMESKIP.get()
                : KingCrimsonAddon.KINGCRIMSON_TIMESKIP2.get();
    }

    /** The key's cooldown at the end of an erase that ran so long. */
    static void setTimeEraseCooldown(
            LivingEntity user, int elapsedTicks) {
        setTimeEraseCooldown(user, elapsedTicks, true);
    }

    /**
     * @param ran whether an erase ran and ends here; false for one returned to zero as it began
     */
    private static void setTimeEraseCooldown(
            LivingEntity user, int elapsedTicks, boolean ran) {
        StandPower power = StandPower.get(user);
        if (power != null) {
            Ability ability = power.getAbility(KingCrimsonTimeEraseAbility.NAME);
            if (ability != null) {
                setTimeEraseCooldown(user, power, ability, elapsedTicks, ran, 0);
            }
        }
    }

    private static void setTimeEraseCooldown(LivingEntity user, StandPower power, Ability ability,
            int elapsedTicks, boolean ran, int surcharge) {
        boolean withSurcharge = surcharge > 0 && !power.isUserCreative()
                && !PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power);
        if (ran) {
            // The start paid repeat fatigue. This end adds only the cooldown that no-cooldown mode skips.
            if (!withSurcharge) {
                StandAbilityFatigue.withoutFatigue(() -> ability.setCooldownOnUse(power, elapsedTicks));
            }
            StandAbilityFatigue.addFatigue(power, ability, ability.getNormalCooldown(power, elapsedTicks));
        } else {
            ability.setCooldownOnUse(power, elapsedTicks);
        }
        int cooldown = withSurcharge ? power.getAbilityCooldownShare(ability.getCooldown(power, elapsedTicks))
                : power.getAbilityCooldown(ability.name());
        int settledBase = cooldown;
        // A player's Stand cooldown clock already includes BEING. A creature's power counts STAND_ACTIONS per tick.
        if (!(user instanceof Player) && cooldown > 0) {
            float own = ownTimeRate(user);
            float counted = Math.min(1.0F, EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, user));
            if (own < counted) {
                settledBase = (int) Math.ceil(cooldown * counted / own);
            }
        }
        if (withSurcharge) {
            power.restoreAbilityCooldownWithServerTail(ability.name(), settledBase, surcharge);
        } else if (settledBase != cooldown) {
            power.restoreAbilityCooldown(ability.name(), settledBase);
        }
        KingCrimsonTimeEraseStepService.onEraseCooldown(power, settledBase);
    }
}
