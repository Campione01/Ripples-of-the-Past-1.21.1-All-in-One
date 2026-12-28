package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.timestop.TimeStopState.Instance;

/**
 * A Stand that an add-on lets move in stopped time (a movement authorizer, and an exemption from the absolute stop) while
 * the stop holds its user: the user stands still and acts through the Stand. The fixture's free Stands are those of a
 * user carrying {@link #FREE_STAND}, as Gold Experience Requiem's is. Each test puts its stops and ends them in one tick.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandMovesInStoppedTimeGameTests {
	private static final String SOURCE = "stand_moves_in_stopped_time_gametest";
	private static final String FREE_STAND = SOURCE + "_free_stand";
	// apart from the ids the other time stop tests use
	private static final AtomicInteger NEXT_ID = new AtomicInteger(-8_600_000);

	static {
		TimeStopEntityMovementAuthorizers.register(JojoMod.resLoc(SOURCE), StandMovesInStoppedTimeGameTests::isFreeStand);
		// the user stays exempt from the world rules that keep to the general exemption; only his Stand is free of the
		// absolute stop (Over Heaven's), as the owner's rule for Gold Experience Requiem says
		WorldStateExemptions.register(JojoMod.resLoc(SOURCE),
				entity -> entity.getTags().contains(FREE_STAND) || isFreeStand(entity),
				StandMovesInStoppedTimeGameTests::isFreeStand);
	}

	private StandMovesInStoppedTimeGameTests() {}

	private static boolean isFreeStand(Entity entity) {
		return entity instanceof StandEntity stand && stand.getUser() != null && stand.getUser().getTags().contains(FREE_STAND);
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void anAbsoluteStopHoldsTheUserOfAStandItLeavesFree(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Actor user = scene.actor(true);
			Actor other = scene.actor(false);
			helper.assertTrue(WorldStateExemptions.isExempt(user.player) && !WorldStateExemptions.isExemptFromAbsoluteStop(user.player)
							&& WorldStateExemptions.isExemptFromAbsoluteStop(user.stand) && !WorldStateExemptions.isExemptFromAbsoluteStop(other.stand),
					"Fixture: the exemption is not the user's general one with his Stand's absolute one");
			scene.putStop(true);
			scene.assertFrozen(user.player, true, "user of a Stand the absolute stop leaves free");
			scene.assertFrozen(user.stand, false, "Stand the absolute stop leaves free");
			scene.assertFrozen(other.player, true, "user of a Stand the absolute stop holds");
			scene.assertFrozen(other.stand, true, "Stand the absolute stop holds");
			helper.assertTrue(WorldStateExemptions.isExempt(user.player),
					"The user lost his exemption from the world rules that are not the absolute stop");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void aHeldUserSeesThroughAStandHeControlsThatMovesInTheStop(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Boolean> allowView = viewConfig();
		boolean previous = allowView.get();
		try (Scene scene = new Scene(helper)) {
			allowView.set(false);
			Actor user = scene.actor(true);
			Actor other = scene.actor(false);
			for (boolean absolute : List.of(false, true)) {
				String stop = absolute ? "absolute stop" : "ordinary stop";
				scene.putStop(absolute);
				helper.assertTrue(scene.state.canPlayerSeeAndMove(user.player).equals(new TimeStopState.Awareness(false, false))
								&& scene.state.shouldFreezePlayerView(user.player),
						"The held user does not lose sight and get the still frame in an " + stop + " before he controls his Stand: "
								+ scene.state.canPlayerSeeAndMove(user.player));

				StandEntityManualControlToggle.on(scene.level, user.stand);
				helper.assertTrue(EntityComponentController.getControlTarget(user.player) == user.stand,
						"Fixture: the held user did not take his Stand over in an " + stop);
				TimeStopState.Awareness controlling = scene.state.canPlayerSeeAndMove(user.player);
				helper.assertTrue(controlling.equals(new TimeStopState.Awareness(true, false))
								&& !scene.state.shouldFreezePlayerView(user.player),
						"The held user who controls a Stand that moves in an " + stop + " does not see the stopped world through it: "
								+ controlling + ", still frame " + scene.state.shouldFreezePlayerView(user.player));

				StandEntityManualControlToggle.off(scene.level, user.stand, false);
				helper.assertTrue(scene.state.canPlayerSeeAndMove(user.player).equals(new TimeStopState.Awareness(false, false))
								&& scene.state.shouldFreezePlayerView(user.player),
						"The held user who went back to his body in an " + stop + " keeps the sight of the Stand he left");

				StandEntityManualControlToggle.on(scene.level, other.stand);
				helper.assertTrue(scene.state.canPlayerSeeAndMove(other.player).equals(new TimeStopState.Awareness(false, false))
								&& scene.state.shouldFreezePlayerView(other.player),
						"A held user who controls a Stand the " + stop + " holds too sees through it");
				StandEntityManualControlToggle.off(scene.level, other.stand, false);
				scene.endStops();
			}
		}
		finally {
			allowView.set(previous);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.ABSOLUTE_TIME_STOP)
	public static void aHeldUsersStandKeepsItsAbilitiesWhileItMovesInTheStop(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Actor user = scene.actor(true);
			Actor other = scene.actor(false);
			for (boolean absolute : List.of(false, true)) {
				String stop = absolute ? "absolute stop" : "ordinary stop";
				scene.putStop(absolute);
				helper.assertTrue(scene.state.shouldFreeze(user.player) && !scene.state.shouldFreeze(user.stand)
								&& scene.state.shouldFreeze(other.stand),
						"Fixture: the " + stop + " does not hold the user and his free Stand's neighbour only");
				ConditionCheck free = user.power.getAbility("manual_control").checkConditions(user.power);
				helper.assertTrue(free.isPositive(),
						"A held user was refused the ability of his Stand that moves in an " + stop + ": " + free.getWarning());
				ConditionCheck held = other.power.getAbility("manual_control").checkConditions(other.power);
				helper.assertTrue(!held.isPositive(),
						"A held user whose Stand the " + stop + " holds too was let use its ability");
				scene.endStops();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aHeldUsersQueuedPressGoesOffThroughAStandThatMovesInTheStop(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Actor user = scene.actor(true);
			Actor other = scene.actor(false);
			scene.putStop(false);
			for (Actor actor : List.of(other, user)) {
				EntityActionInputState input = actor.player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
				input.inputBuffer.bufferClickInput(actor.power.getAbility("manual_control").getAbilityId());
				scene.forgetResolvedMoves(actor.power);
				input.tick();
				boolean controlled = EntityComponentController.getControlTarget(actor.player) == actor.stand;
				if (actor == other) {
					helper.assertTrue(!controlled, "A held user's queued press went off through a Stand the stop holds too");
					input.inputBuffer.clear();
				}
				else {
					helper.assertTrue(controlled,
							"A held user's queued press waited for the stop to end although his Stand moves in it");
				}
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aStandThatMovesInTheStopIsNotPresentedFrozenWhileItsUserIs(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Actor user = scene.actor(true);
			Actor other = scene.actor(false);
			scene.putStop(false);
			boolean userFrozen = TimeStopState.shouldFreezeClientPresentation(user.player, user.player, false);
			boolean standFrozen = TimeStopState.shouldFreezeClientPresentation(user.stand, user.player, false);
			boolean otherFrozen = TimeStopState.shouldFreezeClientPresentation(other.stand, user.player, false);
			helper.assertTrue(userFrozen && !standFrozen && otherFrozen,
					"The Stand that moves in the stop is drawn as frozen as its user: user " + userFrozen + ", Stand " + standFrozen
							+ ", a Stand the stop holds " + otherFrozen);
			helper.assertTrue(!TimeStopState.shouldFreezeClientEntity(user.stand) && TimeStopState.shouldFreezeClientEntity(user.player),
					"Fixture: the client's own rule does not let the Stand move and hold its user");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aRewindLeavesTheStopOfAUserItDoesNotReach(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Actor spared = scene.actor(false);
			Actor reached = scene.actor(false);
			Instance sparedStop = scene.putStop(false, spared.player.getId(), spared.player.getId());
			Instance reachedStop = scene.putStop(false, reached.player.getId(), reached.player.getId());
			long rewindPoint = scene.level.getGameTime() - 1;
			AABB area = new AABB(scene.position, scene.position).inflate(4.0);
			RewindAppliedEvent.post(null, scene.level, rewindPoint, area, JojoMod.resLoc(SOURCE), Set.of(),
					Set.of(spared.player.getUUID()));
			helper.assertTrue(scene.state.getInstance(reachedStop.id()).isEmpty(),
					"Control: the rewind did not end the stop of a user it reached");
			helper.assertTrue(scene.state.getInstance(sparedStop.id()).isPresent(),
					"The rewind ended the stop of a user whose time ability it did not reach");
		}
		helper.succeed();
	}

	private static ModConfigSpec.ConfigValue<Boolean> viewConfig() {
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Time Stop", "frozenPlayersCanSee"));
	}

	private record Actor(FakePlayer player, StandPower power, StandEntity stand) {}

	private static final class Scene implements AutoCloseable {
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final TimeStopState state;
		private final Vec3 position;
		private final List<Actor> actors = new ArrayList<>();
		private final List<Integer> stops = new ArrayList<>();
		private final List<LivingEntity> stoppers = new ArrayList<>();
		private boolean closed;

		private Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
			position = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		}

		// a user with Star Platinum out; his Stand is free in the stops of this test when it is marked
		private Actor actor(boolean standIsFree) {
			FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stand-in-stop"));
			player.setNoGravity(true);
			player.noPhysics = true;
			player.setPos(position);
			if (standIsFree) {
				player.addTag(FREE_STAND);
			}
			helper.assertTrue(level.addFreshEntity(player), "Fixture could not add its user");
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			StandPower power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED, "Fixture could not grant Star Platinum");
			power.setStamina(power.getMaxStamina());
			helper.assertTrue(type.summon(player, power), "Fixture could not summon the Stand");
			StandEntity stand = power.getSummonedStandEntity();
			helper.assertTrue(stand != null, "Fixture did not create the Stand entity");
			stand.setPos(position);
			stand.summonLockTicks = 0;
			stand.gradualSummonWeaknessTicks = 0;
			Actor actor = new Actor(player, power, stand);
			actors.add(actor);
			return actor;
		}

		// A stop nobody holds. An absolute stop ends only with its owner (removeInstance leaves it for the next lifecycle
		// tick, and the tests that run after this one in this tick would meet it), so it gets an owner that never joins
		// the level: nobody is bound to it, and it interrupts no stop of another test.
		private Instance putStop(boolean absolute) {
			if (!absolute) {
				return putStop(false, NEXT_ID.getAndDecrement(), -1);
			}
			ArmorStand stopper = new ArmorStand(level, position.x, position.y, position.z);
			stoppers.add(stopper);
			return putStop(absolute, stopper.getId(), stopper.getId());
		}

		private Instance putStop(boolean absolute, int id, int userId) {
			Instance draft = new Instance(id, 40, 40, new ChunkPos(BlockPos.containing(position)), 1, userId, SOURCE)
					.withAbsolute(absolute);
			helper.assertTrue(state.tryPutInstance(draft), "Fixture could not put the stop");
			Instance put = state.getInstance(id).orElseThrow(() -> new AssertionError("Missing stop " + id));
			TimeStopState.putClientInstance(level, put);
			stops.add(id);
			return put;
		}

		private void endStops() {
			for (LivingEntity stopper : stoppers) {
				state.endAbsoluteStopForDepartingOwner(stopper);
			}
			stoppers.clear();
			List<Integer> left = new ArrayList<>();
			for (int id : stops) {
				state.removeInstance(id);
				TimeStopState.removeClientInstance(id);
				if (state.getInstance(id).isPresent()) {
					left.add(id);
				}
			}
			stops.clear();
			helper.assertTrue(left.isEmpty(),
					"Fixture: the stops " + left + " outlive their test, and the tests that run after it in this tick meet them");
		}

		private void assertFrozen(Entity entity, boolean expected, String role) {
			helper.assertTrue(state.shouldFreeze(entity) == expected,
					"Server freeze rule disagreed for the " + role + ": expected " + (expected ? "held" : "free"));
			helper.assertTrue(TimeStopState.shouldFreezeClientEntity(entity) == expected,
					"Client freeze rule disagreed for the " + role + ": expected " + (expected ? "held" : "free"));
		}

		// the power resolves its keys once a tick (Power.updateAvailableMoves), and the test does not tick it
		private void forgetResolvedMoves(Power<?> power) {
			try {
				Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
				cached.setAccessible(true);
				cached.setBoolean(power, false);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
			}
		}

		@Override
		public void close() {
			if (closed) {
				return;
			}
			closed = true;
			try {
				endStops();
			}
			finally {
				for (Actor actor : actors) {
					if (actor.player.hasData(ModDataAttachmentTypes.CONTROLLER)) {
						actor.player.getData(ModDataAttachmentTypes.CONTROLLER).stopControlling();
					}
					StandEntityManualControlToggle.off(level, actor.stand, false);
					if (actor.power.isSummoned()) {
						actor.power.getPowerType().forceUnsummon(actor.player, actor.power);
					}
					actor.stand.discard();
					actor.player.discard();
				}
			}
		}
	}
}
