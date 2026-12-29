package rotp.addons.kingcrimson.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.KingCrimsonPhase5Spec;
import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import rotp.addons.kingcrimson.network.TemporalStateSyncPayload;
import rotp.addons.kingcrimson.network.TimeEraseTransitionPayload;
import rotp.addons.kingcrimson.state.KingCrimsonBloodThrowService;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState.EraseKind;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.addons.kingcrimson.state.KingCrimsonTimeEraseStepService;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Settings;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.event.TimeEraseStartEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.timestop.TimeStopLearning;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEraseSuspensionGameTests {
    private static final String ERASE = KingCrimsonTimeEraseAbility.NAME;
    private static final String STEP = KingCrimsonTimeEraseStepService.ABILITY;
    private static final int FULL_ERASE_TICKS = 120;
    private static final int COOLDOWN_FLOOR = 1;
    private static final String SLOW_COOLDOWN_TAG = "rotp_kc_gametest_swift_cooldown_slow";
    private static final String FAST_COOLDOWN_TAG = "rotp_kc_gametest_swift_cooldown_fast";
    private static boolean timeRateProviderRegistered;

    private KingCrimsonEraseSuspensionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 240, batch = "kc_erase_suspension")
    public static void twoSwiftSegmentsSpendOnlyTheSavedTimeAndSettleOnce(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(18, 8);
        ServerPlayer user = fixture.player("kc-suspension", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        var pig = fixture.track(helper.spawn(EntityType.PIG, 13.5F, 2.0F, 2.5F));
        pig.setNoAi(true);
        KingCrimsonTimeEraseAbility ability = ability(power);
        var listener = KingCrimsonEraseFixture.listener(user);
        var settings = KingCrimsonConfig.timeEraseSuspensionSettings();
        fixture.guarded(() -> configureDynamicErase(fixture));
        pressFull(fixture, helper, user);
        int firstSuspend = 5 + settings.openerTicks();
        int[] firstUsed = {0};
        int[] firstRemaining = {0};
        Snapshot[] firstHold = {null};
        long[] naturalExpiry = {-1L};
        float[] staminaBeforeExpiry = {Float.NaN};
        float[] expiryRefund = {Float.NaN};
        Consumer<PlayerTickEvent.Post> beforeEraseTick = event -> {
            if (event.getEntity() == user && user.level().getGameTime() == naturalExpiry[0]
                    && KingCrimsonEraseFixture.state(user).isSwiftErase()) {
                staminaBeforeExpiry[0] = power.getStamina();
            }
        };
        Consumer<PlayerTickEvent.Post> afterEraseTick = event -> {
            if (event.getEntity() == user && user.level().getGameTime() == naturalExpiry[0]
                    && !Float.isNaN(staminaBeforeExpiry[0]) && Float.isNaN(expiryRefund[0])) {
                expiryRefund[0] = power.getStamina() - staminaBeforeExpiry[0];
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, PlayerTickEvent.Post.class, beforeEraseTick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayerTickEvent.Post.class, afterEraseTick);
        fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(beforeEraseTick));
        fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(afterEraseTick));

        helper.runAfterDelay(firstSuspend, () -> fixture.guarded(() -> {
            Snapshot active = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(active != null && active.phase() == Phase.ACTIVE
                            && active.normalAction() == Action.FINAL_CANCEL && active.variationAction() == Action.TEMP_CANCEL,
                    "The completed opener did not unlock Variation Temporary Cancel alongside normal Cancel");
            listenerMustShow(helper, user, Phase.ACTIVE);
            var nativeState = KingCrimsonEraseFixture.state(user);
            helper.assertTrue(nativeState.eraseLengthTicks() == FULL_ERASE_TICKS,
                    "Setup: the full erase did not receive the configured length");
            firstUsed[0] = nativeState.elapsedWorldTicks(user.level().getGameTime());
            firstRemaining[0] = FULL_ERASE_TICKS - firstUsed[0];
            user.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
            fixture.variationKey(user, true);
            var blood = power.getAbility(KingCrimsonControlsFlipGameTests.variation(power, STEP));
            send(user, ClAbilityInputPacket.keyPress(KingCrimsonEraseFixture.ERASE_KEY, nextGeneration(user),
                    user, blood, blood, InputEventType.PRESS_CLICK, 0.0F));
            helper.assertTrue(power.getAbilityCooldown(KingCrimsonBloodThrowService.ABILITY) > 0
                            && KingCrimsonEraseFixture.erasing(user),
                    "Active Step Variation did not throw blood");
            float stamina = power.getStamina();
            long day = user.level().getDayTime();
            int packets = listener.sentCount();
            ClAbilityInputPacket press = input(user, ability, active, Action.TEMP_CANCEL);
            send(user, press);
            send(user, press);
            send(user, input(user, ability, active, Action.TEMP_CANCEL));
            fixture.variationKey(user, false);
            firstHold[0] = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(firstHold[0] != null && firstHold[0].phase() == Phase.SUSPENDED
                            && firstHold[0].storedDurationTicks() == firstRemaining[0]
                            && firstHold[0].holdTicksRemaining() == settings.holdWindowTicks().getFirst()
                            && firstHold[0].suspensionsUsed() == 1 && !KingCrimsonEraseFixture.erasing(user)
                            && !user.hasEffect(KingCrimsonAddon.TIME_ERASE) && fixture.decoys(user).isEmpty(),
                    "Temporary Cancel did not remove its native segment and save exactly its unused duration");
            helper.assertTrue(power.getStamina() == stamina && power.getAbilityCooldown(ERASE) == 0,
                    "Suspension settled stamina or cooldown early");
            helper.assertTrue(listener.payloadsSince(packets, TimeEraseTransitionPayload.class).size() == 1
                            && endSounds(user, packets) == 1,
                    "Temporary Cancel did not perform the segment's exit exactly once");
            if (user.level().getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)) {
                helper.assertTrue(user.level().getDayTime() == day + firstUsed[0],
                        "The suspended segment did not resolve daylight exactly once");
            }
        }));

        helper.runAfterDelay(firstSuspend + 3, () -> fixture.guarded(() -> {
            user.teleportTo(user.getX() + 2.0D, user.getY(), user.getZ());
            Vec3 position = user.position();
            float stamina = power.getStamina();
            int packets = listener.sentCount();
            send(user, input(user, ability, firstHold[0], Action.SWIFT));
            Snapshot swift = ability.temporalSuspensionSnapshot(user);
            var nativeState = KingCrimsonEraseFixture.state(user);
            helper.assertTrue(swift != null && swift.segmentOrdinal() == 2 && swift.phase() == Phase.ACTIVE
                            && swift.variationAction() == Action.TEMP_CANCEL && nativeState.eraseLengthTicks() == firstRemaining[0]
                            && nativeState.isSwiftErase() && user.position().equals(position)
                            && user.hasEffect(KingCrimsonAddon.TIME_ERASE) && power.getStamina() == stamina,
                    "Swift did not start the saved duration at the new position without a start charge");
            helper.assertTrue(!pig.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_LEFT)
                            && !pig.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_RIGHT),
                    "The first segment's Blood Throw skipped its remaining flight");
            helper.assertTrue(listener.payloadsSince(packets, TimeEraseTransitionPayload.class).isEmpty()
                            && listener.payloadsSince(packets, PlayVoiceLinePacket.class).isEmpty()
                            && listener.sentSince(packets).stream().noneMatch(packet -> packet instanceof ClientboundSoundPacket sound
                                    && sound.getSound().value() == KingCrimsonAddon.TIME_ERASE_START.get()
                                    || packet instanceof ClientboundSoundEntityPacket bound
                                    && bound.getSound().value() == KingCrimsonAddon.TIME_ERASE_START.get())
                            && listener.payloadsSince(packets, TemporalStateSyncPayload.class)
                                    .stream().anyMatch(TemporalStateSyncPayload::swiftErase),
                    "Swift emitted an opener or failed to synchronize its own presentation");
        }));

        helper.runAfterDelay(firstSuspend + 10, () -> fixture.guarded(() -> {
            Snapshot swift = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(user)
                            && (pig.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_LEFT)
                                    || pig.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_RIGHT)),
                    "Swift delayed the previous segment's Blood Throw until this segment ended");
            int secondUsed = KingCrimsonEraseFixture.state(user).elapsedWorldTicks(user.level().getGameTime());
            int finalLength = firstRemaining[0] - secondUsed;
            helper.assertTrue(firstUsed[0] > 0 && secondUsed > 0 && finalLength > 0,
                    "Setup: each segment must spend some of the erase");
            pressTemporaryCancel(user, ability, swift);
            Snapshot held = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(held != null && held.phase() == Phase.SUSPENDED && held.suspensionsUsed() == 2
                            && held.holdTicksRemaining() == settings.holdWindowTicks().get(1)
                            && held.storedDurationTicks() == finalLength,
                    "The second suspension used the wrong count or hold window");
            send(user, input(user, ability, held, Action.SWIFT));
            Snapshot finalSegment = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(finalSegment != null && finalSegment.segmentOrdinal() == 3
                            && finalSegment.normalAction() == Action.FINAL_CANCEL
                            && KingCrimsonEraseFixture.state(user).eraseLengthTicks() == finalLength,
                    "The last Swift segment did not re-enter with the saved time and restore the original Cancel");
            naturalExpiry[0] = user.level().getGameTime() + finalLength;
            int totalUsed = firstUsed[0] + secondUsed + finalLength;
            int expectedBase = power.getAbilityCooldownShare(totalUsed);
            int expected = expectedBase + settings.extraCooldownTicks().getFirst() + settings.extraCooldownTicks().get(1);
            int cooldownSets = power.getAbilityCooldownSets(ERASE);
            int stepSets = power.getAbilityCooldownSets(STEP);
            int packets = listener.sentCount();
            helper.runAfterDelay(finalLength - 1, () -> fixture.guarded(() ->
                    helper.assertTrue(KingCrimsonEraseFixture.erasing(user) && power.getAbilityCooldown(ERASE) == 0,
                            "The final Swift segment ended before spending its saved time")));
            helper.runAfterDelay(finalLength + 1, () -> fixture.guarded(() -> {
                helper.assertTrue(ability.temporalSuspensionSnapshot(user) == null && !KingCrimsonEraseFixture.erasing(user)
                                && !user.hasEffect(KingCrimsonAddon.TIME_ERASE) && fixture.decoys(user).isEmpty(),
                        "The final Swift segment did not clear its native and suspended state on expiration");
                int cooldown = power.getAbilityCooldownTotal(ERASE);
                int step = power.getAbilityCooldownTotal(STEP);
                int expectedStep = linkedCooldown(expected);
                helper.assertTrue(cooldown == expected && step == expectedStep,
                        "Natural expiry after " + firstUsed[0] + " + " + secondUsed + " + " + finalLength
                                + " active ticks set Erase/Step cooldowns " + cooldown + "/" + step
                                + ", expected " + expected + "/" + expectedStep);
                helper.assertTrue(expiryRefund[0] == 0.0F,
                        "Spending the full startup duration should refund 0 stamina, got " + expiryRefund[0]);
                float settledStamina = power.getStamina();
                send(user, input(user, ability, finalSegment, Action.FINAL_CANCEL));
                helper.assertTrue(power.getAbilityCooldownSets(ERASE) == cooldownSets + 1
                                && power.getAbilityCooldownSets(STEP) == stepSets + 1
                                && power.getStamina() == settledStamina && endSounds(user, packets) == 1,
                        "Natural expiration and a stale Cancel did not produce exactly one settlement");
                listenerMustShow(helper, user, Phase.IDLE);
                fixture.succeed();
            }));
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 720, batch = "kc_erase_surcharge_slow")
    public static void swiftSurchargeAndLinkedStepUseServerTicksAtHalfSpeed(GameTestHelper helper) {
        checkSurchargeClock(helper, SLOW_COOLDOWN_TAG, 0.5F);
    }

    @GameTest(template = "empty", timeoutTicks = 360, batch = "kc_erase_surcharge_fast")
    public static void swiftSurchargeAndLinkedStepUseServerTicksAtDoubleSpeed(GameTestHelper helper) {
        checkSurchargeClock(helper, FAST_COOLDOWN_TAG, 2.0F);
    }

    private static void checkSurchargeClock(GameTestHelper helper, String rateTag, float expectedRate) {
        registerSurchargeTimeRates();
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(16, 8);
        fixture.guarded(() -> configureDynamicErase(fixture));
        Settings settings = KingCrimsonConfig.timeEraseSuspensionSettings();
        ServerPlayer[] users = new ServerPlayer[3];
        long[] settledAt = {-1L, -1L, -1L};
        long[] eraseReady = {-1L, -1L, -1L};
        long[] stepReady = {-1L, -1L, -1L};
        float[] measuredRate = {Float.NaN};
        int[] matchedUsed = {0};
        int[] firstSegmentUsed = {0};
        for (int i = 0; i < users.length; i++) {
            users[i] = fixture.player("kc-tail-" + i, 2.5D + i * 4.0D, 2.0D, 2.5D);
            fixture.kingCrimson(users[i], 4);
            pressFull(fixture, helper, users[i]);
        }

        int firstSuspend = 5 + settings.openerTicks();
        int pause = 2;
        int matchedEnd = firstSuspend + 7;
        helper.runAfterDelay(firstSuspend, () -> fixture.guarded(() -> {
            ServerPlayer twice = users[2];
            KingCrimsonTimeEraseAbility ability = ability(StandPower.get(twice));
            firstSegmentUsed[0] = KingCrimsonEraseFixture.state(twice).elapsedWorldTicks(twice.level().getGameTime());
            pressTemporaryCancel(twice, ability, ability.temporalSuspensionSnapshot(twice));
            listenerMustShow(helper, twice, Phase.SUSPENDED);
        }));
        helper.runAfterDelay(firstSuspend + pause, () -> fixture.guarded(() -> {
            ServerPlayer twice = users[2];
            KingCrimsonTimeEraseAbility ability = ability(StandPower.get(twice));
            send(twice, input(twice, ability, ability.temporalSuspensionSnapshot(twice), Action.SWIFT));
            listenerMustShow(helper, twice, Phase.ACTIVE);
        }));
        helper.runAfterDelay(matchedEnd, () -> fixture.guarded(() -> {
            matchedUsed[0] = KingCrimsonEraseFixture.state(users[0]).elapsedWorldTicks(users[0].level().getGameTime());
            for (int count = 0; count <= 1; count++) {
                settledAt[count] = settleClockSample(fixture, helper, users[count], settings, count, 0,
                        matchedUsed[0], rateTag, expectedRate);
            }
        }));
        helper.runAfterDelay(matchedEnd + pause, () -> fixture.guarded(() ->
                settledAt[2] = settleClockSample(fixture, helper, users[2], settings, 2, firstSegmentUsed[0],
                        matchedUsed[0], rateTag, expectedRate)));

        helper.onEachTick(() -> fixture.guarded(() -> {
            for (int i = 0; i < users.length; i++) {
                if (settledAt[i] < 0) {
                    continue;
                }
                StandPower power = StandPower.get(users[i]);
                long cooldownAge = users[i].level().getGameTime() - settledAt[i];
                if (i == 0 && cooldownAge == 2) {
                    measuredRate[0] = (power.getAbilityCooldownTotal(ERASE) - power.getAbilityCooldown(ERASE)) / 2.0F;
                    helper.assertTrue(measuredRate[0] == expectedRate,
                            "The Erase cooldown advanced " + measuredRate[0] + " steps per server tick, expected " + expectedRate);
                }
                if (eraseReady[i] < 0 && !power.isAbilityOnCooldown(ERASE)) {
                    eraseReady[i] = cooldownAge;
                }
                if (stepReady[i] < 0 && !power.isAbilityOnCooldown(STEP)) {
                    stepReady[i] = cooldownAge;
                }
            }
            if (eraseReady[0] < 0 || eraseReady[1] < 0 || eraseReady[2] < 0
                    || stepReady[0] < 0 || stepReady[1] < 0 || stepReady[2] < 0) {
                return;
            }
            int base = StandPower.get(users[0]).getAbilityCooldownShare(matchedUsed[0]);
            int eraseBaseWait = (int) Math.ceil(base / expectedRate);
            int stepBaseWait = (int) Math.ceil(linkedCooldown(base) / expectedRate);
            helper.assertTrue(eraseReady[0] == eraseBaseWait && stepReady[0] == stepBaseWait,
                    "At rate " + expectedRate + " the unsuspended Erase/Step became ready after " + eraseReady[0]
                            + "/" + stepReady[0] + " server ticks, expected " + eraseBaseWait + "/" + stepBaseWait);
            int surcharge = 0;
            for (int count = 1; count <= 2; count++) {
                surcharge += settings.extraCooldownTicks().get(count - 1);
                long addedErase = eraseReady[count] - eraseReady[0];
                long addedStep = stepReady[count] - stepReady[0];
                int linkedTail = linkedCooldown(base + surcharge) - linkedCooldown(base);
                helper.assertTrue(addedErase == surcharge && addedStep == linkedTail,
                        "At rate " + expectedRate + " with " + count + " suspensions, Erase/Step waited "
                                + addedErase + "/" + addedStep + " additional server ticks, expected "
                                + surcharge + "/" + linkedTail);
            }
            LogUtils.getLogger().info("KC Swift cooldowns: measured rate {}, active ticks {}, ready after 0/1/2 suspensions in server ticks: Erase {}, Step {}",
                    measuredRate[0], matchedUsed[0], Arrays.toString(eraseReady), Arrays.toString(stepReady));
            fixture.succeed();
        }));
        int maxBase = StandPower.get(users[0]).getAbilityCooldownShare(FULL_ERASE_TICKS);
        int maxWait = (int) Math.ceil(maxBase / expectedRate)
                + settings.extraCooldownTicks().getFirst() + settings.extraCooldownTicks().get(1);
        helper.runAfterDelay(matchedEnd + pause + maxWait + 2, () -> fixture.guarded(() ->
                helper.fail("A settled Erase or Step failed to become ready by its longest expected server wait")));
    }

    private static long settleClockSample(KingCrimsonEraseFixture fixture, GameTestHelper helper, ServerPlayer user,
            Settings settings, int suspensions, int alreadyUsed, int matchedUsed, String rateTag, float expectedRate) {
        StandPower power = StandPower.get(user);
        KingCrimsonTimeEraseAbility ability = ability(power);
        var state = KingCrimsonEraseFixture.state(user);
        long now = user.level().getGameTime();
        int used = alreadyUsed + state.elapsedWorldTicks(now);
        helper.assertTrue(state.isErasing(now) && used == matchedUsed && used > COOLDOWN_FLOOR
                        && used < FULL_ERASE_TICKS && (suspensions != 2 || alreadyUsed > 0 && used > alreadyUsed),
                "Setup: each sample needs the same elapsed Time Erase and the last sample needs two active segments");

        int shortest = TimeStopLearning.getReleasedTimeStopTicks(FULL_ERASE_TICKS,
                TimeStopLearning.MIN_RELEASE_TIME_STOP_TICKS, KingCrimsonTimeEraseAbility.CHARGE_TICKS);
        float charged = power.getStaminaCostShare(StandStaminaCostFactors.apply(ability, power,
                KingCrimsonPhase5Spec.TIME_ERASE_ACTIVATION_STAMINA, false));
        float refundable = charged - charged * shortest / FULL_ERASE_TICKS;
        float expectedRefund = refundable * (FULL_ERASE_TICKS - used) / FULL_ERASE_TICKS;
        float stamina = power.getStamina();
        int cooldownSets = power.getAbilityCooldownSets(ERASE);
        int stepSets = power.getAbilityCooldownSets(STEP);
        user.addTag(rateTag);
        float ownRate = SLOW_COOLDOWN_TAG.equals(rateTag) ? 0.5F : 1.0F;
        helper.assertTrue(EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, user) == 2.0F
                        && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, user) == ownRate
                        && EntityTimeRates.standRate(EntityTimeRates.Channel.STAND_ACTIONS, user) == expectedRate,
                "Setup: the player's effective Stand cooldown rate must be " + expectedRate);
        if (suspensions == 0) {
            send(user, input(user, ability, ability.temporalSuspensionSnapshot(user), Action.FINAL_CANCEL));
        } else {
            pressTemporaryCancel(user, ability, ability.temporalSuspensionSnapshot(user));
            Snapshot held = ability.temporalSuspensionSnapshot(user);
            helper.assertTrue(held != null && held.phase() == Phase.SUSPENDED && held.suspensionsUsed() == suspensions,
                    "The timed sample did not suspend");
            fixture.variationKey(user, true);
            send(user, input(user, ability, held, Action.FINAL_CANCEL));
            fixture.variationKey(user, false);
        }
        int surcharge = 0;
        for (int count = 0; count < suspensions; count++) {
            surcharge += settings.extraCooldownTicks().get(count);
        }
        int expected = power.getAbilityCooldownShare(used) + surcharge;
        int cooldown = power.getAbilityCooldown(ERASE);
        int step = power.getAbilityCooldown(STEP);
        helper.assertTrue(ability.temporalSuspensionSnapshot(user) == null && cooldown == expected
                        && step == linkedCooldown(expected) && power.getAbilityCooldownSets(STEP) == stepSets + 1
                        && power.getAbilityCooldownSets(ERASE) == cooldownSets + 1,
                "Settlement at rate " + expectedRate + " with " + suspensions
                        + " suspensions produced Erase/Step " + cooldown + "/" + step + ", expected "
                        + expected + "/" + linkedCooldown(expected));
        float refund = power.getStamina() - stamina;
        helper.assertTrue(expectedRefund > 0.0F && Math.abs(refund - expectedRefund) < 0.01F,
                "Ending after " + used + " active ticks refunded " + refund + " stamina, expected " + expectedRefund);
        return now;
    }

    private static int linkedCooldown(int eraseCooldown) {
        return Math.round(eraseCooldown * KingCrimsonPhase5Spec.TIME_ERASE_STEP_COOLDOWN_SHARE);
    }

    // Providers cannot be removed. These answers are limited to the tagged test players.
    private static synchronized void registerSurchargeTimeRates() {
        if (timeRateProviderRegistered) {
            return;
        }
        EntityTimeRates.register(KingCrimsonAddon.id("gametest_swift_cooldown"), (entity, channel) -> {
            boolean slow = entity.getTags().contains(SLOW_COOLDOWN_TAG);
            if (channel == EntityTimeRates.Channel.STAND_ACTIONS && (slow || entity.getTags().contains(FAST_COOLDOWN_TAG))) {
                return 2.0F;
            }
            return channel == EntityTimeRates.Channel.BEING && slow ? 0.5F : EntityTimeRates.NO_RATE;
        });
        timeRateProviderRegistered = true;
    }

    @GameTest(template = "empty", timeoutTicks = 280, batch = "kc_erase_hold_expiry")
    public static void skipAndPassiveEraseLeaveTheHoldAndItsDeadlineAlone(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(12, 12);
        ServerPlayer user = fixture.player("kc-suspension-expiry", 2.5D, 2.0D, 2.5D);
        StandPower power = fixture.kingCrimson(user, 4);
        KingCrimsonTimeEraseAbility ability = ability(power);
        var settings = KingCrimsonConfig.timeEraseSuspensionSettings();
        pressFull(fixture, helper, user);
        int suspend = 5 + settings.openerTicks();
        long[] session = {0L};
        helper.runAfterDelay(suspend, () -> fixture.guarded(() -> {
            pressTemporaryCancel(user, ability, ability.temporalSuspensionSnapshot(user));
            Snapshot held = ability.temporalSuspensionSnapshot(user);
            session[0] = held.sessionId();
            helper.assertTrue(!KingCrimsonTimeEraseStepService.step(user) && KingCrimsonTemporalStateService.beginTimeSkip(user),
                    "A held erase allowed linked Step or blocked Time Skip");
            send(user, input(user, ability, held, Action.SWIFT));
            helper.assertTrue(ability.temporalSuspensionSnapshot(user).sessionId() == session[0]
                            && KingCrimsonEraseFixture.state(user).isSkipping(user.level().getGameTime()),
                    "Swift displaced a Time Skip or lost its reservation");
        }));
        helper.runAfterDelay(suspend + KingCrimsonPhase5Spec.TIME_SKIP_INVULNERABLE_TICKS + 2, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(user, EraseKind.REFLEX),
                    "The held erase blocked a reflex erase");
            Snapshot held = ability.temporalSuspensionSnapshot(user);
            send(user, input(user, ability, held, Action.SWIFT));
            helper.assertTrue(held.sessionId() == session[0] && KingCrimsonEraseFixture.state(user).eraseKind() == EraseKind.REFLEX
                            && ability.temporalSuspensionSnapshot(user).phase() == Phase.SUSPENDED
                            && power.getAbilityCooldown(ERASE) == 0,
                    "The reflex erase was displaced or settled the held activation");
            KingCrimsonTemporalStateService.terminateOnInteraction(user);
            helper.assertTrue(ability.temporalSuspensionSnapshot(user).sessionId() == session[0],
                    "Ending the reflex erase consumed the separate reservation");
        }));
        helper.runAfterDelay(suspend + settings.holdWindowTicks().getFirst() + 1, () -> fixture.guarded(() -> {
            helper.assertTrue(ability.temporalSuspensionSnapshot(user) == null && power.getAbilityCooldown(ERASE) > 0,
                    "The hold did not expire on the server's original deadline");
            listenerMustShow(helper, user, Phase.IDLE);
            fixture.succeed();
        }));
    }

    @GameTest(template = "empty", timeoutTicks = 240, batch = "kc_erase_suspension_invalidation")
    public static void variationRecallAndHostileSwiftVetoClearOnlyTheirReservation(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(20, 8);
        ServerPlayer cancelled = fixture.player("kc-suspend-cancel", 2.5D, 2.0D, 2.5D);
        ServerPlayer recalled = fixture.player("kc-suspend-recall", 6.5D, 2.0D, 2.5D);
        ServerPlayer vetoed = fixture.player("kc-suspend-veto", 10.5D, 2.0D, 2.5D);
        ServerPlayer retrying = fixture.player("kc-suspend-retry", 14.5D, 2.0D, 2.5D);
        int[] hostileAnswers = {0};
        int[] retryAttempts = {0};
        boolean[] denyRetry = {true};
        Consumer<TimeEraseStartEvent> veto = event -> {
            if (!event.isSwiftReentry()) {
                return;
            }
            if (event.getEraser() == vetoed) {
                hostileAnswers[0]++;
                event.rejectHostile();
            } else if (event.getEraser() == retrying) {
                retryAttempts[0]++;
                if (denyRetry[0]) {
                    event.setCanceled(true);
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TimeEraseStartEvent.class, veto);
        fixture.onClose(() -> NeoForge.EVENT_BUS.unregister(veto));
        ServerPlayer[] users = {cancelled, recalled, vetoed, retrying};
        for (ServerPlayer user : users) {
            fixture.kingCrimson(user, 4);
            pressFull(fixture, helper, user);
        }
        int suspend = 5 + KingCrimsonConfig.timeEraseSuspensionSettings().openerTicks();
        Snapshot[] originalRetryHold = {null};
        helper.runAfterDelay(suspend, () -> fixture.guarded(() -> {
            for (ServerPlayer user : users) {
                KingCrimsonTimeEraseAbility ability = ability(StandPower.get(user));
                pressTemporaryCancel(user, ability, ability.temporalSuspensionSnapshot(user));
                listenerMustShow(helper, user, Phase.SUSPENDED);
            }
            originalRetryHold[0] = ability(StandPower.get(retrying)).temporalSuspensionSnapshot(retrying);
            for (ServerPlayer user : new ServerPlayer[] {cancelled, recalled, vetoed}) {
                StandPower power = StandPower.get(user);
                KingCrimsonTimeEraseAbility ability = ability(power);
                Snapshot held = ability.temporalSuspensionSnapshot(user);
                int packets = KingCrimsonEraseFixture.listener(user).sentCount();
                int cooldownSets = power.getAbilityCooldownSets(ERASE);
                float stamina = power.getStamina();
                if (user == cancelled) {
                    fixture.variationKey(user, true);
                    send(user, input(user, ability, held, Action.FINAL_CANCEL));
                    fixture.variationKey(user, false);
                } else if (user == recalled) {
                    KingCrimsonAddon.KING_CRIMSON.get().unsummon(user, power);
                } else {
                    send(user, input(user, ability, held, Action.SWIFT));
                }
                int cooldown = power.getAbilityCooldown(ERASE);
                send(user, input(user, ability, held, Action.SWIFT));
                helper.assertTrue(ability.temporalSuspensionSnapshot(user) == null && cooldown > 0
                                && cooldown == power.getAbilityCooldown(ERASE) && !KingCrimsonEraseFixture.erasing(user)
                                && power.getAbilityCooldownSets(ERASE) == cooldownSets + 1 && endSounds(user, packets) == 0,
                        "Final settlement re-entered, charged twice or replayed the segment's exit for " + user.getScoreboardName());
                if (user == vetoed) {
                    helper.assertTrue(hostileAnswers[0] == 1 && power.getStamina() == stamina,
                            "Hostile nullification did not withhold the startup refund or accepted a stale Swift");
                }
                listenerMustShow(helper, user, Phase.IDLE);
            }
        }));
        helper.runAfterDelay(suspend + 3, () -> fixture.guarded(() -> {
            StandPower power = StandPower.get(retrying);
            KingCrimsonTimeEraseAbility ability = ability(power);
            Snapshot before = ability.temporalSuspensionSnapshot(retrying);
            assertSameHold(helper, originalRetryHold[0], before);
            float stamina = power.getStamina();
            int cooldownSets = power.getAbilityCooldownSets(ERASE);
            send(retrying, input(retrying, ability, before, Action.SWIFT));
            Snapshot after = ability.temporalSuspensionSnapshot(retrying);
            assertSameHold(helper, originalRetryHold[0], after);
            helper.assertTrue(retryAttempts[0] == 1 && !KingCrimsonEraseFixture.erasing(retrying)
                            && power.getStamina() == stamina && power.getAbilityCooldownSets(ERASE) == cooldownSets,
                    "A retryable veto started or settled the reserved erase");
            denyRetry[0] = false;
        }));
        helper.runAfterDelay(suspend + 6, () -> fixture.guarded(() -> {
            StandPower power = StandPower.get(retrying);
            KingCrimsonTimeEraseAbility ability = ability(power);
            Snapshot held = ability.temporalSuspensionSnapshot(retrying);
            assertSameHold(helper, originalRetryHold[0], held);
            float stamina = power.getStamina();
            send(retrying, input(retrying, ability, held, Action.SWIFT));
            Snapshot swift = ability.temporalSuspensionSnapshot(retrying);
            helper.assertTrue(retryAttempts[0] == 2 && swift != null && swift.phase() == Phase.ACTIVE
                            && swift.sessionId() == held.sessionId() && swift.segmentOrdinal() == held.segmentOrdinal() + 1
                            && KingCrimsonEraseFixture.state(retrying).eraseLengthTicks() == held.storedDurationTicks()
                            && power.getStamina() == stamina && power.getAbilityCooldown(ERASE) == 0,
                    "Clearing a retryable veto did not reopen the same erase for its remaining time");
            fixture.succeed();
        }));
    }

    // Data loaded in place, as Mandom's rewind loads it, brings the user's Stand power as a new object.
    @GameTest(template = "empty", timeoutTicks = 240, batch = "kc_erase_suspension_loaded")
    public static void dataLoadedInPlaceKeepsAnOlderEraseAndEndsAHeldOneBegunSince(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(14, 8);
        ServerPlayer running = fixture.player("kc-loaded-running", 2.5D, 2.0D, 2.5D);
        ServerPlayer held = fixture.player("kc-loaded-held", 8.5D, 2.0D, 2.5D);
        for (ServerPlayer user : new ServerPlayer[] {running, held}) {
            fixture.kingCrimson(user, 4);
            pressFull(fixture, helper, user);
        }
        // His first tick would give him the state; a save has none before that.
        helper.assertTrue(KingCrimsonEraseFixture.state(held).isIdle(), "Setup: the user is in an erase already");
        CompoundTag before = held.saveWithoutId(new CompoundTag());
        CompoundTag[] inside = {null};
        long[] session = {0L};
        int suspend = 5 + KingCrimsonConfig.timeEraseSuspensionSettings().openerTicks();
        helper.runAfterDelay(suspend - 1, () -> fixture.guarded(() -> inside[0] = running.saveWithoutId(new CompoundTag())));
        helper.runAfterDelay(suspend, () -> fixture.guarded(() -> {
            StandPower old = StandPower.get(running);
            session[0] = ability(old).temporalSuspensionSnapshot(running).sessionId();
            var stand = old.getSummonedStand();
            running.load(inside[0]);
            StandPower.get(running).setSummonedStand(stand);
            helper.assertTrue(StandPower.get(running) != old, "Setup: the data did not bring another Stand power");

            KingCrimsonTimeEraseAbility ability = ability(StandPower.get(held));
            pressTemporaryCancel(held, ability, ability.temporalSuspensionSnapshot(held));
            listenerMustShow(helper, held, Phase.SUSPENDED);
            held.load(before);
        }));
        helper.runAfterDelay(suspend + 2, () -> fixture.guarded(() -> {
            StandPower power = StandPower.get(running);
            KingCrimsonTimeEraseAbility ability = ability(power);
            Snapshot active = ability.temporalSuspensionSnapshot(running);
            helper.assertTrue(KingCrimsonEraseFixture.erasing(running) && active != null && active.phase() == Phase.ACTIVE
                            && active.sessionId() == session[0],
                    "The running erase ended because the user's Stand power is a new object");
            pressTemporaryCancel(running, ability, active);
            Snapshot hold = ability.temporalSuspensionSnapshot(running);
            helper.assertTrue(hold != null && hold.phase() == Phase.SUSPENDED, "The erase could not be suspended any more");

            helper.assertTrue(ability(StandPower.get(held)).temporalSuspensionSnapshot(held) == null,
                    "A held erase outlived the data from before it");
            listenerMustShow(helper, held, Phase.IDLE);

            // The data are from the segment that has just been broken off, so the erase is older than they are; held long
            // enough, what they say of its end has passed.
            var stand = power.getSummonedStand();
            CompoundTag erase = inside[0].getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
                    .getCompound(KingCrimsonAddon.id("temporal_state").toString());
            helper.assertTrue(erase.contains("ExpiresAt"), "Setup: the data hold no erase");
            erase.putLong("ExpiresAt", running.level().getGameTime());
            running.load(inside[0]);
            // his own tick comes before the end of the server's, where the loaded state is wound up
            KingCrimsonTemporalStateService.tick(running);
            StandPower.get(running).setSummonedStand(stand);
        }));
        helper.runAfterDelay(suspend + 4, () -> fixture.guarded(() -> {
            StandPower power = StandPower.get(running);
            KingCrimsonTimeEraseAbility ability = ability(power);
            Snapshot hold = ability.temporalSuspensionSnapshot(running);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(running) && !running.hasEffect(KingCrimsonAddon.TIME_ERASE)
                            && hold != null && hold.phase() == Phase.SUSPENDED && hold.sessionId() == session[0],
                    "Data from inside a held erase did not leave it held: " + hold);
            send(running, input(running, ability, hold, Action.SWIFT));
            helper.assertTrue(KingCrimsonEraseFixture.erasing(running), "The suspended erase did not go on");
            KingCrimsonTemporalStateService.terminate(running);
            helper.assertTrue(power.getAbilityCooldown(ERASE) > 0, "The erase was not settled on the power the user has now");
            fixture.succeed();
        }));
    }

    /** Return to Zero and the rewinds of a whole world or of an area make their players anew, and then load what they had. */
    @GameTest(template = "empty", timeoutTicks = 120, batch = "kc_erase_made_anew")
    public static void aPlayerMadeAnewTakesUpOnlyTheEraseThatStillRan(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.guarded(() -> {
            fixture.floor(14, 8);
            ServerPlayer[] users = {rewindPlayer(helper, fixture, "kc-anew-ran", 2.5D), rewindPlayer(helper, fixture, "kc-anew-over", 8.5D)};
            CompoundTag[] inside = new CompoundTag[2];
            for (ServerPlayer user : users) {
                fixture.kingCrimson(user, 4);
            }
            helper.runAfterDelay(4, () -> fixture.guarded(() -> {
                for (int i = 0; i < users.length; i++) {
                    helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(users[i]), "Setup: the erase did not begin");
                    inside[i] = users[i].saveWithoutId(new CompoundTag());
                }
            }));
            helper.runAfterDelay(8, () -> fixture.guarded(() -> {
                KingCrimsonTemporalStateService.terminate(users[1]);
                for (int i = 0; i < users.length; i++) {
                    users[i] = helper.getLevel().getServer().getPlayerList()
                            .respawn(users[i], true, Entity.RemovalReason.CHANGED_DIMENSION);
                    users[i].connection.player = users[i];
                    users[i].load(inside[i]);
                    helper.assertTrue(KingCrimsonEraseFixture.erasing(users[i]), "Setup: the data hold no erase");
                }
            }));
            helper.runAfterDelay(11, () -> fixture.guarded(() -> {
                helper.assertTrue(KingCrimsonEraseFixture.erasing(users[0]) && users[0].hasEffect(KingCrimsonAddon.TIME_ERASE),
                        "The erase that ran until its user was made anew did not go on");
                helper.assertTrue(!KingCrimsonEraseFixture.erasing(users[1]) && !users[1].hasEffect(KingCrimsonAddon.TIME_ERASE),
                        "An erase that was over came back as its user was made anew");
                KingCrimsonTemporalStateService.terminate(users[0]);
                fixture.succeed();
            }));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 240, batch = "kc_bites_the_dust_rewind")
    public static void bitesTheDustKeepsExcludedActiveAndHeldErases(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.guarded(() -> {
            fixture.floor(18, 8);
            configureDynamicErase(fixture);
            ServerLevel level = helper.getLevel();
            MinecraftServer server = level.getServer();
            ServerPlayer owner = rewindPlayer(helper, fixture, "kc-rewind-owner", 1.5D);
            ServerPlayer active = rewindPlayer(helper, fixture, "kc-rewind-active", 5.5D);
            ServerPlayer held = rewindPlayer(helper, fixture, "kc-rewind-held", 9.5D);
            // Keep this control out of the player list so it reaches the listener with its post-mark state intact.
            ServerPlayer control = fixture.player("kc-rewind-control", 13.5D, 2.0D, 2.5D);
            KingCrimsonTimeEraseAbility activeAbility = ability(fixture.kingCrimson(active, 4));
            KingCrimsonTimeEraseAbility heldAbility = ability(fixture.kingCrimson(held, 4));
            KingCrimsonTimeEraseAbility controlAbility = ability(fixture.kingCrimson(control, 4));
            List<ServerPlayer> erasers = List.of(active, held, control);
            BlockPos marker = helper.absolutePos(new BlockPos(3, 1, 5));
            ResourceLocation source = ResourceLocation.fromNamespaceAndPath("rotp_zkq", "bites_the_dust");

            // Give the chunk map a tick to put the mock players' view in range of the mark.
            helper.runAfterDelay(2, () -> fixture.guarded(() -> {
                var opened = WorldHistory.openWholeWorld(server,
                        WholeWorldRequest.of(source, owner.getUUID())
                                .withRange(WholeWorldRequest.Range.NEAR_PLAYERS)
                                .keepSavedData("rotp_zkq-bites_the_dust_victim_index"));
                helper.assertTrue(opened.opened(), "Setup: Bites the Dust's mark was refused: " + opened.refusal());
                var session = opened.session();
                fixture.onClose(session::close);

                helper.runAfterDelay(2, () -> fixture.guarded(() -> {
                    helper.assertTrue(session.state() == HistorySession.State.OPEN
                                    && session.reaches(level.dimension(), new ChunkPos(marker)),
                            "Setup: the mark did not sample the players' view");
                    level.setBlockAndUpdate(marker, Blocks.GOLD_BLOCK.defaultBlockState());
                    for (ServerPlayer eraser : erasers) {
                        helper.assertTrue(fixture.startFullErase(eraser).isActionSuccess,
                                "Setup: full Time Erase charge was refused for " + eraser.getScoreboardName());
                    }
                }));
                helper.runAfterDelay(5, () -> fixture.guarded(() ->
                        erasers.forEach(eraser -> fixture.release(eraser, KingCrimsonEraseFixture.ERASE_KEY))));

                int suspendAt = 6 + KingCrimsonConfig.timeEraseSuspensionSettings().openerTicks();
                helper.runAfterDelay(suspendAt, () -> fixture.guarded(() -> {
                    long mark = session.markGameTime();
                    helper.assertTrue(erasers.stream().allMatch(eraser -> KingCrimsonEraseFixture.erasing(eraser)
                                    && KingCrimsonEraseFixture.state(eraser).startedAt() > mark),
                            "Setup: each Time Erase must be active and newer than Bites the Dust's mark");
                    Snapshot toSuspend = heldAbility.temporalSuspensionSnapshot(held);
                    helper.assertTrue(toSuspend != null && toSuspend.variationAction() == Action.TEMP_CANCEL,
                            "Setup: the fully charged erase did not unlock Temporary Cancel");
                    pressTemporaryCancel(held, heldAbility, toSuspend);
                    Snapshot reservation = heldAbility.temporalSuspensionSnapshot(held);
                    helper.assertTrue(reservation != null && reservation.phase() == Phase.SUSPENDED
                                    && reservation.storedDurationTicks() == toSuspend.activeDurationTicksRemaining()
                                    && reservation.storedDurationTicks() > 0,
                            "Setup: Temporary Cancel did not save the active erase's exact remainder");

                    boolean[] checked = {false};
                    RuntimeException[] failure = {null};
                    var request = new RewindRequest(Set.of(active.getUUID(), held.getUUID()), owner.getUUID());
                    helper.assertTrue(WorldHistory.runAtSafePoint(server, () -> {
                        try {
                            Snapshot before = activeAbility.temporalSuspensionSnapshot(active);
                            Snapshot heldBefore = heldAbility.temporalSuspensionSnapshot(held);
                            helper.assertTrue(before != null && before.activeDurationTicksRemaining() > 0
                                            && heldBefore != null && heldBefore.holdTicksRemaining() > 1,
                                    "Setup: both excluded erases must have remaining time at the safe point");
                            var rewind = session.prepareRewind(request);
                            helper.assertTrue(rewind.ready(), "Bites the Dust's rewind was refused: " + rewind.refusal());
                            helper.assertTrue(rewind.run() && rewind.summary().blocksRestored() > 0
                                            && level.getBlockState(marker).is(Blocks.STONE),
                                    "Bites the Dust did not apply the mark to the changed block");
                            helper.assertTrue(!KingCrimsonEraseFixture.erasing(control)
                                            && !control.hasEffect(KingCrimsonAddon.TIME_ERASE)
                                            && controlAbility.temporalSuspensionSnapshot(control) == null,
                                    "The unexcluded post-mark erase survived the rewind");
                            Snapshot after = activeAbility.temporalSuspensionSnapshot(active);
                            Snapshot heldAfter = heldAbility.temporalSuspensionSnapshot(held);
                            helper.assertTrue(before.equals(after) && heldBefore.equals(heldAfter)
                                            && KingCrimsonEraseFixture.erasing(active)
                                            && active.hasEffect(KingCrimsonAddon.TIME_ERASE),
                                    "Bites the Dust changed excluded Time Erase at the landing. Running ticks: "
                                            + before.activeDurationTicksRemaining() + " -> "
                                            + (after != null ? after.activeDurationTicksRemaining() : 0)
                                            + ", reserved ticks: " + heldBefore.storedDurationTicks() + " -> "
                                            + (heldAfter != null ? heldAfter.storedDurationTicks() : 0));
                        } catch (RuntimeException error) {
                            failure[0] = error;
                        }
                        checked[0] = true;
                    }), "The server did not queue Bites the Dust's rewind");

                    helper.runAfterDelay(1, () -> fixture.guarded(() -> {
                        helper.assertTrue(checked[0], "Bites the Dust's rewind did not reach the safe point");
                        if (failure[0] != null) {
                            throw failure[0];
                        }
                        Snapshot after = heldAbility.temporalSuspensionSnapshot(held);
                        helper.assertTrue(after != null && after.phase() == Phase.SUSPENDED,
                                "The excluded reservation disappeared on the tick after the rewind");
                        send(held, input(held, heldAbility, after, Action.SWIFT));
                        Snapshot swift = heldAbility.temporalSuspensionSnapshot(held);
                        helper.assertTrue(swift != null && swift.phase() == Phase.ACTIVE
                                        && swift.sessionId() == reservation.sessionId()
                                        && swift.segmentOrdinal() == reservation.segmentOrdinal() + 1
                                        && swift.activeDurationTicksRemaining() == reservation.storedDurationTicks()
                                        && KingCrimsonEraseFixture.state(held).isSwiftErase(),
                                "Swift did not reopen the same reservation for exactly its saved duration");
                        fixture.succeed();
                    }));
                }));
            }));
        });
    }

    private static ServerPlayer rewindPlayer(GameTestHelper helper, KingCrimsonEraseFixture fixture, String name,
            double x) {
        ServerPlayer seed = fixture.player(name, x, 2.0D, 2.5D);
        var level = helper.getLevel();
        var server = level.getServer();
        var playerList = server.getPlayerList();
        // Keep the fixture's silent connection while giving whole-world history a player it can actually sample.
        ServerPlayer player = playerList.respawn(seed, true, Entity.RemovalReason.CHANGED_DIMENSION);
        player.connection.player = player;
        fixture.onClose(() -> {
            var uuid = player.getUUID();
            ServerPlayer online = playerList.getPlayer(uuid);
            if (online != null) {
                playerList.remove(online);
            }
            Path data = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            try {
                for (Path file : List.of(data.resolve(uuid + ".dat"), data.resolve(uuid + ".dat_old"),
                        server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(uuid + ".json"),
                        server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(uuid + ".json"))) {
                    Files.deleteIfExists(file);
                }
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
        });
        Vec3 at = helper.absoluteVec(new Vec3(x, 2.0D, 2.5D));
        player.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
        player.setNoGravity(true);
        helper.onEachTick(() -> {
            if (!player.isRemoved() && !player.hasDisconnected()) {
                player.doTick();
            }
        });
        return player;
    }

    private static void assertSameHold(GameTestHelper helper, Snapshot original, Snapshot current) {
        helper.assertTrue(current != null && current.phase() == Phase.SUSPENDED
                        && current.sessionId() == original.sessionId() && current.revision() == original.revision()
                        && current.segmentOrdinal() == original.segmentOrdinal()
                        && current.storedDurationTicks() == original.storedDurationTicks()
                        && current.holdTicksRemaining() < original.holdTicksRemaining()
                        && current.serverGameTick() + current.holdTicksRemaining()
                                == original.serverGameTick() + original.holdTicksRemaining(),
                "A retryable Swift veto changed the reservation or its original deadline");
    }

    private static void configureDynamicErase(KingCrimsonEraseFixture fixture) {
        boolean dynamic = KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN.get();
        double multiplier = KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN_MULTIPLIER.get();
        int floor = KingCrimsonConfig.TIME_ERASE_DYNAMIC_MINIMUM_COOLDOWN.get();
        int maxSeconds = KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.get();
        fixture.onClose(() -> {
            KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(maxSeconds);
            KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN.set(dynamic);
            KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN_MULTIPLIER.set(multiplier);
            KingCrimsonConfig.TIME_ERASE_DYNAMIC_MINIMUM_COOLDOWN.set(floor);
        });
        KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(FULL_ERASE_TICKS / 20);
        KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN.set(true);
        KingCrimsonConfig.TIME_ERASE_DYNAMIC_COOLDOWN_MULTIPLIER.set(1.0D);
        KingCrimsonConfig.TIME_ERASE_DYNAMIC_MINIMUM_COOLDOWN.set(COOLDOWN_FLOOR);
    }

    private static void pressFull(KingCrimsonEraseFixture fixture, GameTestHelper helper, ServerPlayer user) {
        helper.runAfterDelay(2, () -> fixture.guarded(() ->
                helper.assertTrue(fixture.startFullErase(user).isActionSuccess, "Full charge was refused")));
        helper.runAfterDelay(5, () -> fixture.guarded(() ->
                fixture.release(user, KingCrimsonEraseFixture.ERASE_KEY)));
    }

    private static KingCrimsonTimeEraseAbility ability(StandPower power) {
        return (KingCrimsonTimeEraseAbility) power.getAbility(ERASE);
    }

    private static ClAbilityInputPacket input(ServerPlayer user, KingCrimsonTimeEraseAbility ability,
            Snapshot shown, Action action) {
        short key = KingCrimsonEraseFixture.ERASE_KEY;
        return ClAbilityInputPacket.temporalPress(key, nextGeneration(user), ability.getAbilityId(), action,
                shown.sessionId(), shown.revision());
    }

    private static void pressTemporaryCancel(ServerPlayer user, KingCrimsonTimeEraseAbility ability, Snapshot shown) {
        StandManualInput.setServerVariationKey(user, true);
        try {
            send(user, input(user, ability, shown, Action.TEMP_CANCEL));
        } finally {
            StandManualInput.setServerVariationKey(user, false);
        }
    }

    private static long nextGeneration(ServerPlayer user) {
        return user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(KingCrimsonEraseFixture.ERASE_KEY) + 1;
    }

    private static void send(ServerPlayer user, ClAbilityInputPacket input) {
        var context = new ServerPayloadContext(user.connection, input.type().id());
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), user.registryAccess());
        try {
            var handler = new ClAbilityInputPacket.Handler(input.type().id());
            handler.encode(input, buffer);
            handler.handle(handler.decode(buffer), context);
        } finally {
            buffer.release();
        }
    }

    private static int endSounds(ServerPlayer user, int after) {
        return (int) KingCrimsonEraseFixture.listener(user).sentSince(after).stream()
                .filter(packet -> packet instanceof ClientboundSoundPacket sound
                        && sound.getSound().value() == KingCrimsonAddon.TIME_ERASE_END.get())
                .count();
    }

    private static void listenerMustShow(GameTestHelper helper, ServerPlayer user, Phase phase) {
        var packets = KingCrimsonEraseFixture.listener(user).payloads(TrTemporalSuspensionPacket.class);
        helper.assertTrue(!packets.isEmpty() && packets.getLast().snapshot().phase() == phase,
                "The owner did not receive the " + phase + " slot snapshot");
    }
}
