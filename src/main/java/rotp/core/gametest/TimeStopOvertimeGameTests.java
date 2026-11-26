package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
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
