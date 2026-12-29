package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.temporal.TemporalSuspension.Action;
import rotp.core.api.temporal.TemporalSuspension.Phase;
import rotp.core.api.temporal.TemporalSuspension.Snapshot;
import rotp.core.api.temporal.TemporalSuspensionInput.SlotIcons;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopBehaviorPolicy;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.TrTemporalSuspensionPacket;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.network.s2c.TrTimeStopPlayerStatePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.packet.TrStandAbilityCooldownPacket;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.timestop.TimeStopCooldowns;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopTravel;
import rotp.core.subsystems.timestop.TimeStopState.SegmentPresentation;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopSuspensionGameTests {
	private static final short KEY = 143;
	private static final int TRAINED = 90;
	private static final String TIME_STOP = TimeStopLearning.TIME_STOP;
	private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
			PowerSkillUnlocks.register(JojoMod.resLoc("time_stop_suspension_gametest"));

	private TimeStopSuspensionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 170, batch = GameTestBatches.TIME_STOP)
	public static void fullChargeLocksThenTemporarilyCancelsAndSwiftsThroughPackets(GameTestHelper helper) {
		Scene scene = new Scene(helper, 41);
		Snapshot opening = scene.fullCharge();
		int opener = opening.openerTicksRemaining();
		helper.assertTrue(opening.phase() == Phase.OPENING && opening.normalAction() == Action.FINAL_CANCEL
				&& opening.variationAction() == Action.TEMP_CANCEL && opener > 1,
				"A full charge must publish Cancel normally and locked Temporary Cancel on Variation: " + opening);
		assertCancelSprites(helper, opening.normalAction(), opening.phase());
		assertTemporalSprites(helper, opening, opening.variationAction(), "temporary_cancel_locked");
		helper.assertTrue(opening.openerTotalTicks() == opener && opening.openerElapsedTicks() == 0,
				"The published opener must start at zero elapsed ticks: " + opening);
		scene.assertOwnerSnapshot(opening);
		TimeStopState.Instance initial = scene.requireInstance();
		TrTimeStopInstancePacket initialPacket = scene.nativeAdd(initial.id());
		helper.assertTrue(initialPacket.openingVisual() && initialPacket.presentation() == SegmentPresentation.FULL_OPENING,
				"Full Time Stop must keep its opening ring");
		helper.assertTrue(scene.soundCount(ModSoundEvents.JOTARO_STAR_PLATINUM_THE_WORLD.value().getLocation().toString()) == 1
				&& scene.soundCount(ModSoundEvents.STAR_PLATINUM_TIME_STOP.value().getLocation().toString()) == 1,
				"Full Time Stop lost its start voice or start sound");
		scene.suspend(opening);
		helper.assertTrue(scene.requireInstance().id() == initial.id(), "A press bypassed the opener lock");
		helper.runAfterDelay(opener - 1, () -> scene.guarded(() -> {
			Snapshot lastOpeningTick = scene.requireSnapshot();
			helper.assertTrue(lastOpeningTick.phase() == Phase.OPENING && lastOpeningTick.openerTicksRemaining() == 1,
					"The last opener tick is unlocked too early: " + lastOpeningTick);
			assertTemporalSprites(helper, lastOpeningTick, lastOpeningTick.variationAction(), "temporary_cancel_locked");
			helper.assertTrue(lastOpeningTick.openerElapsedTicks() == opener - 1,
					"The last locked tick is one tick short of a full gate: " + lastOpeningTick);
			scene.suspend(lastOpeningTick);
			helper.assertTrue(scene.requireInstance().id() == initial.id(), "Temporary Cancel accepted one tick too early");
		}));
		helper.runAfterDelay(opener + 7, () -> scene.guarded(() -> {
			Snapshot active = scene.requireSnapshot();
			helper.assertTrue(active.phase() == Phase.ACTIVE && active.normalAction() == Action.FINAL_CANCEL
					&& active.variationAction() == Action.TEMP_CANCEL, "The unlocked slot has the wrong actions: " + active);
			assertCancelSprites(helper, active.normalAction(), active.phase());
			assertTemporalSprites(helper, active, active.variationAction(), "temporary_cancel");
			helper.assertTrue(active.openerElapsedTicks() == opener, "The unlocked gate must show its full duration");
			TimeStopState.Instance before = scene.requireInstance();
			var movementBefore = scene.movementPermitIn(before.centerPos());
			helper.assertTrue(movementBefore != null, "Active segment did not allow stopped-time travel");
			float staminaBefore = scene.power.getStamina();
			long voicesBefore = scene.voices();
			int soundsBefore = scene.sounds.size();
			long suspendGeneration = scene.suspend(active);
			Snapshot held = scene.requireSnapshot();
			helper.assertTrue(scene.movementPermitIn(before.centerPos()) == null,
					"Temporary Cancel left gravity off within the old footprint");
			helper.assertTrue(scene.nativeFallStepIn(before.centerPos()) < -0.2,
					"Temporary Cancel did not resume an airborne descent");
			helper.assertTrue(scene.instance() == null && !scene.user.hasEffect(ModStatusEffects.TIME_STOP)
					&& !scene.state.isTimeStopped(scene.footprint) && scene.nativeSuspendEnd(initialPacket),
					"Temporary Cancel must remove the native instance, status, frozen area and viewer instance immediately");
			helper.assertTrue(held.phase() == Phase.SUSPENDED && held.suspensionsUsed() == 1
					&& held.normalAction() == Action.SWIFT && held.variationAction() == Action.FINAL_CANCEL
					&& held.storedDurationTicks() == before.ticksLeft() && held.holdTicksRemaining() == 100
					&& held.holdWindowTotalTicks() == 100,
					"The first reservation must keep the exact remaining duration and 100-tick hold: " + held);
			assertTemporalSprites(helper, held, held.normalAction(), "swift");
			assertCancelSprites(helper, held.variationAction(), held.phase());
			helper.assertTrue(scene.voices() == voicesBefore && scene.sounds.size() > soundsBefore,
					"Temporary Cancel should dispatch an ending sound without a voice line");
			scene.assertUnsettled(staminaBefore);
			scene.assertOwnerSnapshot(held);

			scene.temporal(Action.SWIFT, held, suspendGeneration);
			scene.temporal(Action.SWIFT, active);
			scene.temporal(Action.FINAL_CANCEL, held);
			scene.nativePress(scene.power.getAbility(TimeStopCooldowns.TIME_STOP_BLINK), InputEventType.PRESS_CLICK);
			helper.assertTrue(scene.instance() == null && scene.requireSnapshot().equals(held),
					"Duplicate generation, stale revision, unreported Variation or linked Blink changed the saved reservation");
			scene.assertUnsettled(staminaBefore);

			scene.after(held.holdTicksRemaining() - 1, () -> {
				Snapshot lastTick = scene.requireSnapshot();
				helper.assertTrue(lastTick.holdTicksRemaining() == 1 && lastTick.holdWindowTotalTicks() == 100
						&& lastTick.storedDurationTicks() == held.storedDurationTicks(),
						"Waiting for Swift must leave the saved active duration intact");
				ChunkPos startedAt = scene.preStarts.getFirst().centerPos();
				int soundsBeforeSwift = scene.sounds.size();
				float staminaBeforeSwift = scene.power.getStamina();
				ChunkPos swiftCenter = scene.swift(lastTick);
				TimeStopState.Instance swift = scene.requireInstance();
				Snapshot resumed = scene.requireSnapshot();
				var swiftMovement = scene.movementPermitIn(swiftCenter);
				helper.assertTrue(swiftMovement != null && swiftMovement.segment() != movementBefore.segment(),
						"Swift did not immediately restore gravity-free travel with a new segment");
				helper.assertTrue(Math.abs(scene.nativeFallStepIn(swiftCenter)) < 1.0E-6,
						"Swift did not catch an actual descending player into hover");
				helper.assertTrue(scene.preStarts.size() == 2 && !swiftCenter.equals(startedAt)
						&& scene.preStarts.getLast().centerPos().equals(swiftCenter)
						&& swift.centerPos().equals(swiftCenter) && swift.chunkRange() == before.chunkRange(),
						"Swift must run PreStart and restore the saved range around the caster's current chunk");
				helper.assertTrue(swift.ticksLeft() == held.storedDurationTicks() && !swift.isStartupSettling()
						&& scene.user.hasEffect(ModStatusEffects.TIME_STOP) && scene.state.isTimeStopped(swiftCenter),
						"Swift must restart the exact saved native state at once");
				helper.assertTrue(resumed.sessionId() == held.sessionId() && resumed.revision() > held.revision()
						&& resumed.segmentOrdinal() == held.segmentOrdinal() + 1 && resumed.phase() == Phase.ACTIVE
						&& resumed.openerTicksRemaining() == 0 && resumed.normalAction() == Action.FINAL_CANCEL
						&& resumed.variationAction() == Action.TEMP_CANCEL,
						"Swift changes the segment and revision within the existing session: " + resumed);
				assertTemporalSprites(helper, resumed, resumed.variationAction(), "temporary_cancel");
				TrTimeStopInstancePacket swiftPacket = scene.nativeAdd(swift.id());
				helper.assertTrue(!swiftPacket.openingVisual() && swiftPacket.presentation() == SegmentPresentation.SWIFT_STEADY
						&& swiftPacket.segmentToken() != initialPacket.segmentToken() && scene.sounds.size() == soundsBeforeSwift
						&& !scene.isCharging(), "Swift emitted an opening ring or sound, or made a held charge");
				scene.assertUnsettled(staminaBeforeSwift);
				scene.assertOwnerSnapshot(resumed);
				helper.succeed();
			});
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void defaultActivePressSettlesWithoutSuspensionSurcharge(GameTestHelper helper) {
		Scene scene = new Scene(helper, 41);
		Snapshot opening = scene.fullCharge();
		scene.after(opening.openerTicksRemaining() + 3, () -> assertDefaultCancelSettles(scene));
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = GameTestBatches.TIME_STOP)
	public static void defaultCancelKeepsItsTailDuringTheOpener(GameTestHelper helper) {
		Scene scene = new Scene(helper, 41);
		scene.fullCharge();
		assertDefaultCancelSettles(scene);
	}

	private static void assertDefaultCancelSettles(Scene scene) {
		int alreadyUsed = Math.max(0, scene.requireInstance().ticksPassed());
		scene.pressVisibleSlot(false);
		Snapshot ending = scene.requireSnapshot();
		int tail = TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS;
		scene.helper.assertTrue(ending.phase() == Phase.ENDING && ending.suspensionsUsed() == 0
				&& scene.requireInstance().ticksLeft() == tail,
				"Default Cancel must begin the original tail without reserving any time");
		scene.after(tail, () -> {
			scene.assertSettled(ending, alreadyUsed + tail, 0);
			scene.helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void reboundVariationSuspendsButUnrelatedSneakUsesCancel(GameTestHelper helper) {
		Scene scene = new Scene(helper, 41);
		Snapshot opening = scene.fullCharge();
		scene.after(opening.openerTicksRemaining() + 3, () -> {
			scene.pressVisibleSlot(true);
			helper.assertTrue(scene.requireSnapshot().phase() == Phase.SUSPENDED,
					"The rebound Variation key must suspend an active stop");
			scene.pressVisibleSlot(false);
			helper.assertTrue(scene.requireSnapshot().phase() == Phase.ACTIVE,
					"A plain press must Swift while the hold is live");

			scene.user.setShiftKeyDown(true);
			scene.pressVisibleSlot(false);
			helper.assertTrue(scene.requireSnapshot().phase() == Phase.ENDING
					&& scene.requireSnapshot().suspensionsUsed() == 1,
					"Sneak and unrelated Shift must use Cancel without another suspension");
			helper.succeed();
		});
	}

	private static void assertTemporalSprites(GameTestHelper helper, Snapshot snapshot, Action action, String suffix) {
		helper.assertTrue(SlotIcons.TIME_STOP.spriteIdFor(action, snapshot.phase()).toString()
						.equals("jojo_ripples:time_stop_" + suffix),
				"Time Stop has the wrong sprite for " + snapshot.phase());
		helper.assertTrue(SlotIcons.TIME_ERASE.spriteIdFor(action, snapshot.phase()).toString()
						.equals("rotp_kingcrimson:kingcrimson_timeerase_" + suffix),
				"Time Erase has the wrong sprite for " + snapshot.phase());
	}

	// R773: the original Cancel shows the resume art, apart from the start art
	private static void assertCancelSprites(GameTestHelper helper, Action action, Phase phase) {
		helper.assertTrue(action == Action.FINAL_CANCEL
						&& SlotIcons.TIME_STOP.spriteIdFor(action, phase).toString().equals("jojo_ripples:time_resume")
						&& SlotIcons.TIME_ERASE.spriteIdFor(action, phase).toString()
								.equals("rotp_kingcrimson:kingcrimson_timeerase_end"),
				"The original Cancel does not show the resume art in " + phase);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = GameTestBatches.TIME_STOP)
	public static void secondSuspensionUsesSecondWindowAndVariationSettlesBothSegments(GameTestHelper helper) {
		Scene scene = new Scene(helper, 42);
		int opening = scene.fullCharge().openerTicksRemaining();
		helper.runAfterDelay(opening + 19, () -> scene.guarded(() -> {
			TimeStopState.Instance first = scene.requireInstance();
			scene.suspend(scene.requireSnapshot());
			Snapshot firstHold = scene.requireSnapshot();
			helper.assertTrue(first.ticksPassed() > 0 && firstHold.holdTicksRemaining() == 100, "Fixture did not enter hold one");
			scene.swift(firstHold);
			scene.after(50 - first.ticksPassed(), () -> {
				TimeStopState.Instance second = scene.requireInstance();
				scene.suspend(scene.requireSnapshot());
				Snapshot secondHold = scene.requireSnapshot();
				helper.assertTrue(secondHold.suspensionsUsed() == 2 && secondHold.holdTicksRemaining() == 60
						&& secondHold.storedDurationTicks() == second.ticksLeft(),
						"The second hold must use its own 60-tick window and retain exact remaining duration");
				helper.assertTrue(first.ticksPassed() + second.ticksPassed() == 50 && scene.points() == scene.initialPoints
						&& scene.power.getAbilityCooldown(TIME_STOP) == 0,
						"The two active segments must total 50 ticks and stay unsettled on suspension");
				StandManualInput.setServerVariationKey(scene.user, true);
				scene.temporal(Action.SWIFT, secondHold);
				helper.assertTrue(scene.requireSnapshot().equals(secondHold), "Swift ignored the server's reported Variation");
				int soundsBeforeCancel = scene.sounds.size();
				scene.temporal(Action.FINAL_CANCEL, secondHold);
				scene.assertSettled(secondHold, 50, 60);
				helper.assertTrue(scene.sounds.size() == soundsBeforeCancel,
						"Final Cancel while suspended replayed the segment's end cues");
				float settledPoints = scene.points();
				scene.temporal(Action.FINAL_CANCEL, secondHold);
				scene.release();
				scene.assertCooldownSettlement(TIME_STOP, 210);
				scene.assertCooldownSettlement(TimeStopCooldowns.TIME_STOP_BLINK, 35);
				helper.assertTrue(scene.points() == settledPoints && scene.snapshot() == null && !scene.isCharging(),
						"Stale Cancel or input-up repeated settlement or started a new charge");
				helper.succeed();
			});
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 180, batch = GameTestBatches.TIME_STOP)
	public static void expiredHoldAndIntentionalRecallSettleWithoutReopening(GameTestHelper helper) {
		Scene expires = new Scene(helper);
		Scene recalled = new Scene(helper);
		int opening = expires.fullCharge().openerTicksRemaining();
		recalled.fullCharge();
		expires.after(opening + 12, () -> {
			int expiredUsed = expires.requireInstance().ticksPassed();
			int recalledUsed = recalled.requireInstance().ticksPassed();
			expires.suspend(expires.requireSnapshot());
			recalled.suspend(recalled.requireSnapshot());
			Snapshot expiredHold = expires.requireSnapshot();
			Snapshot recalledHold = recalled.requireSnapshot();
			float recalledStamina = recalled.power.getStamina();
			recalled.type.onUserSummonCommand(recalled.user, recalled.power);
			recalled.assertSettled(recalledHold, recalledUsed, 30);
			helper.assertTrue(recalled.power.getStamina() > recalledStamina,
					"Intentional recall should still refund the unused share of the full charge");
			recalled.temporal(Action.SWIFT, recalledHold);
			helper.assertTrue(recalled.instance() == null, "Recall allowed an old Swift packet to reopen the stop");
			expires.after(expiredHold.holdTicksRemaining() - 1, () -> {
				Snapshot lastTick = expires.requireSnapshot();
				helper.assertTrue(lastTick.holdTicksRemaining() == 1 && lastTick.storedDurationTicks() == expiredHold.storedDurationTicks(),
						"The last live hold tick should be usable with an unchanged saved duration");
				expires.after(1, () -> {
					expires.temporal(Action.SWIFT, lastTick);
					helper.assertTrue(expires.instance() == null, "Swift accepted at the expired hold boundary");
					if (expires.snapshot() == null) {
						expires.assertSettled(expiredHold, expiredUsed, 30);
						helper.succeed();
					}
					else {
						expires.after(1, () -> {
							expires.assertSettled(expiredHold, expiredUsed, 30);
							helper.succeed();
						});
					}
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void aHeldOwnersHoldWindowPausesUnderAnAbsoluteStop(GameTestHelper helper) {
		Scene scene = new Scene(helper, 43);
		Scene caster = new Scene(helper);
		ChunkPos area = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 43));
		new GameTestChunkTickets(helper).holdChunk(area);
		caster.footprint = area;
		scene.user.setPos(area.getMiddleBlockX() + 0.5, scene.user.getY(), area.getMiddleBlockZ() + 0.5);
		scene.stand.setPos(scene.user.position());
		int opening = scene.fullCharge().openerTicksRemaining();
		scene.after(opening + 12, () -> {
			scene.suspend(scene.requireSnapshot());
			Snapshot held = scene.requireSnapshot();
			float stamina = scene.power.getStamina();
			int packets = scene.ownerSnapshots().size();
			int duration = held.holdTicksRemaining() + 30;
			int id = caster.user.getId();
			helper.assertTrue(held.phase() == Phase.SUSPENDED && scene.state.tryPutInstance(
					new TimeStopState.Instance(id, duration, duration, caster.user.chunkPosition(), 1, id, TIME_STOP)
							.withArea(area, 1).withAbsolute(true)) && scene.state.shouldFreeze(scene.user),
					"Setup: an absolute stop must cover the suspended owner");
			scene.after(held.holdTicksRemaining() + 10, () -> {
				Snapshot paused = scene.snapshot();
				helper.assertTrue(scene.state.shouldFreeze(scene.user) && paused != null && paused.phase() == Phase.SUSPENDED
								&& paused.holdTicksRemaining() == held.holdTicksRemaining()
								&& paused.storedDurationTicks() == held.storedDurationTicks(),
						"The absolute stop ran down the suspended owner's hold window");
				scene.assertUnsettled(stamina);
				helper.assertTrue(scene.ownerSnapshots().size() == packets + 1
								&& scene.ownerSnapshots().getLast().holdTicksRemaining() == held.holdTicksRemaining(),
						"Entering the freeze must publish the paused hold once");
				scene.state.endAbsoluteStopForDepartingOwner(caster.user);
				scene.after(2, () -> {
					Snapshot thawed = scene.requireSnapshot();
					helper.assertTrue(scene.ownerSnapshots().size() == packets + 2
									&& thawed.holdTicksRemaining() == held.holdTicksRemaining() - 2,
							"Leaving the freeze must republish once and resume the countdown");
					// Normal stamina ticks resume on thaw. Compare Swift with the balance at its own press.
					float beforeSwift = scene.power.getStamina();
					scene.swift(thawed);
					helper.assertTrue(scene.requireSnapshot().sessionId() == held.sessionId()
									&& scene.requireSnapshot().phase() == Phase.ACTIVE
									&& scene.requireInstance().ticksLeft() == held.storedDurationTicks(),
							"Swift did not resume the saved segment after the absolute stop");
					scene.assertUnsettled(beforeSwift);
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void retryableSwiftVetoKeepsTheOriginalHold(GameTestHelper helper) {
		Scene scene = new Scene(helper, 43);
		int opening = scene.fullCharge().openerTicksRemaining();
		scene.after(opening + 12, () -> {
			scene.suspend(scene.requireSnapshot());
			Snapshot held = scene.requireSnapshot();
			float staminaBefore = scene.power.getStamina();
			int snapshotsBefore = scene.ownerSnapshots().size();
			scene.vetoStart = true;
			ChunkPos destination = scene.swift(held);
			helper.assertTrue(scene.preStarts.size() == 2 && scene.instance() == null && held.equals(scene.snapshot()),
					"An ordinary PreStart cancellation must preserve the Swift reservation");
			helper.assertTrue(scene.ownerSnapshots().size() == snapshotsBefore,
					"The denied Swift published a changed reservation");
			scene.assertUnsettled(staminaBefore);
			scene.vetoStart = false;
			RecordingPlayer holder = scene.addViewer(new BlockPos(destination.getMiddleBlockX(),
					scene.user.getBlockY(), destination.getMiddleBlockZ()));
			Vec3 previous = scene.user.position();
			try {
				scene.user.setPos(holder.position());
				helper.assertTrue(scene.state.tryPutInstance(new TimeStopState.Instance(holder.getId(), 60, 60,
								scene.footprint, 1, holder.getId(), "suspension_gametest").withArea(destination, 1).withAbsolute(true))
								&& scene.state.shouldFreeze(scene.user), "Fixture did not cover the Swift destination");
				scene.temporal(Action.SWIFT, held);
				helper.assertTrue(scene.preStarts.size() == 2 && scene.instance() == null && held.equals(scene.snapshot()),
						"A frozen Swift press reached PreStart or changed the saved segment");
				helper.assertTrue(!scene.state.handleSuspensionInput(scene.user, scene.ability, Action.FINAL_CANCEL)
								&& held.equals(scene.snapshot()) && scene.ownerSnapshots().size() == snapshotsBefore,
						"A frozen user settled the suspended stop");
				scene.assertUnsettled(staminaBefore);
			}
			finally {
				scene.state.endAbsoluteStopForDepartingOwner(holder);
				scene.user.setPos(previous);
			}
			scene.after(4, () -> {
				Snapshot retry = scene.requireSnapshot();
				helper.assertTrue(retry.phase() == Phase.SUSPENDED && retry.sessionId() == held.sessionId()
						&& retry.revision() == held.revision() && retry.storedDurationTicks() == held.storedDurationTicks()
						&& retry.holdTicksRemaining() == held.holdTicksRemaining() - 4,
						"The original Swift deadline and stored duration must survive an ordinary veto");
				scene.swift(retry);
				Snapshot resumed = scene.requireSnapshot();
				helper.assertTrue(scene.preStarts.size() == 3 && resumed.phase() == Phase.ACTIVE
						&& resumed.sessionId() == held.sessionId() && resumed.segmentOrdinal() == held.segmentOrdinal() + 1
						&& scene.requireInstance().ticksLeft() == held.storedDurationTicks(),
						"Clearing the temporary restriction should let Swift resume the original reservation");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void hostileSwiftVetoAndDirectNullificationSettleOnce(GameTestHelper helper) {
		Scene vetoed = new Scene(helper, 46);
		Scene nullified = new Scene(helper);
		int opening = vetoed.fullCharge().openerTicksRemaining();
		nullified.fullCharge();
		vetoed.after(opening + 12, () -> {
			int vetoedUsed = vetoed.requireInstance().ticksPassed();
			int nullifiedUsed = nullified.requireInstance().ticksPassed();
			vetoed.suspend(vetoed.requireSnapshot());
			nullified.suspend(nullified.requireSnapshot());
			Snapshot vetoedHold = vetoed.requireSnapshot();
			Snapshot nullifiedHold = nullified.requireSnapshot();
			float vetoedStamina = vetoed.power.getStamina();
			float nullifiedStamina = nullified.power.getStamina();
			Consumer<TimeStopLifecycleEvent.PreStart> hostile = event -> {
				if (event.getLevel() == vetoed.level && event.getInstance().userId() == vetoed.user.getId()
						&& event.isSwiftReentry()) {
					event.rejectHostile();
				}
			};
			NeoForge.EVENT_BUS.addListener(TimeStopLifecycleEvent.PreStart.class, hostile);
			try {
				vetoed.swift(vetoedHold);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(hostile);
			}
			Vec3 centre = new Vec3(nullified.footprint.getMiddleBlockX() + 0.5, nullified.user.getY(),
					nullified.footprint.getMiddleBlockZ() + 0.5);
			StandNullificationEvent.post(vetoed.user, centre, 8.0, JojoMod.resLoc("suspension_nullification_gametest"));
			vetoed.swift(vetoedHold);
			nullified.temporal(Action.SWIFT, nullifiedHold);
			StandNullificationEvent.post(vetoed.user, centre, 8.0, JojoMod.resLoc("suspension_nullification_gametest"));
			vetoed.assertSettled(vetoedHold, vetoedUsed, 30);
			nullified.assertSettled(nullifiedHold, nullifiedUsed, 30);
			helper.assertTrue(vetoed.preStarts.size() == 2 && nullified.preStarts.size() == 1,
					"A stale Swift reached PreStart after hostile settlement");
			helper.assertTrue(vetoed.power.getStamina() == vetoedStamina && nullified.power.getStamina() == nullifiedStamina,
					"A hostile answer refunded part of the original charge");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void protectedTimeStopSurvivesOrdinaryStandNullification(GameTestHelper helper) {
		Scene protectedStop = new Scene(helper);
		Scene ordinaryStop = new Scene(helper, 46, "the_world", TRAINED);
		ordinaryStop.footprint = protectedStop.footprint;
		var caster = helper.spawn(EntityType.PIG, new Vec3(2.5D, 2.0D, 1.5D));
		var source = JojoMod.resLoc("time_stop_policy_nullification_gametest");
		int opening = Math.max(protectedStop.fullCharge().openerTicksRemaining(), ordinaryStop.fullCharge().openerTicksRemaining());
		protectedStop.after(opening + 2, () -> {
			Runnable restore = TimeStopBehaviorPolicies.overrideForGameTest(protectedStop.type.getId(), new TimeStopBehaviorPolicy() {
				@Override
				public boolean resistsStandNullification() {
					return true;
				}
			});
			try {
				var active = protectedStop.requireInstance();
				var movement = protectedStop.user.getEffect(ModStatusEffects.TIME_STOP);
				helper.assertTrue(active.isActive() && ordinaryStop.requireInstance().isActive() && movement != null
						&& ordinaryStop.user.hasEffect(ModStatusEffects.TIME_STOP), "Both stops must be active with their movement effect");
				protectedStop.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100));
				StandNullificationEvent.post(caster, protectedStop.user.position(), 2.0D, source);
				helper.assertTrue(protectedStop.user.getEffect(ModStatusEffects.TIME_STOP) == movement
						&& !protectedStop.user.hasEffect(MobEffects.MOVEMENT_SPEED)
						&& !ordinaryStop.user.hasEffect(ModStatusEffects.TIME_STOP),
						"The status clear must preserve only the protected owner's time-stop movement effect");

				ordinaryStop.suspend(ordinaryStop.requireSnapshot());
				Snapshot ordinaryHold = ordinaryStop.requireSnapshot();
				helper.assertTrue(ordinaryHold.phase() == Phase.SUSPENDED, "The ordinary stop must be suspended before nullification");
				Vec3 centre = new Vec3(active.centerPos().getMiddleBlockX() + 0.5D, protectedStop.user.getY(),
						active.centerPos().getMiddleBlockZ() + 0.5D);
				StandNullificationEvent.post(caster, centre, 8.0D, source);
				ordinaryStop.assertCleared(ordinaryHold);
				helper.assertTrue(protectedStop.instance() == active, "Nullification interrupted the protected active stop");

				protectedStop.suspend(protectedStop.requireSnapshot());
				Snapshot protectedHold = protectedStop.requireSnapshot();
				helper.assertTrue(protectedHold.phase() == Phase.SUSPENDED, "The protected stop must be suspended before nullification");
				StandNullificationEvent.post(caster, centre, 8.0D, source);
				helper.assertTrue(protectedHold.equals(protectedStop.snapshot()), "Nullification changed the protected suspended stop");
				protectedStop.swift(protectedHold);
				helper.assertTrue(protectedStop.requireSnapshot().phase() == Phase.ACTIVE, "Swift could not resume after nullification");
			}
			finally {
				restore.run();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 120, batch = GameTestBatches.TIME_STOP)
	public static void twoSwiftSegmentsRestoreOriginalCancelAndItsNativeTail(GameTestHelper helper) {
		Scene scene = new Scene(helper, 44);
		int opening = scene.fullCharge().openerTicksRemaining();
		scene.after(opening + 5, () -> {
			int firstUsed = scene.requireInstance().ticksPassed();
			StandManualInput.setServerVariationKey(scene.user, true);
			scene.suspend(scene.requireSnapshot());
			helper.assertTrue(scene.requireSnapshot().phase() == Phase.SUSPENDED,
					"Active Star Platinum Variation must suspend");
			StandManualInput.setServerVariationKey(scene.user, false);
			scene.swift(scene.requireSnapshot());
			scene.after(8, () -> {
				int secondUsed = scene.requireInstance().ticksPassed();
				scene.suspend(scene.requireSnapshot());
				scene.swift(scene.requireSnapshot());
				Snapshot active = scene.requireSnapshot();
				helper.assertTrue(active.suspensionsUsed() == 2 && active.normalAction() == Action.FINAL_CANCEL
						&& active.variationAction() == Action.FINAL_CANCEL,
						"Both inputs must be the original Cancel after two suspensions");
				assertCancelSprites(helper, active.normalAction(), active.phase());
				scene.suspend(active);
				helper.assertTrue(scene.requireSnapshot().equals(active), "A third Temporary Cancel changed the live stop");
				StandManualInput.setServerVariationKey(scene.user, true);
				scene.temporal(Action.FINAL_CANCEL, active);
				Snapshot ending = scene.requireSnapshot();
				int tail = TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS;
				helper.assertTrue(ending.phase() == Phase.ENDING && scene.requireInstance().ticksLeft() == tail
						&& scene.power.getAbilityCooldown(TIME_STOP) == 0, "Variation fallback lost the original eleven-tick Cancel tail");
				scene.after(tail, () -> {
					scene.assertSettled(ending, firstUsed + secondUsed + tail, 60);
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 90, batch = GameTestBatches.TIME_STOP)
	public static void theWorldKeepsBlinkOutsideAndLocksVariationDuringTheOpener(GameTestHelper helper) {
		Scene scene = new Scene(helper, 41, "the_world", TRAINED);
		TEST_UNLOCKS.forceUnlock(scene.power, TimeStopCooldowns.TIME_STOP_BLINK);
		Ability blink = scene.power.getAbility(TimeStopCooldowns.TIME_STOP_BLINK);
		helper.assertTrue(blink != null && blink.isAbilityAvailable(scene.power), "Fixture must have the normal Blink variation");
		Snapshot opening = scene.fullCharge();
		StandManualInput.setServerVariationKey(scene.user, true);
		scene.suspend(opening);
		helper.assertTrue(scene.requireSnapshot().phase() == Phase.OPENING, "Variation must respect the opener lock");
		scene.after(opening.openerTicksRemaining() + 1, () -> {
			helper.assertTrue(!blink.isAbilityAvailable(scene.power), "Blink must be unavailable in the owner's Time Stop");
			scene.suspend(scene.requireSnapshot());
			helper.assertTrue(scene.requireSnapshot().phase() == Phase.SUSPENDED,
					"Active The World Variation must suspend");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 155, batch = GameTestBatches.TIME_STOP)
	public static void swiftKeepsTheOriginalEndingVoiceEligibility(GameTestHelper helper) {
		assertSwiftEnding(helper, 60, 1);
	}

	@GameTest(template = "empty", timeoutTicks = 145, batch = GameTestBatches.TIME_STOP)
	public static void swiftOvertimeTrainsOnlyTheOrdinaryTicksAcrossSuspensions(GameTestHelper helper) {
		int baseTicks = 60;
		int overtimeTicks = TimeStopOvertimePolicy.EXTENSION_TICKS;
		Scene scene = new Scene(helper, 79, "the_world", baseTicks);
		List<Integer> offers = new ArrayList<>();
		Runnable restore = TimeStopBehaviorPolicies.overrideForGameTest(JojoMod.resLoc("the_world"), new TimeStopBehaviorPolicy() {
			@Override public TimeStopOvertimePolicy overtime() {
				return (owner, expires, index) -> {
					if (owner != scene.user) return false;
					offers.add(index);
					return index < 2;
				};
			}
		});
		Snapshot opening;
		try {
			opening = scene.fullCharge();
		}
		finally {
			restore.run();
		}
		scene.after(opening.openerTicksRemaining() + 1, () -> {
			scene.suspend(scene.requireSnapshot());
			Snapshot beforeOvertime = scene.requireSnapshot();
			scene.swift(beforeOvertime);
			scene.after(beforeOvertime.storedDurationTicks() + 3, () -> {
				helper.assertTrue(offers.equals(List.of(0)), "Swift failed to purchase the first overtime chunk");
				scene.suspend(scene.requireSnapshot());
				Snapshot inOvertime = scene.requireSnapshot();
				helper.assertTrue(inOvertime.phase() == Phase.SUSPENDED && inOvertime.storedDurationTicks() < overtimeTicks,
						"Temporary Cancel did not store the partially used overtime chunk");
				scene.swift(inOvertime);
				scene.after(inOvertime.storedDurationTicks() + overtimeTicks + 1, () -> {
					helper.assertTrue(offers.equals(List.of(0, 1, 2)), "Swift reset or repeated an overtime purchase");
					scene.assertSettled(inOvertime, baseTicks + 2 * overtimeTicks, 60, baseTicks, 1F);
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 155, batch = GameTestBatches.TIME_STOP)
	public static void shortSwiftStillPlaysItsOutstandingEndingSound(GameTestHelper helper) {
		assertSwiftEnding(helper, 8, 0);
	}

	private static void assertSwiftEnding(GameTestHelper helper, int savedTicks, int endingVoices) {
		Scene scene = new Scene(helper, 41, "star_platinum", 100);
		scene.fullCharge();
		TimeStopState.Instance initial = scene.requireInstance();
		scene.after(Math.max(-initial.ticksPassed(), 0) + initial.ticksLeft() - savedTicks, () -> {
			int usedBefore = scene.requireInstance().ticksPassed();
			scene.suspend(scene.requireSnapshot());
			Snapshot held = scene.requireSnapshot();
			helper.assertTrue(held.storedDurationTicks() == savedTicks, "Fixture reserved the wrong Swift duration: " + held);
			String resume = ModSoundEvents.STAR_PLATINUM_TIME_RESUME.value().getLocation().toString();
			long soundsBefore = scene.soundCount(resume);
			long voicesBefore = scene.voices();
			scene.swift(held);
			helper.assertTrue(scene.soundCount(resume) == soundsBefore && scene.voices() == voicesBefore,
					"Swift must be silent at re-entry");
			scene.after(savedTicks, () -> {
				helper.assertTrue(scene.voices() - voicesBefore == endingVoices,
						"Swift ending did not preserve the original activation's voice eligibility");
				helper.assertTrue(scene.soundCount(resume) - soundsBefore == 1,
						"Swift must play its own outstanding resume sound exactly once");
				scene.assertSettled(held, usedBefore + savedTicks, 30);
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void overlappingStoppersKeepVictimFrozenUntilLastCoverLeaves(GameTestHelper helper) {
		BlockPos location = GameTestChunkTickets.offGridCell(helper, 45).above(2);
		ChunkPos shared = new ChunkPos(location);
		new GameTestChunkTickets(helper).holdChunk(shared);
		Scene first = new Scene(helper);
		Scene second = new Scene(helper);
		first.footprint = shared;
		second.footprint = shared;
		RecordingPlayer victim = first.addViewer(location);
		int opening = first.fullCharge().openerTicksRemaining();
		second.fullCharge();
		first.assertViewerAwareness(victim, false);
		first.after(opening + 8, () -> {
			int otherId = second.requireInstance().id();
			first.suspend(first.requireSnapshot());
			helper.assertTrue(first.instance() == null && second.requireInstance().id() == otherId
					&& first.state.isTimeStopped(shared), "Suspending one stopper removed the surviving cover");
			first.assertViewerAwareness(victim, false);
			second.suspend(second.requireSnapshot());
			helper.assertTrue(second.instance() == null && !first.state.isTimeStopped(shared),
					"Final overlap exit left a native frozen area");
			first.assertViewerAwareness(victim, true);
			helper.assertTrue(victim.packets.stream().noneMatch(TrTemporalSuspensionPacket.class::isInstance),
					"A bystander received another player's private hotbar reservation");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100, batch = GameTestBatches.TIME_STOP)
	public static void suspendedDeathSettlesOnceAndResolveTuningDoesNotScaleSurcharge(GameTestHelper helper) {
		Scene dying = new Scene(helper);
		Scene noCooldown = new Scene(helper);
		noCooldown.user.getData(ModDataAttachmentTypes.PLAYER_BROADCASTED_SETTINGS.get()).noStandAbilityCooldown = true;
		int opening = dying.fullCharge().openerTicksRemaining();
		noCooldown.fullCharge();
		dying.after(opening + 7, () -> {
			int used = dying.requireInstance().ticksPassed();
			int noCooldownUsed = noCooldown.requireInstance().ticksPassed();
			dying.suspend(dying.requireSnapshot());
			noCooldown.suspend(noCooldown.requireSnapshot());
			Snapshot held = dying.requireSnapshot();
			Snapshot disabled = noCooldown.requireSnapshot();
			StandManualInput.setServerVariationKey(noCooldown.user, true);
			noCooldown.temporal(Action.FINAL_CANCEL, disabled);
			noCooldown.assertCleared(disabled);
			int nativeCooldown = TimeStopCooldowns.timeStopCooldown(noCooldown.power, noCooldownUsed);
			int nativeBlink = TimeStopCooldowns.timeStopBlinkCooldown(noCooldown.power, noCooldownUsed);
			noCooldown.assertCooldownSettlement(TIME_STOP, noCooldown.power.getAbilityCooldownShare(nativeCooldown));
			noCooldown.assertCooldownSettlement(TimeStopCooldowns.TIME_STOP_BLINK,
					noCooldown.power.getAbilityCooldownShare(nativeBlink));
			helper.assertTrue(StandAbilityFatigue.getFatigueTicks(noCooldown.power, TIME_STOP) == nativeCooldown,
					"Cooldown-disabled mode added a surcharge to the native fatigue");

			dying.user.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 100));
			// Resolve gives four times the training. Keep this case below the cap so duplicate learning is visible.
			float expectedTraining = dying.initialPoints + 4F * TimeStopLearning.learningPerTick(dying.power) * used;
			helper.assertTrue(used == 7 && expectedTraining < TimeStopLearning.getMaxTrainingPoints(dying.power),
					"Fixture must use seven active ticks and leave room below the training cap");
			dying.user.setHealth(0);
			dying.after(1, () -> {
				int settledDuration = dying.assertSettled(held, used, 30, 4F);
				helper.assertTrue(settledDuration == used + 30,
						"Resolve's one-third tuning must apply before the flat 30-tick surcharge");
				float settledPoints = dying.points();
				dying.temporal(Action.SWIFT, held);
				dying.after(1, () -> {
					dying.assertCleared(held);
					dying.assertCooldownSettlement(TIME_STOP, settledDuration);
					helper.assertTrue(dying.points() == settledPoints, "Death and stale Swift settled the same reservation twice");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 30, batch = GameTestBatches.TIME_STOP)
	public static void partialEmergencyAndVetoedFullChargeHaveNoReservation(GameTestHelper helper) {
		Scene partial = new Scene(helper);
		partial.startCharge();
		partial.tickCharge(TimeStopAbility.getMinReleaseChargeTicks(partial.chargeLength()));
		partial.release();
		helper.assertTrue(partial.requireInstance().totalTicks() == TRAINED / 2 && partial.snapshot() == null,
				"A partial release can start its normal stop but must not enable Temporary Cancel");

		Scene emergency = new Scene(helper);
		emergency.startCharge();
		emergency.release();
		emergency.nativePress(emergency.ability, InputEventType.PRESS_HOLD);
		helper.assertTrue(emergency.instance() != null && emergency.snapshot() == null,
				"An emergency double press can start its normal stop but must not enable Temporary Cancel");

		Scene vetoed = new Scene(helper);
		vetoed.vetoStart = true;
		vetoed.startCharge();
		vetoed.tickCharge(vetoed.chargeLength());
		vetoed.release();
		helper.assertTrue(vetoed.instance() == null && vetoed.snapshot() == null && vetoed.ownerSnapshots().isEmpty(),
				"A vetoed full charge published a phantom suspension session");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 170, batch = GameTestBatches.TIME_STOP)
	public static void aRewoundOwnersKeysStillAnswerAndHisStopIsSettledOnThePowerHeHas(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		int opening = scene.fullCharge().openerTicksRemaining();
		scene.after(opening + 8, () -> {
			CompoundTag running = scene.user.saveWithoutId(new CompoundTag());
			scene.loadInPlace(running);
			Snapshot active = scene.requireSnapshot();
			helper.assertTrue(active.phase() == Phase.ACTIVE, "The stop that goes on lost its phase: " + active);
			scene.suspend(active);
			helper.assertTrue(scene.instance() == null && scene.requireSnapshot().phase() == Phase.SUSPENDED,
					"Temporary Cancel got no answer from the stop of a rewound owner");
			// the data are from the segment that has just been broken off: its effect comes back with them
			scene.loadInPlace(running);
			scene.after(2, () -> {
				helper.assertTrue(!scene.user.hasEffect(ModStatusEffects.TIME_STOP),
						"The effect of a segment that is over lets its owner move in the stops of others");
				scene.swift(scene.requireSnapshot());
				helper.assertTrue(scene.instance() != null && scene.requireSnapshot().phase() == Phase.ACTIVE,
						"Swift got no answer from the held stop of a rewound owner");
				scene.type.onUserSummonCommand(scene.user, scene.power);
				helper.assertTrue(scene.snapshot() == null && scene.power.getAbilityCooldown(TIME_STOP) > 0,
						"The stop was settled on a power its owner no longer has");
				helper.succeed();
			});
		});
	}

	private static final class Scene implements GameTestListener {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final TimeStopState state;
		private final RecordingPlayer user;
		private final StandType type;
		private StandPower power;
		private final StandEntity stand;
		private TimeStopAbility ability;
		private ChunkPos footprint;
		private final int swiftLane;
		private final int trainedTicks;
		private final float initialPoints;
		private final IPayloadContext context;
		private final List<RecordingPlayer> viewers = new ArrayList<>();
		private final List<TimeStopState.Instance> preStarts = new ArrayList<>();
		private final List<SoundCue> sounds = new ArrayList<>();
		private final Consumer<TimeStopLifecycleEvent.PreStart> preStart = this::isolate;
		private final Consumer<PlayLevelSoundEvent.AtPosition> sound = this::recordSound;
		private boolean vetoStart;
		private boolean closed;
		private long generation;
		@Nullable private ChunkPos swiftDestination;

		private Scene(GameTestHelper helper) {
			this(helper, 41);
		}

		private Scene(GameTestHelper helper, int swiftLane) {
			this(helper, swiftLane, "star_platinum", TRAINED);
		}

		private Scene(GameTestHelper helper, int swiftLane, String standName, int trainedTicks) {
			this.helper = helper;
			this.swiftLane = swiftLane;
			this.trainedTicks = trainedTicks;
			level = helper.getLevel();
			state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
			user = new RecordingPlayer(level);
			footprint = new ChunkPos(51700 + user.getId() * 2, 51700);
			BlockPos cell = helper.absolutePos(new BlockPos(0, 2, 0));
			user.moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, 0, 0);
			user.setNoGravity(true);
			user.noPhysics = true;
			helper.assertTrue(level.addFreshEntity(user), "Fixture could not add its user");
			try {
				type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standName));
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED, "Fixture could not grant " + standName);
				power.setResolveLevel(4);
				TEST_UNLOCKS.forceUnlock(power, TIME_STOP);
				power.getCurTypeData().setAbilityLearningProgressPoints(TIME_STOP, trainedTicks - TimeStopLearning.MIN_TIME_STOP_TICKS,
						TimeStopLearning.getMaxTrainingPoints(power), power);
				power.setStamina(power.getMaxStamina());
				ability = (TimeStopAbility) power.getAbility(TIME_STOP);
				initialPoints = points();
				helper.assertTrue(type.summon(user, power), "Fixture could not summon " + standName);
				stand = power.getSummonedStandEntity();
				helper.assertTrue(stand != null, "Fixture has no Stand entity: " + standName);
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
			}
			catch (RuntimeException | Error failure) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw failure;
			}
			context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return user;
						}
						throw new UnsupportedOperationException("Unexpected ability input context access: " + method.getName());
					});
			NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, TimeStopLifecycleEvent.PreStart.class, preStart);
			NeoForge.EVENT_BUS.addListener(sound);
			helper.testInfo.addListener(this);
		}

		/** As Mandom's rewind puts a player back: the same player, his Stand power a new object, the Stand that is out his still. */
		private void loadInPlace(CompoundTag data) {
			var summoned = power.getSummonedStand();
			StandPower before = power;
			user.load(data);
			power = PowerClass.STAND.get(user);
			helper.assertTrue(power != before, "setup: the data did not bring another Stand power");
			power.setSummonedStand(summoned);
			ability = (TimeStopAbility) power.getAbility(TIME_STOP);
		}

		private void isolate(TimeStopLifecycleEvent.PreStart event) {
			if (event.getLevel() != level || event.getInstance().userId() != user.getId()) {
				return;
			}
			preStarts.add(event.getInstance());
			event.setInstance(event.getInstance().withArea(footprint, 1));
			event.setCanceled(vetoStart);
		}

		private void recordSound(PlayLevelSoundEvent.AtPosition event) {
			if (event.getLevel() == level && event.getSound() != null && event.getPosition().distanceToSqr(user.position()) < 1) {
				sounds.add(new SoundCue(event.getSound().value().getLocation().toString(), event.getSource()));
			}
		}

		private long soundCount(String id) {
			return sounds.stream().filter(cue -> cue.id().equals(id)).count();
		}

		private long voices() {
			return sounds.stream().filter(cue -> cue.source() == SoundSource.VOICE).count();
		}

		private void send(ClAbilityInputPacket packet) {
			try {
				Field packetType = ClAbilityInputPacket.class.getDeclaredField("type");
				packetType.setAccessible(true);
				Object registeredType = packetType.get(null);
				RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
				try {
					ClAbilityInputPacket.Handler handler = new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey"));
					handler.encode(packet, buffer);
					handler.handle(handler.decode(buffer), context);
				}
				finally {
					buffer.release();
					packetType.set(null, registeredType);
				}
			}
			catch (ReflectiveOperationException failure) {
				throw new IllegalStateException("Could not restore the registered ability input packet type", failure);
			}
		}

		private void nativePress(Ability active, InputEventType input) {
			send(ClAbilityInputPacket.keyPress(KEY, ++generation, user, ability, active, input, 0));
		}

		private long suspend(Snapshot shown) {
			boolean previous = Boolean.TRUE.equals(StandManualInput.getServerVariationKey(user));
			StandManualInput.setServerVariationKey(user, true);
			try {
				return temporal(Action.TEMP_CANCEL, shown);
			}
			finally {
				StandManualInput.setServerVariationKey(user, previous);
			}
		}

		private void pressVisibleSlot(boolean variationHeld) {
			new StandManualInput.VariationKeyPacket.Handler().handle(
					new StandManualInput.VariationKeyPacket(variationHeld), context);
			Snapshot shown = requireSnapshot();
			temporal(ability.temporalActionForInput(power, shown, variationHeld), shown);
		}

		private long temporal(Action action, Snapshot shown) {
			temporal(action, shown, ++generation);
			return generation;
		}

		private void temporal(Action action, Snapshot shown, long inputGeneration) {
			send(ClAbilityInputPacket.temporalPress(KEY, inputGeneration, ability.getAbilityId(), action,
					shown.sessionId(), shown.revision()));
		}

		private @Nullable TimeStopTravel.MovePermit movementPermitIn(ChunkPos chunk) {
			Vec3 previous = user.position();
			user.setPos(chunk.getMiddleBlockX() + 0.5, previous.y, chunk.getMiddleBlockZ() + 0.5);
			try {
				return TimeStopTravel.beginMove(user);
			}
			finally {
				user.setPos(previous);
			}
		}

		private double nativeFallStepIn(ChunkPos chunk) {
			Vec3 previous = user.position();
			Vec3 velocity = user.getDeltaMovement();
			boolean onGround = user.onGround();
			user.setPos(chunk.getMiddleBlockX() + 0.5, previous.y + 8, chunk.getMiddleBlockZ() + 0.5);
			user.setOnGround(false);
			user.driveNativeTravel = true;
			user.setNoGravity(false);
			user.setDeltaMovement(0, -0.25, 0);
			try {
				double y = user.getY();
				user.travel(Vec3.ZERO);
				return user.getY() - y;
			}
			finally {
				user.setPos(previous);
				user.setDeltaMovement(velocity);
				user.setOnGround(onGround);
				user.setNoGravity(true);
				user.driveNativeTravel = false;
			}
		}

		private ChunkPos swift(Snapshot shown) {
			// Re-enter somewhere this scene alone covers. Keep the holder in the test cell between inputs.
			Vec3 previous = user.position();
			if (swiftDestination == null) {
				swiftDestination = new ChunkPos(GameTestChunkTickets.offGridCell(helper, swiftLane));
				new GameTestChunkTickets(helper).holdChunk(swiftDestination);
			}
			user.setPos(swiftDestination.getMiddleBlockX() + 0.5, previous.y(), swiftDestination.getMiddleBlockZ() + 0.5);
			try {
				ChunkPos center = user.chunkPosition();
				temporal(Action.SWIFT, shown);
				return center;
			}
			finally {
				user.setPos(previous.x(), previous.y(), previous.z());
			}
		}

		private RecordingPlayer addViewer(BlockPos position) {
			RecordingPlayer viewer = new RecordingPlayer(level);
			viewer.moveTo(position.getX() + 0.5, position.getY(), position.getZ() + 0.5);
			viewer.setNoGravity(true);
			viewer.noPhysics = true;
			viewers.add(viewer);
			helper.assertTrue(level.addFreshEntity(viewer) && level.players().contains(viewer),
					"Fixture could not track its frozen viewer");
			return viewer;
		}

		private void assertViewerAwareness(RecordingPlayer viewer, boolean free) {
			TimeStopState.Awareness awareness = state.canPlayerSeeAndMove(viewer);
			TrTimeStopPlayerStatePacket latest = viewer.packets.stream().filter(TrTimeStopPlayerStatePacket.class::isInstance)
					.map(TrTimeStopPlayerStatePacket.class::cast).reduce((earlier, later) -> later)
					.orElseThrow(() -> new GameTestAssertException("No Time Stop awareness packet reached the viewer"));
			helper.assertTrue(awareness.canSee() == free && awareness.canMove() == free
					&& latest.canSee() == free && latest.canMove() == free && latest.frozenView() != free,
					"The viewer's native awareness and frozen-view packet disagree with coverage: " + latest);
		}

		private void release() {
			send(ClAbilityInputPacket.releaseHold(KEY, generation));
		}

		private LivingComponentAction slot() {
			return LivingComponentAction.getComponent(user, PowerClass.STAND);
		}

		private boolean isCharging() {
			EntityActionInstance action = slot().getAction();
			return action != null && action.getPhase() == ActionPhase.BUTTON_CHARGE;
		}

		private void startCharge() {
			nativePress(ability, InputEventType.PRESS_HOLD);
			helper.assertTrue(isCharging(), "Fixture could not start a real Time Stop charge");
		}

		private int chargeLength() {
			return Math.round(slot().getAction().getCurPhaseLength());
		}

		// This fixture advances only the initial held action. The World and hold window then advance on real level ticks.
		private void tickCharge(int ticks) {
			for (int tick = 0; tick < ticks; tick++) {
				stand.tickCount++;
				slot().tick();
			}
		}

		private Snapshot fullCharge() {
			startCharge();
			tickCharge(chargeLength());
			release();
			helper.assertTrue(requireInstance().totalTicks() == trainedTicks && !isCharging(),
					"The real full charge did not give the trained duration, or release restarted it");
			return requireSnapshot();
		}

		@Nullable
		private TimeStopState.Instance instance() {
			return state.getInstance(user.getId()).orElse(null);
		}

		private TimeStopState.Instance requireInstance() {
			TimeStopState.Instance instance = instance();
			helper.assertTrue(instance != null, "No native Time Stop instance");
			return instance;
		}

		@Nullable
		private Snapshot snapshot() {
			return ability.temporalSuspensionSnapshot(user);
		}

		private Snapshot requireSnapshot() {
			Snapshot snapshot = snapshot();
			helper.assertTrue(snapshot != null, "No live temporal suspension snapshot");
			return snapshot;
		}

		private List<Snapshot> ownerSnapshots() {
			return user.packets.stream().filter(TrTemporalSuspensionPacket.class::isInstance)
					.map(TrTemporalSuspensionPacket.class::cast).filter(packet -> packet.abilityId().equals(ability.getAbilityId()))
					.map(TrTemporalSuspensionPacket::snapshot).toList();
		}

		private void assertOwnerSnapshot(Snapshot actual) {
			var packet = new TrTemporalSuspensionPacket(ability.getAbilityId(), actual);
			helper.assertTrue(user.packets.contains(packet), "The owner did not receive the committed snapshot: " + actual);
			var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			try {
				TrTemporalSuspensionPacket.STREAM_CODEC.encode(buffer, packet);
				helper.assertTrue(packet.equals(TrTemporalSuspensionPacket.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(),
						"The owner snapshot changed on the wire: " + actual);
			}
			finally {
				buffer.release();
			}
		}

		private TrTimeStopInstancePacket nativeAdd(int instanceId) {
			return user.packets.stream().filter(TrTimeStopInstancePacket.class::isInstance)
					.map(TrTimeStopInstancePacket.class::cast).filter(packet -> packet.id() == instanceId && !packet.remove())
					.reduce((earlier, later) -> later)
					.orElseThrow(() -> new GameTestAssertException("No native add packet for instance " + instanceId));
		}

		private boolean nativeSuspendEnd(TrTimeStopInstancePacket initial) {
			return user.packets.stream().filter(TrTimeStopInstancePacket.class::isInstance)
					.map(TrTimeStopInstancePacket.class::cast)
					.anyMatch(packet -> packet.id() == initial.id() && packet.remove()
							&& packet.presentation() == SegmentPresentation.SUSPEND_END
							&& packet.segmentToken() == initial.segmentToken());
		}

		private float points() {
			return power.getCurTypeData().getAbilityLearningProgressPoints(TIME_STOP);
		}

		private void assertUnsettled(float previousStamina) {
			helper.assertTrue(power.getAbilityCooldown(TIME_STOP) == 0 && points() == initialPoints
					&& Math.abs(power.getStamina() - previousStamina) < 0.01F,
					"A segment boundary paid cooldown, learning, or an extra startup cost/refund");
		}

		private int assertSettled(Snapshot held, int usedTicks, int surcharge) {
			return assertSettled(held, usedTicks, surcharge, 1F);
		}

		private int assertSettled(Snapshot held, int usedTicks, int surcharge, float trainingMultiplier) {
			return assertSettled(held, usedTicks, surcharge, usedTicks, trainingMultiplier);
		}

		private int assertSettled(Snapshot held, int usedTicks, int surcharge, int trainingTicks, float trainingMultiplier) {
			assertCleared(held);
			int expectedCooldown = power.getAbilityCooldownShare(TimeStopCooldowns.timeStopCooldown(power, usedTicks)) + surcharge;
			TrStandAbilityCooldownPacket packet = assertCooldownSettlement(TIME_STOP, expectedCooldown);
			float expectedPoints = Math.min(TimeStopLearning.getMaxTrainingPoints(power),
					initialPoints + TimeStopLearning.learningPerTick(power) * trainingTicks * trainingMultiplier);
			float actualPoints = points();
			helper.assertTrue(Math.abs(actualPoints - expectedPoints) < 0.01F,
					"Wrong final learning for " + trainingTicks + " training ticks at " + trainingMultiplier
							+ "x: expected " + expectedPoints + " points, got " + actualPoints);
			return packet.totalCooldown();
		}

		private TrStandAbilityCooldownPacket assertCooldownSettlement(String abilityName, int expectedDuration) {
			List<SentCooldown> settlements = user.cooldowns.stream()
					.filter(sent -> sent.packet().entityId() == user.getId() && !sent.packet().resetAll()
							&& sent.packet().abilityName().equals(abilityName))
					.toList();
			helper.assertTrue(settlements.size() == 1,
					"Expected one owner cooldown settlement for " + abilityName + ", saw " + settlements);
			SentCooldown settlement = settlements.getFirst();
			TrStandAbilityCooldownPacket packet = settlement.packet();
			helper.assertTrue(packet.cooldown() == expectedDuration && packet.totalCooldown() == expectedDuration,
					"Wrong emitted settlement duration for " + abilityName + ": expected " + expectedDuration + ", got " + packet);
			// A settlement in the level pre-tick begins one game tick before the post-tick test callback.
			long elapsed = level.getGameTime() - settlement.gameTick();
			int expectedRemaining = (int) Math.max(0L, expectedDuration - elapsed);
			int remaining = power.getAbilityCooldown(abilityName);
			helper.assertTrue(elapsed >= 0 && remaining == expectedRemaining,
					"Wrong live cooldown for " + abilityName + " after " + elapsed + " ticks: expected " + expectedRemaining
							+ ", got " + remaining);
			return packet;
		}

		private void assertCleared(Snapshot held) {
			helper.assertTrue(snapshot() == null && instance() == null, "Final settlement retained the saved or active stop");
			helper.assertTrue(ownerSnapshots().stream().filter(packet -> packet.sessionId() == held.sessionId()
					&& packet.revision() > held.revision() && packet.phase() == Phase.IDLE).count() == 1,
					"Owner did not receive one terminal snapshot for the settled session");
		}

		private void after(long delay, Runnable step) {
			helper.runAfterDelay(delay, () -> guarded(step));
		}

		private void guarded(Runnable step) {
			try {
				step.run();
			}
			catch (RuntimeException | Error failure) {
				close();
				throw failure;
			}
		}

		@Override
		public void testStructureLoaded(GameTestInfo test) {}

		@Override
		public void testPassed(GameTestInfo test, GameTestRunner runner) {
			close();
		}

		@Override
		public void testFailed(GameTestInfo test, GameTestRunner runner) {
			close();
		}

		@Override
		public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
			close();
		}

		private void close() {
			if (closed) {
				return;
			}
			closed = true;
			NeoForge.EVENT_BUS.unregister(preStart);
			NeoForge.EVENT_BUS.unregister(sound);
			StandManualInput.clear(user);
			state.endAbsoluteStopForDepartingOwner(user);
			type.unsummon(user, power);
			state.removeInstance(user.getId());
			user.removeAllEffects();
			stand.discard();
			viewers.forEach(RecordingPlayer::discard);
			user.discard();
		}
	}

	private record SoundCue(String id, SoundSource source) {}

	private record SentCooldown(TrStandAbilityCooldownPacket packet, long gameTick) {}

	private static final class RecordingPlayer extends FakePlayer {
		private final List<CustomPacketPayload> packets = new ArrayList<>();
		private final List<SentCooldown> cooldowns = new ArrayList<>();

		private boolean driveNativeTravel;

		@Override
		public boolean isControlledByLocalInstance() {
			return driveNativeTravel || super.isControlledByLocalInstance();
		}

		private RecordingPlayer(ServerLevel level) {
			super(level, new GameProfile(UUID.randomUUID(), "ts-suspend-test"));
			getAbilities().instabuild = false;
			connection = new RecordingConnection(level, this);
		}
	}

	private static final class RecordingConnection extends ServerGamePacketListenerImpl {
		private final RecordingPlayer recorder;

		private RecordingConnection(ServerLevel level, RecordingPlayer player) {
			super(level.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
			recorder = player;
		}

		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			if (recorder == null) {
				return;
			}
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(sub -> send(sub, null));
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom) {
				recorder.packets.add(custom.payload());
				if (custom.payload() instanceof TrStandAbilityCooldownPacket cooldown) {
					recorder.cooldowns.add(new SentCooldown(cooldown, recorder.level().getGameTime()));
				}
			}
		}
	}
}
