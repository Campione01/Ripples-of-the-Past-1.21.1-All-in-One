package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.TimeStopAwareness;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopBehaviorPolicy;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopLifecycleEvent.RemovalReason;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.RoadRollerEntity;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.customobjects.entity_projectile.SpaceRipperStingyEyesEntity;
import rotp.core.event.ModEventHooks;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModItems;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.s2c.TrTimeStopInstancePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.movement_input_sync.PlayerMovementInputData;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.Instance;
import rotp.core.subsystems.timestop.TimeStopVehicles;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AbsoluteTimeStopGameTests {
	private static final String SOURCE = "absolute_time_stop_gametest";
	private static final String AUTHORIZED = SOURCE + "_authorized";
	private static final String AWARE = SOURCE + "_aware";
	private static final String EXEMPT = SOURCE + "_exempt";
	private static final PowerSkillUnlocks.Owner UNLOCKS = PowerSkillUnlocks.register(JojoMod.resLoc(SOURCE));
	private static final TimeStopBehaviorPolicy ABSOLUTE = new TimeStopBehaviorPolicy() {
		@Override public boolean absolute() { return true; }
	};
	private static final TimeStopBehaviorPolicy ORDINARY = new TimeStopBehaviorPolicy() {};

	static {
		TimeStopEntityMovementAuthorizers.register(JojoMod.resLoc(SOURCE), entity -> entity.getTags().contains(AUTHORIZED));
		TimeStopAwarenessProviders.register(JojoMod.resLoc(SOURCE),
				player -> player.getTags().contains(AWARE) ? TimeStopAwareness.FULL : TimeStopAwareness.NONE);
		WorldStateExemptions.register(JojoMod.resLoc(SOURCE), entity -> entity.getTags().contains(EXEMPT)
				|| entity instanceof StandEntity stand && stand.getUser() != null
						&& stand.getUser().getTags().contains(EXEMPT));
	}

	private AbsoluteTimeStopGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absolutePolicyFlagRoundTripsToClient(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			RecordingPlayer bystander = scene.player();
			Instance started = scene.cast(holder, ABSOLUTE);
			helper.assertTrue(started.absolute(), "The held ability did not commit its policy's absolute flag");
			TrTimeStopInstancePacket received = scene.mirror(bystander, started);
			helper.assertTrue(received.absolute() && received.toInstance().absolute(),
					"The native add packet lost the absolute flag before client physics");
			scene.assertFrozen(bystander, true, "ordinary bystander");
			scene.assertFrozen(holder.player, false, "absolute owner");
			scene.end(holder);

			Stopper disabled = scene.stopper("the_world");
			Instance ordinary = scene.cast(disabled, ORDINARY);
			TrTimeStopInstancePacket disabledPacket = scene.mirror(bystander, ordinary);
			helper.assertTrue(!ordinary.absolute() && !disabledPacket.absolute() && !disabledPacket.toInstance().absolute(),
					"The default or disabled policy did not make an ordinary cast on both sides");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopBlocksOwnStopMovement(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Stopper nested = scene.stopper("star_platinum");
			scene.mirror(holder.player, scene.install(holder, true, 100));
			Instance own = scene.install(nested, false, 80);
			scene.mirror(nested.player, own);
			helper.assertTrue(nested.player.hasEffect(ModStatusEffects.TIME_STOP)
							&& scene.state.getInstance(own.id()).isPresent(),
					"Fixture did not grant both an ordinary stop and its TIME_STOP movement effect");
			scene.assertFrozen(nested.player, true, "user with his own ordinary stop");
			scene.assertFrozen(holder.player, false, "absolute owner under a nested ordinary stop");
			helper.assertTrue(scene.state.canPlayerSeeAndMove(nested.player).equals(new TimeStopState.Awareness(true, false)),
					"The nested stopper did not keep sight while losing movement");
			helper.assertTrue(!scene.state.requestManualResume(nested.player) && !scene.state.requestManualResume(nested.id())
							&& scene.require(nested).equals(own),
					"A frozen stopper shortened the ordinary stop by pressing resume");
			RecordingPlayer player = nested.player;
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
			player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0, 0));
			helper.assertTrue(!player.isUsingItem(), "The frozen stopper raised a shield");
			player.setOnGround(false);
			player.setDeltaMovement(0, -0.2, 0);
			PlayerMovementInputData input = PlayerMovementInputData.get(player);
			input.timeStopFloatActive = true;
			helper.assertTrue(!TimeStopState.applyTimeStopFloat(player, true) && !input.timeStopFloatActive
							&& player.getDeltaMovement().y == -0.2,
					"A stale sprint-float input lifted the frozen stopper");
			scene.end(holder);
			player.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 2, 0, 0));
			helper.assertTrue(player.isUsingItem(), "The same shield press failed after the absolute stop ended");
			player.stopUsingItem();
			player.setDeltaMovement(0, -0.2, 0);
			helper.assertTrue(TimeStopState.applyTimeStopFloat(player, true) && player.getDeltaMovement().y > 0,
					"The ordinary stopper could no longer sprint-float after the absolute stop ended");
		}
		helper.succeed();
	}

	/** The player's own client floats by the same rule; a motion sent on top came a tick late and took their steps back. */
	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void theFloatInOnesOwnStopIsNotSentToThePlayer(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<JojoModConfig.TimeStopMovementMode> mode = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Stand settings", "Time Stop", "ownerMovementMode"));
		JojoModConfig.TimeStopMovementMode before = mode.get();
		mode.set(JojoModConfig.TimeStopMovementMode.LEGACY_SPRINT_FLOAT);
		try (Scene scene = new Scene(helper)) {
			Stopper owner = scene.stopper("the_world");
			scene.install(owner, false, 100);
			RecordingPlayer player = owner.player;
			PlayerMovementInputData input = PlayerMovementInputData.get(player);
			input.setValues(0, 0, true, false, true);
			player.setOnGround(false);
			player.setDeltaMovement(0.1, -0.2, 0);
			player.hurtMarked = false;
			scene.state.tickLifecycle();
			helper.assertTrue(input.timeStopFloatActive && player.getDeltaMovement().y > 0,
					"Setup: sprint and jump held do not lift the stopper: " + player.getDeltaMovement());
			helper.assertTrue(!player.hurtMarked, "The server sends the floating stopper a motion");
		}
		finally {
			mode.set(before);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopRejectsForeignTimeStopActions(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Stopper platinum = scene.stopper("star_platinum");
			scene.summon(platinum);
			List<Stopper> targets = List.of(platinum, scene.stopper("the_world"));
			for (Stopper target : targets) {
				helper.assertTrue(target.power.getAbility(TimeStopLearning.TIME_STOP).checkConditions(target.power).isPositive(),
						"Fixture did not admit the time stop before coverage for " + target.type.getId());
			}
			Instance absolute = scene.install(holder, true, 100);
			for (Stopper target : targets) {
				RecordingPlayer user = target.player;
				TimeStopAbility ability = (TimeStopAbility) target.power.getAbility(TimeStopLearning.TIME_STOP);
				LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);
				float stamina = target.power.getStamina();
				helper.assertTrue(scene.state.canPlayerSeeAndMove(user).equals(new TimeStopState.Awareness(true, false))
								&& !ability.checkMainModLogicConditions(target.power).isPositive(),
						"The frozen stopper lost sight or could still select Time Stop for " + target.type.getId());
				BufferingState press = BufferingState.clickCanBuffer();
				helper.assertTrue(ability.onKeyPress(scene.level, user, null, InputMethod.HOLD, 0, press) == null
								&& !press.isActionSuccess && !press.shouldBuffer && slot.getAction() == null,
						"A direct press started or queued a time stop for " + target.type.getId());
				// A perform callback already in flight must refuse before PreStart or payment.
				Consumer<TimeStopLifecycleEvent.PreStart> unexpectedStart = event -> {
					if (event.getLevel() == scene.level && event.getInstance().userId() == target.id()) {
						helper.fail("The frozen perform reached PreStart for " + target.type.getId());
					}
				};
				NeoForge.EVENT_BUS.addListener(unexpectedStart);
				try {
					var action = new TimeStopAbility.TimeStopAction(ability) {
						{
							performer = user;
							powerUser.setEntity(user);
						}
					};
					ability.initActionFromConfig(action, scene.level, user, user);
					action.setStartingPhase();
					action.actionPerformStart();
				}
				finally {
					NeoForge.EVENT_BUS.unregister(unexpectedStart);
					slot.setAction(null, SyncType.NO_SYNC);
				}
				Instance draft = new Instance(target.id(), 60, 60, user.chunkPosition(), 1, target.id(), SOURCE)
						.withStandSkin(target.power);
				helper.assertTrue(!scene.state.commitPreStart(ModEventHooks.onTimeStopPreStart(scene.level, draft), ability)
								&& scene.state.getInstance(target.id()).isEmpty() && !user.hasEffect(ModStatusEffects.TIME_STOP)
								&& target.power.getStamina() == stamina && !target.power.isAbilityOnCooldown(TimeStopLearning.TIME_STOP)
								&& scene.require(holder).equals(absolute),
						"The frozen stopper committed a draft, paid for a cast or changed the absolute stop");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopDiscardsHeldAndBufferedInputs(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("star_platinum");
			Stopper target = scene.stopper("the_world");
			RecordingPlayer user = target.player;
			var registered = target.power.getAbility(TimeStopLearning.TIME_STOP);
			TimeStopAbility ability = new TimeStopAbility(registered.abilityType, registered.abilityId) {
				@Override public EntityActionInstance createActionObj() {
					return new TimeStopAction(this) {
						@Override public void onButtonStopHold() {
							helper.fail("A frozen release invoked the ability's fire callback");
						}
					};
				}
			};
			short heldKey = 41;
			short queuedKey = 42;
			EntityActionInputState input = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
			LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);
			HeldInputEntry held = AbilityInput.keyPress(heldKey, ability, user, null, InputMethod.HOLD, 0,
					BufferingState.clickCanBuffer(), registered.abilityId);
			EntityActionInstance charge = slot.getAction();
			helper.assertTrue(held != null && held.action == charge && charge != null
							&& charge.getPhase() == ActionPhase.BUTTON_CHARGE && ability.canFireReleasedHold(charge),
					"Fixture could not hold an eligible time stop");
			slot.tick();
			float progress = charge.getPhaseTick();
			float stamina = target.power.getStamina();
			Runnable queue = () -> input.heldKeys.put(queuedKey, new HeldInputEntry(queuedKey, PowerClass.STAND,
					input.inputBuffer.bufferHeldInput(registered.abilityId)));
			queue.run();
			scene.install(holder, true, 100);
			helper.assertTrue(!input.heldKeys.containsKey(queuedKey), "The queued key survived the start of an absolute stop");
			slot.tick();
			helper.assertTrue(slot.getAction() == charge && slot.isActionPausedInStoppedTime()
							&& charge.getPhaseTick() == progress && !ability.canFireReleasedHold(charge),
					"The existing charge advanced or could fire during an absolute stop");
			Consumer<RipplesAbilityKeyPressEvent> unexpectedPress = event -> {
				if (event.getEntity() == user) helper.fail("A frozen or discarded press reached the ability event");
			};
			NeoForge.EVENT_BUS.addListener(unexpectedPress);
			try {
				BufferingState blocked = BufferingState.clickCanBuffer();
				helper.assertTrue(AbilityInput.keyPress(queuedKey, registered, user, null, InputMethod.HOLD, 0,
								blocked, registered.abilityId) == null && !blocked.shouldBuffer && !blocked.isActionSuccess,
						"A new time stop press was accepted during an absolute stop");
				queue.run();
				input.tick();
				helper.assertTrue(!input.heldKeys.containsKey(queuedKey), "Frozen input kept a queued hold until thaw");
				queue.run();
				input.inputBuffer.tickInputBuffer(input);
				helper.assertTrue(!input.heldKeys.containsKey(queuedKey), "A direct buffer tick retained the queued key");
				helper.assertTrue(AbilityInput.keyReleaseFromNetwork(heldKey, user) && !input.heldKeys.containsKey(heldKey)
								&& charge.isOver(), "The matching frozen release left its charge armed");
				slot.tick();
				scene.end(holder);
				input.tick();
				slot.tick();
				helper.assertTrue(slot.getAction() == null && scene.state.getInstance(target.id()).isEmpty()
								&& target.power.getStamina() == stamina && !target.power.isAbilityOnCooldown(TimeStopLearning.TIME_STOP),
						"The frozen charge fired, charged stamina or started a cooldown after thaw");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(unexpectedPress);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopRejectsLegacyMovementOverrides(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Player holder = scene.plainPlayer();
			RecordingPlayer aware = scene.player();
			aware.addTag(AWARE);
			Entity authorized = scene.entity(EntityType.PIG.create(scene.level));
			authorized.addTag(AUTHORIZED);
			Entity enderman = scene.entity(EntityType.ENDERMAN.create(scene.level));
			KnifeEntity foreignKnife = scene.knife(aware);
			var config = JojoModConfig.getCommonConfigInstance(false);
			helper.assertTrue(config.endermenBeyondTimeSpace.get(),
					"Fixture requires the enabled Enderman time-stop rule");
			helper.assertTrue(config.ownerVehicleMode.get() == TimeStopVehicles.Mode.DONOR_SPECIALS,
					"Fixture requires the default Road Roller rider exception");

			RoadRollerEntity roller = new RoadRollerEntity(scene.level);
			roller.setOwner(holder);
			scene.entity(roller);
			RoadRollerEntity clientRoller = new RoadRollerEntity(scene.level);
			clientRoller.setPos(roller.position());
			try {
				helper.assertTrue(holder.startRiding(roller, true) && roller.getFirstPassenger() == holder,
						"Fixture could not mount the stop owner on the Road Roller");
				scene.mirror(aware, scene.install(holder, false, 100));
				for (Entity entity : List.of(authorized, enderman, foreignKnife, roller)) {
					scene.assertFrozen(entity, false, "ordinary-stop legacy mover " + entity.getType());
				}
				// A client can still hold the ordinary stop's positive vehicle tracking flag when the true stop arrives.
				clientRoller.setMovingWithRiderInStoppedTime(roller.isMovingWithRiderInStoppedTime());
				helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(clientRoller),
						"Fixture did not mirror the ordinary stop's Road Roller movement flag");
				helper.assertTrue(scene.state.canPlayerSeeAndMove(aware).equals(TimeStopState.Awareness.FREE),
						"Fixture's ordinary stop did not honor the awareness provider");
				scene.end(holder);

				scene.mirror(aware, scene.install(holder, true, 100));
				for (Entity entity : List.of(authorized, enderman, foreignKnife, roller)) {
					scene.assertFrozen(entity, true, "absolute-stop legacy mover " + entity.getType());
				}
				helper.assertTrue(TimeStopState.shouldFreezeClientEntity(clientRoller),
						"A stale client rider flag moved a Road Roller inside the absolute stop");
				scene.assertFrozen(holder, false, "absolute owner mounted on the frozen Road Roller");
				scene.assertFrozen(aware, true, "player authorized by an awareness provider");
				helper.assertTrue(scene.state.canPlayerSeeAndMove(aware).equals(new TimeStopState.Awareness(true, false)),
						"A movement denial also removed the provider's sight");
			}
			finally {
				holder.stopRiding();
				clientRoller.discard();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopAllowsOwnerBoundCreativeAndWorldExemptions(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Stopper exempt = scene.stopper("star_platinum");
			exempt.player.addTag(EXEMPT);
			RecordingPlayer creative = scene.player();
			creative.gameType = GameType.CREATIVE;
			RecordingPlayer spectator = scene.player();
			spectator.gameType = GameType.SPECTATOR;
			Entity holderStand = scene.summon(holder);
			Entity exemptStand = scene.summon(exempt);
			KnifeEntity holderKnife = scene.knife(holder.player);
			Entity eyeRay = scene.entity(new SpaceRipperStingyEyesEntity(scene.level, holder.player, true));
			Entity exemptMob = scene.entity(EntityType.PIG.create(scene.level));
			exemptMob.addTag(EXEMPT);
			Entity bystander = scene.entity(EntityType.PIG.create(scene.level));

			scene.mirror(holder.player, scene.install(holder, true, 100));
			scene.assertFrozen(holder.player, false, "owner");
			scene.assertFrozen(holderStand, false, "owner's Stand");
			scene.assertFrozen(holderKnife, false, "owner's knife");
			scene.assertFrozen(eyeRay, false, "owner-bound eye ray");
			scene.assertFrozen(creative, false, "creative player");
			scene.assertFrozen(spectator, false, "spectator player");
			scene.assertFrozen(exempt.player, false, "world-state exempt player");
			scene.assertFrozen(exemptStand, false, "world-state exempt player's Stand");
			scene.assertFrozen(exemptMob, false, "world-state exempt mob");
			scene.assertFrozen(bystander, true, "unexempt bystander");
			helper.assertTrue(scene.state.canPlayerSeeAndMove(exempt.player).equals(TimeStopState.Awareness.FREE),
					"World-state exemption did not keep full awareness without a time-stop effect");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStartInterruptsEveryCoveringOrdinaryStop(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, helper.absolutePos(new BlockPos(1, 2, 1)), true)) {
			Stopper holder = scene.stopper("the_world");
			holder.player.addTag(AWARE);
			Stopper first = scene.stopper("star_platinum");
			Stopper second = scene.stopper("star_platinum");
			Stopper distant = scene.stopper("star_platinum");
			distant.player.setPos(scene.position.add(80, 0, 0));
			scene.install(first, false, 80, 0.0F, 100.0F);
			scene.install(second, false, 90, 0.0F, 100.0F);
			scene.install(distant, false, 95);
			for (int tick = 0; tick < 6; tick++) scene.state.tickLifecycle();
			helper.assertTrue(scene.state.canPlayerSeeAndMove(holder.player).equals(TimeStopState.Awareness.FREE)
							&& !scene.state.shouldFreeze(first.player) && !scene.state.shouldFreeze(second.player),
					"Entering an ordinary stop as an authorized mover already disrupted a stopper");
			float firstStamina = first.power.getStamina();
			float secondStamina = second.power.getStamina();
			float firstTraining = scene.training(first);
			float secondTraining = scene.training(second);
			List<TimeStopLifecycleEvent.Removed> ended = new ArrayList<>();
			List<TimeStopLifecycleEvent.Intruded> intrusions = new ArrayList<>();
			List<PlayLevelSoundEvent.AtPosition> resumes = new ArrayList<>();
			Consumer<TimeStopLifecycleEvent.Removed> onRemoved = event -> {
				if (event.getLevel() == scene.level && (event.getInstance().id() == first.id()
						|| event.getInstance().id() == second.id())) ended.add(event);
			};
			Consumer<TimeStopLifecycleEvent.Intruded> onIntruded = event -> {
				if (event.getLevel() == scene.level && event.getIntrudingInstance().id() == holder.id()) intrusions.add(event);
			};
			Consumer<PlayLevelSoundEvent.AtPosition> onSound = event -> {
				if (event.getLevel() == scene.level && event.getPosition().distanceToSqr(scene.position) < 1.0
						&& event.getSound() != null
						&& (event.getSound().value() == ModSoundEvents.STAR_PLATINUM_TIME_RESUME.value()
								|| event.getSound().value() == ModSoundEvents.THE_WORLD_TIME_RESUME.value())) resumes.add(event);
			};
			NeoForge.EVENT_BUS.addListener(onRemoved);
			NeoForge.EVENT_BUS.addListener(onIntruded);
			NeoForge.EVENT_BUS.addListener(onSound);
			Instance absolute;
			try {
				absolute = scene.install(holder, true, 100);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(onRemoved);
				NeoForge.EVENT_BUS.unregister(onIntruded);
				NeoForge.EVENT_BUS.unregister(onSound);
			}
			for (Stopper original : List.of(first, second)) {
				helper.assertTrue(scene.state.getInstance(original.id()).isEmpty(),
						"Intrusion left a covering ordinary stop running: " + original.id());
				helper.assertTrue(ended.stream().filter(event -> event.getInstance().id() == original.id()
								&& event.getReason() == RemovalReason.INTERRUPTED && !event.getInstance().refundUnusedStartCost())
								.count() == 1, "The covering stop did not end exactly once as interrupted without refund");
				helper.assertTrue(intrusions.stream().filter(event -> event.getInstance().id() == original.id())
								.count() == 1, "The interrupted owner did not receive exactly one intrusion event");
				helper.assertTrue(original.player.actionBarKeys.stream()
								.filter("message.rotp_twoh.time_stop_intruded"::equals).count() == 1,
						"The interrupted owner did not receive exactly one intrusion action-bar message");
				helper.assertTrue(scene.state.canPlayerSeeAndMove(original.player).equals(new TimeStopState.Awareness(true, false)),
						"The interrupted owner should still see but be frozen");
				helper.assertTrue(original.power.isAbilityOnCooldown(TimeStopLearning.TIME_STOP),
						"The interrupted owner did not receive cooldown");
				List<TrTimeStopInstancePacket> packets = original.player.stops;
				int add = packets.indexOf(original.player.latestAdd(absolute.id()));
				int remove = packets.indexOf(packets.stream().filter(packet -> packet.id() == original.id() && packet.remove())
						.findFirst().orElse(null));
				helper.assertTrue(add >= 0 && remove > add, "The client saw the old stop end before the absolute stop arrived");
			}
			helper.assertTrue(ended.size() == 2 && intrusions.size() == 2 && resumes.isEmpty()
							&& first.power.getStamina() == firstStamina && second.power.getStamina() == secondStamina
							&& scene.training(first) > firstTraining && scene.training(second) > secondTraining,
					"Intrusion leaked refund or resume presentation, duplicated settlement, or lost training");
			helper.assertTrue(scene.state.getInstance(distant.id()).isPresent(), "Intrusion ended a non-covering stop");
			scene.end(holder);
			helper.assertTrue(!scene.state.isTimeStopped(first.player) && !scene.state.shouldFreeze(first.player),
					"The interrupted owner stayed frozen after the absolute stop ended");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 85, batch = GameTestBatches.TIME_STOP)
	public static void nestedOrdinaryStopCountsAndCharges(GameTestHelper helper) {
		BlockPos cell = GameTestChunkTickets.offGridCell(helper, 81).atY(100);
		Scene scene = new Scene(helper, cell, false);
		helper.testInfo.addListener(new GameTestListener() {
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { scene.close(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { scene.close(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { scene.close(); }
		});
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(cell));
		Stopper holder = scene.stopper("the_world");
		// FakePlayer.tick() is a no-op. A regular mock player follows the real Stand stamina tick path.
		Player nested = scene.plainPlayer();
		StandPower nestedPower = scene.grantStopper(nested, "the_world");
		ChunkPos footprint = new ChunkPos(cell);
		scene.install(holder.player, scene.draft(holder.player, true, 100, 0.0F).withArea(footprint, 1), 0.0F);
		// Model an existing stop whose owner is now covered, without casting a new one while frozen.
		float tickCost = TimeStopLearning.getTimeStopStaminaCostTick(nestedPower);
		scene.install(nested, scene.draft(nested, false, 80, tickCost).withArea(footprint, 1), 0.0F);
		helper.runAfterDelay(1, () -> {
			int startingTicks = scene.require(nested).ticksLeft();
			float startingStamina = nestedPower.getStamina();
			helper.runAfterDelay(3, () -> {
				int remaining = scene.require(nested).ticksLeft();
				float remainingStamina = nestedPower.getStamina();
				helper.assertTrue(remaining == startingTicks - 3,
						"The nested ordinary stop countdown changed from " + startingTicks + " to " + remaining);
				helper.assertTrue(remainingStamina < startingStamina,
						"The nested owner's ticking cost did not reduce stamina from " + startingStamina + " to " + remainingStamina);
				helper.assertTrue(scene.require(holder).absolute() && scene.state.shouldFreeze(nested),
						"The nested ordinary stop ended or bypassed its covering absolute stop");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void everyForeignAbsoluteStopMustAllowMovement(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper first = scene.stopper("the_world");
			Stopper second = scene.stopper("star_platinum");
			scene.mirror(first.player, scene.install(first, true, 95));
			scene.mirror(second.player, scene.install(second, true, 100));
			scene.assertFrozen(first.player, true, "first absolute user under second absolute stop");
			scene.assertFrozen(second.player, true, "second absolute user under first absolute stop");
			scene.end(second);
			scene.assertFrozen(first.player, false, "first user after foreign absolute stop ended");
			scene.assertFrozen(second.player, true, "second user still under first absolute stop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopSurvivesNullification(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Stopper ordinary = scene.stopper("star_platinum");
			RecordingPlayer nullifier = scene.player();
			nullifier.addTag(EXEMPT);
			scene.install(holder, true, 100);
			scene.install(ordinary, false, 90);
			StandNullificationEvent.post(nullifier, scene.position, 4.0, JojoMod.resLoc(SOURCE));
			helper.assertTrue(scene.require(holder).ticksLeft() == 100,
					"The nullification step ended or shortened the absolute stop");
			helper.assertTrue(scene.state.getInstance(ordinary.id()).isEmpty(),
					"Control: the nullification step did not reach the overlapping ordinary stop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopSurvivesRewind(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Stopper ordinary = scene.stopper("star_platinum");
			Instance absolute = scene.install(holder, true, 100);
			Instance normal = scene.install(ordinary, false, 90);
			long rewindPoint = scene.level.getGameTime() - 1;
			AABB area = new AABB(scene.position, scene.position).inflate(4.0);
			helper.assertTrue(scene.state.endsOnRewind(normal, rewindPoint, area)
							&& !scene.state.endsOnRewind(absolute, rewindPoint, area),
					"The core's rewind preflight did not keep the absolute stop");
			RewindAppliedEvent.post(null, scene.level, rewindPoint, area, JojoMod.resLoc(SOURCE));
			helper.assertTrue(scene.require(holder).equals(absolute),
					"The core's RewindAppliedEvent answer changed the absolute stop");
			helper.assertTrue(scene.state.getInstance(ordinary.id()).isEmpty(),
					"Control: the rewind did not end the eligible ordinary stop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopSurvivesDirectRemoval(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper holder = scene.stopper("the_world");
			Instance absolute = scene.install(holder, true, 100);
			scene.state.removeInstance(holder.id());
			helper.assertTrue(scene.require(holder).equals(absolute), "An ID-only removal ended the absolute stop");
			scene.state.removeInstance(holder.id(), RemovalReason.INTERRUPTED);
			helper.assertTrue(scene.require(holder).equals(absolute), "An explicit interrupted removal ended the absolute stop");
			scene.state.removeInstance(holder.id(), RemovalReason.SUSPENDED);
			helper.assertTrue(scene.require(holder).equals(absolute), "An add-on could suspend the absolute stop by ID");
			helper.assertTrue(!scene.state.requestManualResume(holder.id()) && scene.require(holder).equals(absolute),
					"An ID-only manual resume shortened the absolute stop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteStopExpiresAndResumes(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, helper.absolutePos(new BlockPos(1, 2, 1)), true)) {
			Stopper expiring = scene.stopper("the_world");
			Stopper resuming = scene.stopper("star_platinum");
			List<RemovalReason> reasons = new ArrayList<>();
			Consumer<TimeStopLifecycleEvent.Removed> removed = event -> {
				if (event.getLevel() == scene.level && (event.getInstance().id() == expiring.id()
						|| event.getInstance().id() == resuming.id())) reasons.add(event.getReason());
			};
			NeoForge.EVENT_BUS.addListener(removed);
			try {
				scene.install(expiring, true, 2);
				scene.state.tickLifecycle();
				helper.assertTrue(scene.require(expiring).ticksLeft() == 1 && scene.require(expiring).absolute(),
						"The absolute mark did not survive a natural countdown tick");
				scene.state.tickLifecycle();
				helper.assertTrue(scene.state.getInstance(expiring.id()).isEmpty(), "The absolute stop did not expire");

				scene.install(resuming, true, 80);
				helper.assertTrue(scene.state.requestManualResume(resuming.player)
								&& scene.require(resuming).ticksLeft() == 11 && scene.require(resuming).absolute(),
						"The owner could not shorten an absolute stop by the normal first press");
				helper.assertTrue(scene.state.requestManualResume(resuming.player), "The owner could not resume immediately");
				scene.state.tickLifecycle();
				helper.assertTrue(scene.state.getInstance(resuming.id()).isEmpty()
								&& reasons.equals(List.of(RemovalReason.EXPIRED, RemovalReason.MANUAL_RESUME)),
						"Native expiry or the owner's resume did not settle exactly once: " + reasons);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(removed);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void absoluteOvertimeKeepsItsOwnerAndFlag(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, helper.absolutePos(new BlockPos(1, 2, 1)), true)) {
			Stopper holder = scene.stopper("the_world");
			Stopper nested = scene.stopper("star_platinum");
			List<LivingEntity> chargedOwners = new ArrayList<>();
			TimeStopOvertimePolicy payment = (owner, expiring, priorExtensions) -> {
				chargedOwners.add(owner);
				StandPower power = StandPower.get(owner);
				power.setStamina(power.getStamina() - 7.0F);
				return true;
			};
			Runnable restore = TimeStopBehaviorPolicies.overrideForGameTest(holder.type.getId(), new TimeStopBehaviorPolicy() {
				@Override public TimeStopOvertimePolicy overtime() { return payment; }
			});
			try {
				scene.install(holder, true, 2);
			}
			finally {
				restore.run();
			}
			scene.install(nested, false, 20);
			float holderStamina = holder.power.getStamina();
			float nestedStamina = nested.power.getStamina();
			scene.state.tickLifecycle();
			scene.state.tickLifecycle();
			Instance extended = scene.require(holder);
			scene.mirror(holder.player, extended);
			helper.assertTrue(chargedOwners.equals(List.of(holder.player)) && holder.power.getStamina() == holderStamina - 7.0F
							&& nested.power.getStamina() == nestedStamina,
					"Absolute overtime charged a different user or charged more than once");
			helper.assertTrue(extended.absolute() && extended.ticksLeft() == TimeStopOvertimePolicy.EXTENSION_TICKS
							&& scene.require(nested).ticksLeft() == 18,
					"Overtime changed the absolute flag or the nested stop's own countdown");
			scene.assertFrozen(nested.player, true, "nested ordinary owner during absolute overtime");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void ordinaryStopKeepsLegacyMovement(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Stopper world = scene.stopper("the_world");
			Stopper starPlatinum = scene.stopper("star_platinum");
			RecordingPlayer bystander = scene.player();
			scene.mirror(world.player, scene.install(world, false, 100));
			scene.mirror(starPlatinum.player, scene.install(starPlatinum, false, 80));
			scene.assertFrozen(world.player, false, "The World ordinary stopper");
			scene.assertFrozen(starPlatinum.player, false, "Star Platinum with its ordinary movement grant");
			scene.assertFrozen(bystander, true, "ordinary bystander");
			helper.assertTrue(scene.state.canPlayerSeeAndMove(starPlatinum.player).equals(TimeStopState.Awareness.FREE),
					"Star Platinum lost ordinary stopped-time movement or sight");
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final TimeStopState state;
		private final Vec3 position;
		private final List<Entity> entities = new ArrayList<>();
		private final List<RecordingPlayer> players = new ArrayList<>();
		private final List<Stopper> stoppers = new ArrayList<>();

		private boolean closed;

		private Scene(GameTestHelper helper) {
			this(helper, helper.absolutePos(new BlockPos(1, 2, 1)), false);
		}

		private Scene(GameTestHelper helper, BlockPos cell, boolean detached) {
			this.helper = helper;
			level = helper.getLevel();
			state = detached ? new TimeStopState(level) : level.getData(ModDataAttachmentTypes.TIME_STOP.get());
			position = Vec3.atBottomCenterOf(cell);
		}

		private RecordingPlayer player() {
			RecordingPlayer player = new RecordingPlayer(level);
			players.add(player);
			player.setNoGravity(true);
			player.noPhysics = true;
			player.setPos(position);
			helper.assertTrue(level.addFreshEntity(player) && level.players().contains(player),
					"Fixture could not add its in-memory server player");
			return player;
		}

		private Player plainPlayer() {
			Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
			player.setNoGravity(true);
			player.noPhysics = true;
			entity(player);
			return player;
		}

		private Entity entity(Entity entity) {
			if (entity == null) throw new AssertionError("Fixture could not make its entity");
			entities.add(entity);
			entity.setPos(position);
			helper.assertTrue(level.addFreshEntity(entity), "Fixture could not add " + entity.getType());
			return entity;
		}

		private Stopper stopper(String standName) {
			RecordingPlayer player = player();
			StandPower power = grantStopper(player, standName);
			Stopper owner = new Stopper(player, power.getPowerType(), power);
			stoppers.add(owner);
			return owner;
		}

		private StandPower grantStopper(Player player, String standName) {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standName));
			StandPower power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
							== StandPowerTransitions.Status.APPLIED, "Fixture could not grant " + standName);
			power.setResolveLevel("star_platinum".equals(standName) ? 4 : 3);
			UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
			power.getCurTypeData().setAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP, 60,
					TimeStopLearning.getMaxTrainingPoints(power), power);
			power.setStamina(power.getMaxStamina() / 2.0F);
			TimeStopAbility ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
			helper.assertTrue(ability != null && ability.isAbilityUnlocked(power) && !power.isStaminaInfinite(),
					"Fixture requires an unlocked normal-cost time stop for " + standName);
			return power;
		}

		private Entity summon(Stopper stopper) {
			helper.assertTrue(stopper.type.summon(stopper.player, stopper.power), "Fixture could not summon the Stand");
			Entity stand = stopper.power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Fixture did not create the Stand entity");
			stand.setPos(position);
			return stand;
		}

		private KnifeEntity knife(LivingEntity owner) {
			KnifeEntity knife = new KnifeEntity(level, owner, new ItemStack(ModItems.KNIFE.get()));
			knife.setTimeStopFlightTicks(20);
			entity(knife);
			return knife;
		}

		private Instance cast(Stopper owner, TimeStopBehaviorPolicy policy) {
			return cast(owner.player, owner.power, policy);
		}

		private Instance cast(Player owner, StandPower power, TimeStopBehaviorPolicy policy) {
			Runnable restore = TimeStopBehaviorPolicies.overrideForGameTest(power.getPowerType().getId(), policy);
			Consumer<TimeStopLifecycleEvent.PreStart> isolate = event -> {
				if (event.getLevel() == level && event.getInstance().userId() == owner.getId()) {
					event.setInstance(event.getInstance().withArea(owner.chunkPosition(), 1));
				}
			};
			NeoForge.EVENT_BUS.addListener(isolate);
			LivingComponentAction component = LivingComponentAction.getComponent(owner, PowerClass.STAND);
			try {
				TimeStopAbility ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
				var action = ability.initActionOnAbilityUse(level, owner, owner, null);
				component.setAction(action, owner, SyncType.NO_SYNC);
				for (int tick = 0; tick < 60 && component.getAction() == action && !action.isOver(); tick++) component.tick();
				return require(owner);
			}
			finally {
				component.setAction(null, SyncType.NO_SYNC);
				NeoForge.EVENT_BUS.unregister(isolate);
				restore.run();
			}
		}

		private Instance install(Stopper owner, boolean absolute, int ticks) {
			return install(owner, absolute, ticks, 0.0F, 0.0F);
		}

		private Instance install(Stopper owner, boolean absolute, int ticks, float tickCost, float startupCharge) {
			return install(owner.player, absolute, ticks, tickCost, startupCharge);
		}

		private Instance install(Player owner, boolean absolute, int ticks) {
			return install(owner, absolute, ticks, 0.0F, 0.0F);
		}

		private Instance install(Player owner, boolean absolute, int ticks, float tickCost, float startupCharge) {
			return install(owner, draft(owner, absolute, ticks, tickCost), startupCharge);
		}

		private Instance draft(Player owner, boolean absolute, int ticks, float tickCost) {
			int id = owner.getId();
			return new Instance(id, ticks, ticks, owner.chunkPosition(), 1,
					id, SOURCE, id, id, tickCost).withStandSkin(StandPower.get(owner)).withAbsolute(absolute);
		}

		private Instance install(Player owner, Instance draft, float startupCharge) {
			StandPower power = StandPower.get(owner);
			owner.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 200, 0, false, false, true));
			if (startupCharge > 0.0F) power.setStamina(power.getStamina() - startupCharge);
			boolean committed = startupCharge > 0.0F
					? state.commitPreStart(ModEventHooks.onTimeStopPreStart(level, draft),
							power.getAbility(TimeStopLearning.TIME_STOP), startupCharge, 10.0F)
					: state.tryPutInstance(draft);
			helper.assertTrue(committed, "Fixture could not put the stop");
			return require(owner);
		}

		private Instance require(Stopper owner) {
			return require(owner.player);
		}

		private Instance require(Player owner) {
			return state.getInstance(owner.getId()).orElseThrow(() -> new AssertionError("Missing stop for " + owner.getId()));
		}

		private float training(Stopper owner) {
			return owner.power.getCurTypeData().getAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP);
		}

		private TrTimeStopInstancePacket mirror(RecordingPlayer viewer, Instance instance) {
			TrTimeStopInstancePacket sent = viewer.latestAdd(instance.id());
			helper.assertTrue(sent != null, "No native instance packet reached the fixture viewer for " + instance.id());
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
			try {
				var codec = TrTimeStopInstancePacket.Handler.STREAM_CODEC;
				codec.encode(buffer, sent);
				TrTimeStopInstancePacket decoded = codec.decode(buffer);
				helper.assertTrue(sent.equals(decoded) && !buffer.isReadable(), "The native instance packet changed on the wire");
				TimeStopState.putClientInstance(level, decoded.toInstance(),
						new TimeStopState.ClientSegment(decoded.presentation(), decoded.segmentToken()));
				return decoded;
			}
			finally {
				buffer.release();
			}
		}

		private void assertFrozen(Entity entity, boolean expected, String role) {
			helper.assertTrue(state.shouldFreeze(entity) == expected, "Server freeze rule disagreed for " + role);
			helper.assertTrue(TimeStopState.shouldFreezeClientEntity(entity) == expected, "Client freeze rule disagreed for " + role);
		}

		private void end(Stopper owner) {
			end(owner.player);
		}

		private void end(Player owner) {
			state.endAbsoluteStopForDepartingOwner(owner);
			state.removeInstance(owner.getId());
			TimeStopState.removeClientInstance(owner.getId());
		}

		@Override
		public void close() {
			if (closed) return;
			closed = true;
			for (Stopper stopper : stoppers) end(stopper);
			for (Stopper stopper : stoppers) {
				if (stopper.power.isSummoned()) stopper.type.forceUnsummon(stopper.player, stopper.power);
			}
			for (Entity entity : entities) {
				if (entity instanceof Player player) end(player);
				entity.discard();
			}
			for (RecordingPlayer player : players) {
				player.discard();
				player.channel.finishAndReleaseAll();
			}
		}
	}

	private record Stopper(RecordingPlayer player, StandType type, StandPower power) {
		private int id() { return player.getId(); }
	}

	private static final class RecordingPlayer extends FakePlayer {
		private final List<TrTimeStopInstancePacket> stops = new ArrayList<>();
		private final List<String> actionBarKeys = new ArrayList<>();
		private final EmbeddedChannel channel;
		private GameType gameType = GameType.SURVIVAL;

		private RecordingPlayer(ServerLevel level) {
			super(level, new GameProfile(UUID.randomUUID(), "ts-absolute-test"));
			getAbilities().instabuild = false;
			Connection transport = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(transport);
			connection = new ServerGamePacketListenerImpl(level.getServer(), transport, this,
					CommonListenerCookie.createInitial(getGameProfile(), false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) { record(packet); }
			};
		}

		@Override
		public void displayClientMessage(Component message, boolean actionBar) {
			if (actionBar && message.getContents() instanceof TranslatableContents translated) {
				actionBarKeys.add(translated.getKey());
			}
		}

		@Override
		public boolean isCreative() {
			return gameType == GameType.CREATIVE;
		}

		@Override
		public boolean isSpectator() {
			return gameType == GameType.SPECTATOR;
		}

		private void record(Packet<?> packet) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::record);
			}
			else if (packet instanceof ClientboundCustomPayloadPacket custom
					&& custom.payload() instanceof TrTimeStopInstancePacket stop) {
				stops.add(stop);
			}
		}

		private TrTimeStopInstancePacket latestAdd(int instanceId) {
			for (int index = stops.size() - 1; index >= 0; index--) {
				TrTimeStopInstancePacket packet = stops.get(index);
				if (packet.id() == instanceId && !packet.remove()) return packet;
			}
			return null;
		}
	}
}
