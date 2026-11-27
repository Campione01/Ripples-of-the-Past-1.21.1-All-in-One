package rotp.core.gametest;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.event.ModEventHooks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldEffectsGameTests {
	private static final String FIXTURE_MOD = "world_effects_game_test";
	private static final ChunkPos FAR_AWAY = new ChunkPos(50412, 50412);
	private static final PowerSkillUnlocks.Owner TEST_UNLOCKS =
			PowerSkillUnlocks.register(JojoMod.resLoc("world_effects_gametest"));

	@GameTest(template = "empty")
	public static void worldEffectProviderListsAndResolvesOccurrences(GameTestHelper helper) {
		Player owner = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Player actor = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		AtomicReference<String> id = new AtomicReference<>("first");
		AtomicReference<Double> maximum = new AtomicReference<>(5.0);
		AtomicInteger calls = new AtomicInteger();
		AtomicReference<Double> lastValue = new AtomicReference<>();
		Component name = Component.literal("Test acceleration");
		ServerLevel level = helper.getLevel();
		try (var registration = WorldEffects.register(FIXTURE_MOD, queryLevel -> {
			helper.assertTrue(queryLevel == level, "The provider must receive the queried level");
			return List.of(new WorldEffects.Effect(id.get(), owner, WorldEffects.Type.TIME_ACCELERATION, name,
					new WorldEffects.Magnitude(3, "multiplier"), new WorldEffects.Bounds(1, maximum.get()),
					by -> false, (by, value) -> {
						helper.assertTrue(by == actor, "Callbacks must receive the actor");
						lastValue.set(value);
						calls.incrementAndGet();
						return true;
					}));
		})) {
			var key = new WorldEffects.Key(FIXTURE_MOD, "first");
			var row = WorldEffects.list(level).stream().filter(entry -> entry.key().equals(key)).findFirst()
					.orElseThrow(() -> new GameTestAssertException("C8: the registered provider's occurrence was not listed"));
			helper.assertTrue(row.owner() == owner && row.type() == WorldEffects.Type.TIME_ACCELERATION
					&& row.type().isTimeEffect() && row.name().equals(name)
					&& row.magnitude().equals(new WorldEffects.Magnitude(3, "multiplier"))
					&& row.bounds().equals(new WorldEffects.Bounds(1, 5)) && row.canCancel() && row.canAlter(),
					"C8: the row must carry provider metadata and supported actions");
			helper.assertTrue(!row.cancel(actor), "C8: cancellation must preserve the provider's refusal");
			maximum.set(2.0);
			helper.assertTrue(!row.alter(actor, 3) && calls.get() == 0,
					"C8: a stale display row must recheck the live bounds before calling the provider");
			helper.assertTrue(row.alter(actor, 2) && calls.get() == 1 && lastValue.get() == 2,
					"C8: the provider must receive a valid edit");
			id.set("second");
			helper.assertTrue(WorldEffects.find(level, key).isEmpty() && !row.alter(actor, 2) && calls.get() == 1,
					"C8: the selected effect ended and its replacement is a different occurrence");
		}
		finally {
			owner.discard();
			actor.discard();
		}
		helper.assertTrue(WorldEffects.list(level).stream().noneMatch(row -> row.key().modId().equals(FIXTURE_MOD)),
				"C8: closing a registration must remove its rows");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void worldEffectStopListsOnlyOrdinaryStops(GameTestHelper helper) {
		Player normal = mockPlayer(helper);
		Player absolute = mockPlayer(helper);
		TimeStopState state = stops(helper);
		try {
			helper.assertTrue(state.tryPutInstance(stop(normal, 60)), "Fixture: normal stop not admitted");
			helper.assertTrue(state.tryPutInstance(stop(absolute, 60).withAbsolute(true)), "Fixture: absolute stop not admitted");
			helper.assertTrue(WorldEffects.list(helper.getLevel()).stream().noneMatch(row -> row.owner() == absolute),
					"C8: an absolute stop was listed");
			var row = rowOf(helper, normal);
			helper.assertTrue(row.type() == WorldEffects.Type.TIME_STOP && row.canCancel() && row.canAlter()
					&& row.magnitude().equals(new WorldEffects.Magnitude(60, "ticks"))
					&& row.bounds().equals(new WorldEffects.Bounds(0, 260)),
					"C8: core time stop displays its remaining ticks and +200 bound");
		}
		finally {
			state.removeInstance(normal.getId());
			state.endAbsoluteStopForDepartingOwner(absolute);
			normal.discard();
			absolute.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void worldEffectStopCancellationKeepsCooldownWithoutRefund(GameTestHelper helper) {
		Player owner = mockPlayer(helper);
		Player actor = mockPlayer(helper);
		TimeStopState state = stops(helper);
		AtomicReference<TimeStopLifecycleEvent.RemovalReason> reason = new AtomicReference<>();
		Consumer<TimeStopLifecycleEvent.Removed> listener = event -> {
			if (event.getLevel() == helper.getLevel() && event.getInstance().id() == owner.getId()) {
				reason.set(event.getReason());
			}
		};
		NeoForge.EVENT_BUS.addListener(TimeStopLifecycleEvent.Removed.class, listener);
		Runnable cleanup = () -> {
			NeoForge.EVENT_BUS.unregister(listener);
			state.removeInstance(owner.getId());
			owner.discard();
			actor.discard();
		};
		try {
			var power = PowerClass.STAND.attachGet(owner);
			var stand = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).status()
					== StandPowerTransitions.Status.APPLIED, "Fixture: The World not granted");
			TEST_UNLOCKS.forceUnlock(power, TimeStopLearning.TIME_STOP);
			power.setResolveLevel(3);
			var ability = power.getAbility(TimeStopLearning.TIME_STOP);
			helper.assertTrue(ability != null && ability.isAbilityUnlocked(power), "Fixture: time stop is locked");
			helper.assertTrue(state.commitPreStart(ModEventHooks.onTimeStopPreStart(helper.getLevel(), stop(owner, 200)),
					ability, 1000, 100), "Fixture: charged stop not committed");
			helper.runAfterDelay(12, () -> {
				try {
					helper.assertTrue(state.getInstance(owner.getId()).filter(stop -> stop.ticksPassed() >= 10).isPresent(),
							"Fixture: the stop did not run for ten ticks");
					power.setStamina(100);
					var row = rowOf(helper, owner);
					helper.assertTrue(row.cancel(actor) && state.getInstance(owner.getId()).isEmpty()
							&& reason.get() == TimeStopLifecycleEvent.RemovalReason.INTERRUPTED,
							"C8: cancellation must end the stop as interrupted");
					helper.assertTrue(power.getStamina() == 100, "C8: cancellation must not refund the stopper's charge");
					helper.assertTrue(power.getAbilityCooldown(TimeStopLearning.TIME_STOP) > 0,
							"C8: cancellation must retain the stopper's cooldown");
					helper.assertTrue(!row.cancel(actor), "C8: a stop may not be cancelled twice");
				}
				finally {
					cleanup.run();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error error) {
			cleanup.run();
			throw error;
		}
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void worldEffectStopAlterEnforcesTickBounds(GameTestHelper helper) {
		Player owner = mockPlayer(helper);
		Player actor = mockPlayer(helper);
		TimeStopState state = stops(helper);
		try {
			helper.assertTrue(state.tryPutInstance(stop(owner, 55)), "Fixture: normal stop not admitted");
			var row = rowOf(helper, owner);
			helper.assertTrue(!row.alter(actor, 256) && !row.alter(actor, -1)
					&& !row.alter(actor, 35.5) && !row.alter(actor, Double.NaN)
					&& state.getInstance(owner.getId()).orElseThrow().ticksLeft() == 55,
					"C8: a time stop must reject out-of-range and non-integer ticks without changing");
			helper.assertTrue(row.alter(actor, 255)
					&& state.getInstance(owner.getId()).orElseThrow().ticksLeft() == 255,
					"C8: the inclusive +200 bound must extend the current stop");
			helper.assertTrue(row.alter(actor, 30) && WorldEffects.find(helper.getLevel(), row.key()).orElseThrow()
					.magnitude().value() == 30, "C8: shortening must keep the occurrence with updated time");
			helper.assertTrue(row.alter(actor, 0) && WorldEffects.find(helper.getLevel(), row.key()).isEmpty(),
					"C8: zero remaining ticks must end the stop immediately");
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			actor.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void worldEffectStopRowDoesNotRetargetNextCast(GameTestHelper helper) {
		Player owner = mockPlayer(helper);
		Player actor = mockPlayer(helper);
		TimeStopState state = stops(helper);
		try {
			helper.assertTrue(state.tryPutInstance(stop(owner, 55)), "Fixture: first stop not admitted");
			var first = rowOf(helper, owner);
			state.removeInstance(owner.getId());
			helper.assertTrue(state.tryPutInstance(stop(owner, 45)), "Fixture: second stop not admitted");
			helper.assertTrue(!first.key().equals(rowOf(helper, owner).key()) && !first.cancel(actor)
					&& !first.alter(actor, 1) && state.getInstance(owner.getId()).orElseThrow().ticksLeft() == 45,
					"C8: a charged action on the first stop must never affect the owner's next cast");
		}
		finally {
			state.removeInstance(owner.getId());
			owner.discard();
			actor.discard();
		}
		helper.succeed();
	}

	private static TimeStopState stops(GameTestHelper helper) {
		return helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
	}

	private static Player mockPlayer(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.setNoGravity(true);
		player.moveTo(pos.x, pos.y, pos.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Fixture: mock player not admitted");
		return player;
	}

	private static TimeStopState.Instance stop(Player owner, int ticks) {
		return TimeStopState.Instance.of(owner.getId(), ticks, ticks, owner.chunkPosition(), 1, owner,
				"world_effects_game_test").withArea(FAR_AWAY, 1);
	}

	private static WorldEffects.Entry rowOf(GameTestHelper helper, Player owner) {
		return WorldEffects.list(helper.getLevel()).stream().filter(row -> row.owner() == owner).findFirst()
				.orElseThrow(() -> new GameTestAssertException("C8: an active ordinary stop was not listed"));
	}
}
