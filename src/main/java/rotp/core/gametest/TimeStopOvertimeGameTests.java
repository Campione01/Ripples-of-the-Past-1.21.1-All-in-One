package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopBehaviorPolicy;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopLifecycleEvent.RemovalReason;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.event.ModEventHooks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopCooldowns;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeStopOvertimeGameTests {
	private static final PowerSkillUnlocks.Owner UNLOCKS =
			PowerSkillUnlocks.register(JojoMod.resLoc("time_stop_overtime_gametest"));
	private static final int BASE_TICKS = 100;
	private static final int CHUNK_TICKS = TimeStopOvertimePolicy.EXTENSION_TICKS;

	private TimeStopOvertimeGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theWorldWithoutOvertimeEndsAfterItsOriginalDuration(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		TimeStopState state = new TimeStopState(level);
		Player owner = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		owner.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 2, 0))));
		try {
			helper.assertTrue(level.addFreshEntity(owner), "Could not add The World's user");
			StandPower power = grantTimeStop(helper, owner);
			helper.assertTrue(RotpAddonApi.supportsFeature("time_stop_overtime_v1"), "The overtime feature is not advertised");
			int duration = 45;
			start(helper, state, owner, power, duration, 0.0F, 0.0F, null);
			for (int elapsed = 1; elapsed < duration; elapsed++) {
				state.tickLifecycle();
				TimeStopState.Instance active = state.getInstance(owner.getId()).orElseThrow();
				helper.assertTrue(active.ticksLeft() == duration - elapsed && active.totalTicks() == duration,
						"The World's native countdown changed at elapsed tick " + elapsed);
			}
			state.tickLifecycle();
			helper.assertTrue(state.getInstance(owner.getId()).isEmpty()
					&& state.getCommittedStartingAbility(owner.getId()).isEmpty(),
					"The World remained stopped after its original duration");
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 165, batch = GameTestBatches.TIME_STOP)
	public static void naturalExpiryBuysInPlaceAndSettlesOnlyAfterDecline(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		BlockPos cell = GameTestChunkTickets.offGridCell(helper, 78).atY(100);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(cell));
		RecordingPlayer owner = new RecordingPlayer(level);
		Vec3 position = Vec3.atBottomCenterOf(cell);
		owner.setPos(position);
		owner.setNoGravity(true);
		owner.noPhysics = true;
		List<TimeStopLifecycleEvent.Added> added = new ArrayList<>();
		List<TimeStopLifecycleEvent.Removed> removed = new ArrayList<>();
		List<Integer> offers = new ArrayList<>();
		List<Integer> elapsed = new ArrayList<>();
		List<Integer> resumeAtOffer = new ArrayList<>();
		List<Integer> resumeVoiceAtOffer = new ArrayList<>();
		Consumer<TimeStopLifecycleEvent.Added> onAdded = event -> {
			if (event.getLevel() == level && event.getInstance().userId() == owner.getId()) added.add(event);
		};
		Consumer<TimeStopLifecycleEvent.Removed> onRemoved = event -> {
			if (event.getLevel() == level && event.getInstance().userId() == owner.getId()) removed.add(event);
		};
		Consumer<PlayLevelSoundEvent.AtPosition> onSound = event -> {
			if (event.getLevel() == level && event.getPosition().distanceToSqr(owner.position()) < 1.0D
					&& event.getSound() != null) {
				if (event.getSound().value() == ModSoundEvents.THE_WORLD_TIME_RESUME.value()) {
					resumeAtOffer.add(offers.size());
				}
				else if (event.getSound().value() == ModSoundEvents.DIO_TIMES_UP.value()) {
					resumeVoiceAtOffer.add(offers.size());
				}
			}
		};
		NeoForge.EVENT_BUS.addListener(onAdded);
		NeoForge.EVENT_BUS.addListener(onRemoved);
		NeoForge.EVENT_BUS.addListener(onSound);
		helper.testInfo.addListener(new GameTestListener() {
			private boolean closed;

			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }

			private void close() {
				if (closed) return;
				closed = true;
				NeoForge.EVENT_BUS.unregister(onAdded);
				NeoForge.EVENT_BUS.unregister(onRemoved);
				NeoForge.EVENT_BUS.unregister(onSound);
				state.removeInstance(owner.getId());
				owner.discard();
				owner.channel.finishAndReleaseAll();
			}
		});
		helper.assertTrue(level.addFreshEntity(owner) && level.players().contains(owner), "Could not track the overtime owner");
		StandPower power = grantTimeStop(helper, owner);
		int maxPoints = TimeStopLearning.getMaxTrainingPoints(power);
		float startingPoints = maxPoints - TimeStopLearning.learningPerTick(power) * (BASE_TICKS + CHUNK_TICKS);
		power.getCurTypeData().setAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP, startingPoints, maxPoints, power);
		owner.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, BASE_TICKS, 0, false, false, true));
		start(helper, state, owner, power, BASE_TICKS, 0.0F, 0.0F, (user, expiring, priorExtensions) -> {
			offers.add(priorExtensions);
			elapsed.add(expiring.ticksPassed());
			return user == owner && expiring.ticksLeft() == 0 && priorExtensions < 2 && power.consumeStamina(10.0F);
		});
		TimeStopState.Instance base = state.getInstance(owner.getId()).orElseThrow();
		long token = state.getMovementSegmentToken(base);
		helper.assertTrue(token != 0 && TimeStopState.hasTimeStopMovement(owner), "The initial stop did not grant travel");
		helper.runAfterDelay(BASE_TICKS - 1, () -> owner.removeEffect(ModStatusEffects.TIME_STOP));
		helper.runAfterDelay(BASE_TICKS + 1, () -> checkActiveExtension(helper, state, owner, 1, token, added.size(), removed.size()));
		helper.runAfterDelay(BASE_TICKS + CHUNK_TICKS + 1,
				() -> checkActiveExtension(helper, state, owner, 2, token, added.size(), removed.size()));
		helper.runAfterDelay(BASE_TICKS + 2 * CHUNK_TICKS + 2, () -> {
			helper.assertTrue(offers.equals(List.of(0, 1, 2))
					&& elapsed.equals(List.of(BASE_TICKS, BASE_TICKS + CHUNK_TICKS, BASE_TICKS + 2 * CHUNK_TICKS)),
					"Expected one offer at each natural boundary and consecutive ordinals: " + offers + " at " + elapsed);
			helper.assertTrue(resumeAtOffer.equals(List.of(3)) && resumeVoiceAtOffer.equals(List.of(3)),
					"Resume audio fired before the actual end or repeated: " + resumeAtOffer + ", " + resumeVoiceAtOffer);
			helper.assertTrue(added.size() == 1 && removed.size() == 1 && removed.getFirst().getReason() == RemovalReason.EXPIRED
					&& removed.getFirst().getInstance().ticksPassed() == BASE_TICKS + 2 * CHUNK_TICKS,
					"Overtime did not settle the original cast once at the final expiry");
			helper.assertTrue(state.getInstance(owner.getId()).isEmpty() && !owner.hasEffect(ModStatusEffects.TIME_STOP)
					&& !TimeStopState.hasTimeStopMovement(owner) && owner.updates.stream().filter(TrTimeStopInstancePacket::remove).count() == 1,
					"The final expiry left time stopped or failed to sync removal");
			assertSettlement(helper, power, startingPoints, BASE_TICKS, BASE_TICKS + 2 * CHUNK_TICKS);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void manualResumeAndMissingOwnerCannotBuyAnotherChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		TimeStopState state = new TimeStopState(level);
		Player owner = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		owner.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 2, 0))));
		List<RemovalReason> reasons = new ArrayList<>();
		Consumer<TimeStopLifecycleEvent.Removed> onRemoved = event -> {
			if (event.getLevel() == level && event.getInstance().userId() == owner.getId()) reasons.add(event.getReason());
		};
		NeoForge.EVENT_BUS.addListener(onRemoved);
		try {
			helper.assertTrue(level.addFreshEntity(owner), "Could not add the overtime owner");
			StandPower power = grantTimeStop(helper, owner);
			helper.assertTrue(!power.isStaminaInfinite(), "The overtime owner needs finite stamina");
			float barBefore = power.getStamina();
			float cost = 30.0F;
			List<Float> barsAtPurchase = new ArrayList<>();
			var ability = power.getAbility(TimeStopLearning.TIME_STOP);
			TimeStopOvertimePolicy policy = new TimeStopOvertimePolicy() {
				@Override public boolean eligibleAtStart(LivingEntity user, TimeStopState.Instance initial) {
					return state.getCommittedStartingAbility(initial.id()).filter(ability.getAbilityId()::equals).isPresent();
				}

				@Override public boolean payForExtension(LivingEntity user, TimeStopState.Instance expires, int index) {
					barsAtPurchase.add(power.getStamina());
					return power.consumeStamina(cost);
				}
			};
			start(helper, state, owner, power, 1, 4.0F, 4.0F, policy);
			state.tickLifecycle();
			TimeStopState.Instance overtime = state.getInstance(owner.getId()).orElseThrow();
			float barAfter = power.getStamina();
			helper.assertTrue(barsAtPurchase.size() == 1 && barsAtPurchase.getFirst() < barBefore
					&& Math.abs(barsAtPurchase.getFirst() - barAfter - power.getStaminaCostShare(cost)) < 0.01F
					&& overtime.ticksLeft() == CHUNK_TICKS && overtime.staminaCostTick() == 0.0F,
					"One prepaid chunk must see the last ordinary tick's settled cost and carry no extra tick cost");
			helper.assertTrue(state.requestManualResume(owner.getId()), "A manual resume press must be accepted during overtime");
			int manualTicks = TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS;
			for (int remaining = manualTicks; remaining > 0; remaining--) {
				state.tickLifecycle();
			}
			helper.assertTrue(reasons.equals(List.of(RemovalReason.MANUAL_RESUME)) && barsAtPurchase.size() == 1
					&& Math.abs(power.getStamina() - barAfter) < 0.01F,
					"Manual resume exceeded 11 ticks, bought another segment, or refunded the consumed base duration");

			start(helper, state, owner, power, 1, 0.0F, 0.0F, policy, null);
			state.tickLifecycle();
			helper.assertTrue(reasons.equals(List.of(RemovalReason.MANUAL_RESUME, RemovalReason.EXPIRED))
					&& barsAtPurchase.size() == 1, "A stop without a committed ability reached the purchase policy");

			start(helper, state, owner, power, 1, 0.0F, 0.0F, policy);
			owner.discard();
			state.tickLifecycle();
			helper.assertTrue(reasons.equals(List.of(RemovalReason.MANUAL_RESUME, RemovalReason.EXPIRED, RemovalReason.INTERRUPTED))
					&& barsAtPurchase.size() == 1 && state.getInstance(owner.getId()).isEmpty(),
					"An interrupted stop with a stale owner reached the purchase policy");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(onRemoved);
			state.removeInstance(owner.getId());
			owner.discard();
		}
		helper.succeed();
	}

	// The server buys an owner who pays more time in the tick a stop's time runs out, and the packet that says so comes to a client one
	// tick after the countdown that client keeps has run out, whatever the delay on the way: the stop was gone from the client for a
	// tick at every boundary, and the picture began again each time with its colour back. The client waits at the boundaries where the
	// server said the stop will be extended: the last segment, which its owner cannot follow with another, ends as any stop does.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void anExtendedStopIsNotMissingFromAClientAtAnyBoundaryUntilTheStopEnds(GameTestHelper helper) {
		// more boundaries than a client waits ticks for: a wait that an extension did not end would run out
		final int extensions = TimeStopClientProtocol.waitLimit() + 5;
		final int end = CHUNK_TICKS + extensions * CHUNK_TICKS;
		for (int delay = 0; delay <= 2; delay++) {
			TimeStopState state = new TimeStopState(helper.getLevel());
			RecordingPlayer owner = joinedOwner(helper);
			ClientMirror mirror = new ClientMirror(helper, owner, delay);
			try {
				StandPower power = grantTimeStop(helper, owner);
				start(helper, state, owner, power, CHUNK_TICKS, 0.0F, 0.0F,
						TimeStopClientProtocol.policy((user, segment, prior) -> prior < extensions));
				mirror.collect(0);
				for (int tick = 1; tick <= end + delay + 2; tick++) {
					state.tickLifecycle();
					mirror.collect(tick);
					mirror.clientTick(tick);
					boolean expected = tick > delay && tick < end + delay;
					helper.assertTrue(mirror.shown() == expected, "With a delay of " + delay + " ticks the extended stop was "
							+ (expected ? "missing from the client" : "still shown by the client") + " at its tick " + tick
							+ ", the stop ending in the server's tick " + end);
				}
				List<Boolean> said = segmentsSaid(owner);
				helper.assertTrue(said.size() == extensions + 1 && said.subList(0, extensions).stream().allMatch(may -> may)
								&& !said.getLast(),
						"The segments were not said to be extended except the last, with a delay of " + delay + " ticks: " + said);
				helper.assertTrue(state.getInstance(owner.getId()).isEmpty() && !mirror.mayExtendWhenRemoved,
						"The stop did not end as the last segment its owner can buy, with a delay of " + delay + " ticks");
			}
			finally {
				state.removeInstance(owner.getId());
				TimeStopState.bindClientPhysicsLevel(null);
				owner.discard();
				owner.channel.finishAndReleaseAll();
			}
		}
		helper.succeed();
	}

	// A stop whose owner cannot buy time is not one that may be extended, whether its owner has no purchase policy or a policy that
	// says it would not pay: a client does not keep it past its countdown, and so its picture fades out before the stop's end, as
	// that of a stop without overtime does, and not after it.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aStopOfAnOwnerWhoCannotBuyTimeEndsForAClientAsAStopWithoutOvertimeDoes(GameTestHelper helper) {
		final int duration = 30;
		for (int delay = 0; delay <= 2; delay++) {
			int ticks = duration + delay + TimeStopClientProtocol.waitLimit() + 5;
			Replay without = replay(helper, delay, ticks, duration, null);
			Replay broke = replay(helper, delay, ticks, duration, TimeStopClientProtocol.policy((user, segment, prior) -> false));
			for (int tick = 1; tick <= without.shown.size(); tick++) {
				boolean expected = tick > delay && tick < duration + delay;
				helper.assertTrue(without.shown.get(tick - 1) == expected,
						"Fixture: a stop without overtime was not shown by the client as expected at its tick " + tick + " with a delay of " + delay);
			}
			helper.assertTrue(broke.said.equals(List.of(false)) && without.said.equals(List.of(false)),
					"A stop whose owner cannot buy time was said to be one that may be extended: " + broke.said + ", without overtime " + without.said);
			helper.assertTrue(broke.shown.equals(without.shown) && !broke.mayExtendWhenRemoved,
					"A client kept the stop of an owner who cannot buy time past its countdown, with a delay of " + delay + " ticks: "
							+ broke.shown + " against " + without.shown);
		}
		helper.succeed();
	}

	// The last segment its owner can buy is not kept past its countdown either: the owner who has bought every segment he can
	// follows each with one more, and the client waits for them, and the picture of the last fades out as that of any stop does.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theLastSegmentItsOwnerCanBuyEndsForAClientAsAStopWithoutOvertimeDoes(GameTestHelper helper) {
		final int bought = 2;
		final int end = CHUNK_TICKS + bought * CHUNK_TICKS;
		for (int delay = 0; delay <= 2; delay++) {
			Replay replay = replay(helper, delay, end + delay + TimeStopClientProtocol.waitLimit() + 5, CHUNK_TICKS,
					TimeStopClientProtocol.policy((user, segment, prior) -> prior < bought));
			helper.assertTrue(replay.said.equals(List.of(true, true, false)) && !replay.mayExtendWhenRemoved,
					"The segments of an owner who buys two were not said to be extended except the last: " + replay.said);
			for (int tick = 1; tick <= replay.shown.size(); tick++) {
				boolean expected = tick > delay && tick < end + delay;
				helper.assertTrue(replay.shown.get(tick - 1) == expected, "With a delay of " + delay + " ticks the last segment was "
						+ (expected ? "missing from the client" : "still shown by the client") + " at its tick " + tick
						+ ", the stop ending in the server's tick " + end);
			}
		}
		helper.succeed();
	}

	// A stop that may be extended is kept past its countdown only for the ticks a client can wait for the packet that extends or ends
	// it: a packet that never comes does not hold the picture, a packet that comes starts the wait again, and a stop that cannot be
	// extended is not held at all.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aClientKeepsAStopThatMayBeExtendedForTheWaitLimitAndNoLonger(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(helper.absolutePos(new BlockPos(0, 2, 0)));
		int id = -8_450_001;
		int limit = TimeStopClientProtocol.waitLimit();
		try {
			putClientStop(level, chunk, id, 3, true);
			assertClientShown(helper, chunk, 2 + limit, "A stop that may be extended was not kept for the whole wait");
			assertClientGone(helper, chunk, "A stop that may be extended was kept past the wait");

			putClientStop(level, chunk, id, 3, true);
			assertClientShown(helper, chunk, 2 + 5, "A stop that may be extended was not kept for its wait");
			putClientStop(level, chunk, id, 3, true);
			assertClientShown(helper, chunk, 2 + limit, "The wait of a stop that was extended did not begin again");
			assertClientGone(helper, chunk, "A stop that was extended was kept past its wait");

			putClientStop(level, chunk, id, 3, false);
			assertClientShown(helper, chunk, 2, "A stop that cannot be extended was gone before its countdown ran out");
			assertClientGone(helper, chunk, "A stop that cannot be extended was kept past its countdown");
		}
		finally {
			TimeStopState.removeClientInstance(id);
			TimeStopState.bindClientPhysicsLevel(null);
		}
		helper.succeed();
	}

	// What the server says of a stop is what a client acts on: that it may be extended while its owner can buy the next segment, on the
	// first packet and on each extension, and no longer once it is ended by hand, or removed.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theServerSaysAStopMayBeExtendedWhileItsOwnerCanBuyTimeAndNoLonger(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 5, 0.0F, 0.0F, null);
			helper.assertTrue(owner.updates.size() == 1 && !TimeStopClientProtocol.mayExtend(owner.updates.getFirst()),
					"A stop of an owner who buys no time was said to be one that may be extended: " + owner.updates);
			state.removeInstance(owner.getId());
			owner.updates.clear();

			start(helper, state, owner, power, 1, 0.0F, 0.0F, TimeStopClientProtocol.policy((user, segment, prior) -> prior < 2));
			TrTimeStopInstancePacket opening = onWire(helper, owner.updates.getFirst());
			helper.assertTrue(owner.updates.size() == 1 && opening.openingVisual() && !opening.absolute()
							&& TimeStopClientProtocol.mayExtend(opening),
					"The first packet of a stop whose owner buys time did not say it may be extended: " + opening);
			state.tickLifecycle();
			TrTimeStopInstancePacket extension = onWire(helper, owner.updates.getLast());
			helper.assertTrue(owner.updates.size() == 2 && !extension.remove() && extension.ticksLeft() == CHUNK_TICKS
							&& TimeStopClientProtocol.mayExtend(extension),
					"The packet of an extension its owner can follow with another did not say the stop may be extended again: " + extension);
			helper.assertTrue(state.requestManualResume(owner.getId()), "The stop could not be ended by hand");
			TrTimeStopInstancePacket resumed = onWire(helper, owner.updates.getLast());
			helper.assertTrue(owner.updates.size() == 3 && resumed.ticksManuallySet() && !TimeStopClientProtocol.mayExtend(resumed),
					"A stop ended by hand was said to be one that may be extended: " + resumed);
			for (int tick = 0; tick < TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS; tick++) {
				state.tickLifecycle();
			}
			TrTimeStopInstancePacket removal = onWire(helper, owner.updates.getLast());
			helper.assertTrue(removal.remove() && !TimeStopClientProtocol.mayExtend(removal) && state.getInstance(owner.getId()).isEmpty(),
					"The removal of the stop was not sent as one: " + removal);
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// A stop its owner ends by hand is not extended, and a client does not keep it past its own countdown for a packet that cannot come.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aStopEndedByHandIsNotKeptByAClientPastItsOwnCountdown(GameTestHelper helper) {
		final int delay = 1;
		final int resumedAfter = 10;
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		ClientMirror mirror = new ClientMirror(helper, owner, delay);
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 30, 0.0F, 0.0F, TimeStopClientProtocol.policy((user, segment, prior) -> true));
			mirror.collect(0);
			int lastShown = resumedAfter + TimeStopState.Instance.TIME_RESUME_FIRST_CLICK_TICKS - 1 + delay;
			for (int tick = 1; tick <= lastShown + 5; tick++) {
				state.tickLifecycle();
				if (tick == resumedAfter) {
					helper.assertTrue(state.requestManualResume(owner.getId()), "The stop could not be ended by hand");
				}
				mirror.collect(tick);
				mirror.clientTick(tick);
				boolean expected = tick > delay && tick <= lastShown;
				helper.assertTrue(mirror.shown() == expected, "The stop ended by hand was "
						+ (expected ? "missing from the client" : "still shown by the client") + " at its tick " + tick
						+ ", its countdown there running out at " + lastShown);
			}
		}
		finally {
			state.removeInstance(owner.getId());
			TimeStopState.bindClientPhysicsLevel(null);
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// A stop sent again with the flag changed (its owner ended it by hand in the opening ticks) is still the segment the client shows:
	// the client keeps the progress it counted itself, as it does when the flag stays.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aStopSentAgainWithTheFlagChangedKeepsTheProgressTheClientCounted(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos chunk = new ChunkPos(helper.absolutePos(new BlockPos(0, 2, 0)));
		int id = -8_450_002;
		try {
			putClientStop(level, chunk, id, 30, true);
			for (int tick = 0; tick < 5; tick++) {
				TimeStopState.tickClientInstances();
			}
			helper.assertTrue(TimeStopState.getClientInstance(id).orElseThrow().ticksPassed() == 5, "The client did not count its ticks");
			putClientStop(level, chunk, id, 11, false);
			TimeStopState.Instance kept = TimeStopState.getClientInstance(id).orElseThrow();
			helper.assertTrue(kept.ticksPassed() == 5 && kept.ticksLeft() == 11,
					"A stop sent again with its flag changed lost the progress the client had counted: " + kept);
		}
		finally {
			TimeStopState.removeClientInstance(id);
			TimeStopState.bindClientPhysicsLevel(null);
		}
		helper.succeed();
	}

	// What the forecast says is for the picture alone: an owner whose forecast says no and who pays is extended, one whose forecast says
	// yes and who does not pay is not, and the forecast is never taken for the purchase, which would pay for a segment twice.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theForecastOfAPolicyNeverDecidesWhetherItsStopIsExtended(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		AtomicInteger purchases = new AtomicInteger();
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 1, 0.0F, 0.0F, TimeStopClientProtocol.policy(
					(user, segment, prior) -> false, (user, expiring, prior) -> purchases.incrementAndGet() > 0));
			helper.assertTrue(purchases.get() == 0 && segmentsSaid(owner).equals(List.of(false)),
					"The forecast of an owner who would pay bought, or said yes: " + segmentsSaid(owner) + " after " + purchases.get());
			state.tickLifecycle();
			TimeStopState.Instance extended = state.getInstance(owner.getId()).orElse(null);
			helper.assertTrue(extended != null && extended.ticksLeft() == CHUNK_TICKS && purchases.get() == 1
							&& segmentsSaid(owner).equals(List.of(false, false)),
					"An owner whose forecast said no, and who paid, was not extended once: " + extended + " after " + purchases.get());
			state.removeInstance(owner.getId());
			owner.updates.clear();

			start(helper, state, owner, power, 1, 0.0F, 0.0F, TimeStopClientProtocol.policy(
					(user, segment, prior) -> true, (user, expiring, prior) -> purchases.incrementAndGet() < 0));
			helper.assertTrue(purchases.get() == 1 && segmentsSaid(owner).equals(List.of(true)),
					"The forecast of an owner who would not pay bought, or said no: " + segmentsSaid(owner) + " after " + purchases.get());
			state.tickLifecycle();
			helper.assertTrue(state.getInstance(owner.getId()).isEmpty() && purchases.get() == 2 && owner.updates.getLast().remove(),
					"An owner whose forecast said yes, and who did not pay, was extended or was asked to pay more than once: "
							+ purchases.get());
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// A forecast that fails is no reason for a stop not to start or not to be extended: the stop is sent as one that may not be extended.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aForecastThatFailsIsAStopThatMayNotBeExtendedAndNothingMore(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 1, 0.0F, 0.0F, TimeStopClientProtocol.policy(
					(user, segment, prior) -> { throw new IllegalStateException("The forecast of the game test fails"); },
					(user, expiring, prior) -> prior < 1));
			helper.assertTrue(state.getInstance(owner.getId()).isPresent() && segmentsSaid(owner).equals(List.of(false)),
					"A stop whose forecast failed did not start as one that may not be extended: " + segmentsSaid(owner));
			state.tickLifecycle();
			TimeStopState.Instance extended = state.getInstance(owner.getId()).orElse(null);
			helper.assertTrue(extended != null && extended.ticksLeft() == CHUNK_TICKS && segmentsSaid(owner).equals(List.of(false, false)),
					"A stop whose forecast failed was not extended as its owner paid, or was sent as one that may be: " + extended + " "
							+ segmentsSaid(owner));
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// A policy that only pays, and does not forecast, is sent to the clients as one that may be extended, as every stop of an overtime
	// owner was before the forecast: the core cannot tell, and the lesser harm is a picture that waits for an extension that does not come.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aPolicyThatDoesNotForecastIsSentAsOneThatMayBeExtended(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 1, 0.0F, 0.0F, (user, expiring, prior) -> prior < 1);
			helper.assertTrue(segmentsSaid(owner).equals(List.of(true)),
					"A policy that does not forecast was not sent as one that may be extended: " + segmentsSaid(owner));
			state.tickLifecycle();
			TimeStopState.Instance extended = state.getInstance(owner.getId()).orElse(null);
			helper.assertTrue(extended != null && extended.ticksLeft() == CHUNK_TICKS && segmentsSaid(owner).equals(List.of(true, true)),
					"A policy that does not forecast was not extended as it paid, or was not sent as one that may be extended again: "
							+ extended + " " + segmentsSaid(owner));
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// The forecast is asked again for every packet that sends the stop, with the stop as it is sent and the extensions bought so far,
	// and a player who joins in the middle of the stop is sent what is so then.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theForecastIsAskedAgainForEveryPacketThatSendsTheStop(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		AtomicBoolean affords = new AtomicBoolean(true);
		List<List<Integer>> asked = new ArrayList<>();
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 1, 0.0F, 0.0F, TimeStopClientProtocol.policy((user, segment, prior) -> {
				asked.add(List.of(segment.id(), segment.ticksLeft(), prior));
				return affords.get();
			}, (user, expiring, prior) -> prior < 3));
			state.tickLifecycle();
			affords.set(false);
			state.resendActiveInstancesToPlayer(owner);
			affords.set(true);
			state.resendActiveInstancesToPlayer(owner);
			int id = owner.getId();
			helper.assertTrue(asked.equals(List.of(List.of(id, 1, 0), List.of(id, CHUNK_TICKS, 1), List.of(id, CHUNK_TICKS, 1),
							List.of(id, CHUNK_TICKS, 1))),
					"The forecast was not asked once for each packet, with the stop as it was sent: " + asked);
			helper.assertTrue(segmentsSaid(owner).equals(List.of(true, true, false, true)),
					"A packet did not say what the forecast said when it was sent: " + segmentsSaid(owner));
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	// What the core knows is part of the forecast: an owner who has lost his Stand cannot buy the next segment, whatever his policy
	// says, and a stop sent to a player after that is not one that may be extended.
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void anOwnerWhoHasLostTheStandIsNotSaidToExtendHisStop(GameTestHelper helper) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, 30, 0.0F, 0.0F, TimeStopClientProtocol.policy((user, segment, prior) -> true));
			helper.assertTrue(segmentsSaid(owner).equals(List.of(true)),
					"Fixture: a stop whose owner can buy time was not said to be one that may be extended: " + segmentsSaid(owner));
			helper.assertTrue(StandPowerTransitions.extract(power, JojoMod.resLoc("the_world")).status()
							== StandPowerTransitions.Status.APPLIED,
					"Fixture: the Stand could not be taken from the owner");
			state.resendActiveInstancesToPlayer(owner);
			helper.assertTrue(segmentsSaid(owner).equals(List.of(true, false)),
					"A stop whose owner has lost his Stand was said to be one that may be extended: " + segmentsSaid(owner));
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
		helper.succeed();
	}

	private static StandPower grantTimeStop(GameTestHelper helper, Player owner) {
		StandPower power = PowerClass.STAND.attachGet(owner);
		var type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Could not grant The World");
		power.setResolveLevel(power.getMaxResolveLevel());
		UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
		power.setStamina(power.getMaxStamina());
		return power;
	}

	private static void start(GameTestHelper helper, TimeStopState state, Player owner, StandPower power, int duration,
			float tickCost, float startupCost, @Nullable TimeStopOvertimePolicy policy) {
		var ability = power.getAbility(TimeStopLearning.TIME_STOP);
		helper.assertTrue(ability != null && ability.isAbilityUnlocked(power), "The overtime test needs an unlocked Time Stop");
		start(helper, state, owner, power, duration, tickCost, startupCost, policy, ability);
	}

	private static void start(GameTestHelper helper, TimeStopState state, Player owner, StandPower power, int duration,
			float tickCost, float startupCost, @Nullable TimeStopOvertimePolicy policy, @Nullable Ability ability) {
		var behavior = policy == null ? new TimeStopBehaviorPolicy() {} : new TimeStopBehaviorPolicy() {
			@Override public TimeStopOvertimePolicy overtime() { return policy; }
		};
		Runnable restore = TimeStopBehaviorPolicies.overrideForGameTest(JojoMod.resLoc("the_world"), behavior);
		try {
			var instance = new TimeStopState.Instance(owner.getId(), duration, duration, owner.chunkPosition(), 2,
					owner.getId(), "the_world_time_stop", tickCost).withStandSkin(power).withArea(owner.chunkPosition(), 1);
			helper.assertTrue(state.commitPreStart(ModEventHooks.onTimeStopPreStart(helper.getLevel(), instance), ability, startupCost),
					"The overtime test stop was refused");
		}
		finally {
			restore.run();
		}
	}

	private static void assertSettlement(GameTestHelper helper, StandPower power, float startingPoints, int ordinaryTicks, int elapsedTicks) {
		float points = power.getCurTypeData().getAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP);
		float expectedPoints = startingPoints + TimeStopLearning.learningPerTick(power) * ordinaryTicks;
		helper.assertTrue(Math.abs(points - expectedPoints) < 0.01F
				&& TimeStopLearning.getSavedTimeStopTicks(power) <= TimeStopLearning.getMaxTimeStopTicks(power),
				"Time Stop trained beyond its ordinary duration");
		int cooldown = power.getAbilityCooldownShare(TimeStopCooldowns.timeStopCooldown(power, elapsedTicks));
		helper.assertTrue(power.getAbilityCooldownTotal(TimeStopLearning.TIME_STOP) == cooldown,
				"Time Stop cooldown did not include the full active duration");
	}

	private static void checkActiveExtension(GameTestHelper helper, TimeStopState state, RecordingPlayer owner, int number,
			long token, int added, int removed) {
		TimeStopState.Instance active = state.getInstance(owner.getId()).orElseThrow();
		helper.assertTrue(added == 1 && removed == 0 && owner.updates.size() == number + 1
				&& owner.updates.getFirst().openingVisual(), "The extension replayed the stop lifecycle or its opening");
		TrTimeStopInstancePacket packet = owner.updates.get(number);
		helper.assertTrue(!packet.remove() && !packet.openingVisual() && packet.segmentToken() == token
				&& packet.ticksLeft() == CHUNK_TICKS && packet.ticksPassed() == BASE_TICKS + (number - 1) * CHUNK_TICKS
				&& packet.totalTicks() == BASE_TICKS + number * CHUNK_TICKS && state.getMovementSegmentToken(active) == token,
				"The extension packet did not update the original segment and cumulative ticks");
		MobEffectInstance effect = owner.getEffect(ModStatusEffects.TIME_STOP);
		helper.assertTrue(effect != null && effect.getDuration() >= active.ticksLeft() && TimeStopState.hasTimeStopMovement(owner),
				"TIME_STOP effect and movement did not cover the extended segment");
	}

	// what the server said of the stop in each packet that sets it (not the one that removes it): whether it may be extended
	private static List<Boolean> segmentsSaid(RecordingPlayer owner) {
		return owner.updates.stream().filter(packet -> !packet.remove()).map(TimeStopClientProtocol::mayExtend).toList();
	}

	private record Replay(List<Boolean> shown, List<Boolean> said, boolean mayExtendWhenRemoved) {}

	// One stop from its start to ticks later, as a client sees it: whether it is shown at each client tick, what the server said of it
	// in each packet that sets it, and whether the client was told it may be extended when it was removed
	private static Replay replay(GameTestHelper helper, int delay, int ticks, int duration, @Nullable TimeStopOvertimePolicy policy) {
		TimeStopState state = new TimeStopState(helper.getLevel());
		RecordingPlayer owner = joinedOwner(helper);
		ClientMirror mirror = new ClientMirror(helper, owner, delay);
		List<Boolean> shown = new ArrayList<>();
		try {
			StandPower power = grantTimeStop(helper, owner);
			start(helper, state, owner, power, duration, 0.0F, 0.0F, policy);
			mirror.collect(0);
			for (int tick = 1; tick <= ticks; tick++) {
				state.tickLifecycle();
				mirror.collect(tick);
				mirror.clientTick(tick);
				shown.add(mirror.shown());
			}
			return new Replay(shown, segmentsSaid(owner), mirror.mayExtendWhenRemoved);
		}
		finally {
			state.removeInstance(owner.getId());
			TimeStopState.removeClientInstance(owner.getId());
			TimeStopState.bindClientPhysicsLevel(null);
			owner.discard();
			owner.channel.finishAndReleaseAll();
		}
	}

	private static RecordingPlayer joinedOwner(GameTestHelper helper) {
		RecordingPlayer owner = new RecordingPlayer(helper.getLevel());
		owner.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 2, 0))));
		owner.setNoGravity(true);
		owner.noPhysics = true;
		helper.assertTrue(helper.getLevel().addFreshEntity(owner) && helper.getLevel().players().contains(owner),
				"Could not track the overtime owner");
		return owner;
	}

	private static TrTimeStopInstancePacket onWire(GameTestHelper helper, TrTimeStopInstancePacket sent) {
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			var codec = TrTimeStopInstancePacket.Handler.STREAM_CODEC;
			codec.encode(buffer, sent);
			TrTimeStopInstancePacket decoded = codec.decode(buffer);
			helper.assertTrue(sent.equals(decoded) && !buffer.isReadable(),
					"The native instance packet changed on the wire: " + sent + " became " + decoded);
			return decoded;
		}
		finally {
			buffer.release();
		}
	}

	private static void putClientStop(ServerLevel level, ChunkPos chunk, int id, int ticks, boolean mayExtend) {
		TimeStopState.putClientInstance(level, new TimeStopState.Instance(id, ticks, ticks, chunk, 1, -1, "gametest_client_wait"),
				TimeStopClientProtocol.segment(mayExtend, 77L));
	}

	private static void assertClientShown(GameTestHelper helper, ChunkPos chunk, int ticks, String message) {
		for (int tick = 1; tick <= ticks; tick++) {
			TimeStopState.tickClientInstances();
			helper.assertTrue(TimeStopState.getClientDisplayInstance(chunk).isPresent(),
					message + ", gone at client tick " + tick + " of " + ticks);
		}
	}

	private static void assertClientGone(GameTestHelper helper, ChunkPos chunk, String message) {
		TimeStopState.tickClientInstances();
		helper.assertTrue(TimeStopState.getClientDisplayInstance(chunk).isEmpty(), message);
	}

	// A client of one stop: the packets of a server tick come to it one tick after that tick and a delay later, and a client tick
	// applies the packets that came and then counts the stop down, as the client does (a packet is handled before the tick after it).
	private static final class ClientMirror {
		private final GameTestHelper helper;
		private final RecordingPlayer owner;
		private final int delay;
		private final List<TrTimeStopInstancePacket> waiting = new ArrayList<>();
		private final List<Integer> dueAt = new ArrayList<>();
		private int collected;
		private boolean mayExtendWhenRemoved;

		private ClientMirror(GameTestHelper helper, RecordingPlayer owner, int delay) {
			this.helper = helper;
			this.owner = owner;
			this.delay = delay;
		}

		private void collect(int serverTick) {
			for (; collected < owner.updates.size(); collected++) {
				waiting.add(owner.updates.get(collected));
				dueAt.add(serverTick + 1 + delay);
			}
		}

		private void clientTick(int tick) {
			while (!waiting.isEmpty() && dueAt.getFirst() <= tick) {
				dueAt.removeFirst();
				apply(waiting.removeFirst());
			}
			TimeStopState.tickClientInstances();
		}

		private boolean shown() {
			return TimeStopState.getClientDisplayInstance(owner.chunkPosition()).isPresent();
		}

		private void apply(TrTimeStopInstancePacket sent) {
			TrTimeStopInstancePacket packet = onWire(helper, sent);
			if (packet.remove()) {
				mayExtendWhenRemoved = TimeStopClientProtocol.mayExtend(TimeStopState.getClientSegment(packet.id()));
				TimeStopState.removeClientInstance(packet.id());
			}
			else {
				TimeStopState.putClientInstance(helper.getLevel(), packet.toInstance(), TimeStopClientProtocol.segmentOf(packet));
			}
		}
	}

	private static final class RecordingPlayer extends FakePlayer {
		private final EmbeddedChannel channel;
		private final List<TrTimeStopInstancePacket> updates = new ArrayList<>();

		private RecordingPlayer(ServerLevel level) {
			super(level, new GameProfile(UUID.randomUUID(), "ts-overtime-test"));
			getAbilities().instabuild = false;
			Connection transport = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(transport);
			connection = new ServerGamePacketListenerImpl(level.getServer(), transport, this,
					CommonListenerCookie.createInitial(getGameProfile(), false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) { record(packet); }
			};
		}

		private void record(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::record);
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrTimeStopInstancePacket stop && stop.id() == getId()) {
				updates.add(stop);
			}
		}
	}
}
