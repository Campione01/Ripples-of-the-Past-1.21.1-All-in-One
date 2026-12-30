package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.MrPresidentAbility;
import rotp.core.mrpresident.MrPresidentPlayerRooms;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.mrpresident.MrPresidentRoomStateOwner.RoomRecord;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

/**
 * R778: a creature kidnapped into an empty room left memory with the room's chunk. Restock and Shake called the room
 * empty, and nobody came back in time. Nothing but the kidnapping holds the chunk here.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentKidnapHoldGameTests {
	// the 20 seconds of a kidnapping and 10 for the place of return
	private static final int LONGEST_HOLD_TICKS = 600;

	private MrPresidentKidnapHoldGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 600, batch = "mr_president_kidnap_alone")
	public static void aCreatureShutInAloneIsReachedAndComesBackInTime(GameTestHelper helper) {
		Scene scene = new Scene(helper, 16);
		float health = scene.pig.getHealth();
		scene.kidnap();
		long began = helper.getLevel().getGameTime();
		helper.startSequence()
				.thenIdle(60)
				.thenExecute(() -> {
					helper.assertTrue(scene.roomLevel.players().isEmpty(), "Setup: a player is in the room's dimension");
					helper.assertTrue(scene.roomIsHeld(), "Nothing holds the room of somebody kidnapped");
					float bar = scene.power.getStamina();
					helper.assertTrue(scene.press("mr_president_shake_key"), "The shake was refused, saying " + scene.told());
					helper.assertTrue(scene.roomLevel.getEntity(scene.pigId) instanceof Pig inside
							&& Math.abs(health - inside.getHealth() - MrPresidentAbility.ShakeKey.DAMAGE) < 1.0E-3F,
							"The shake did not reach the pig: " + scene.roomLevel.getEntity(scene.pigId));
					helper.assertTrue(bar - scene.power.getStamina() == MrPresidentAbility.ShakeKey.STAMINA,
							"The shake cost " + (bar - scene.power.getStamina()));
				})
				.thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getEntity(scene.pigId) != null, "The pig is not back"))
				.thenExecute(() -> {
					long took = helper.getLevel().getGameTime() - began;
					helper.assertTrue(Math.abs(took - MrPresidentPlayerRooms.KIDNAP_TICKS) <= 2, "The pig came back after " + took + " ticks");
					helper.assertTrue(helper.getLevel().getEntity(scene.pigId).distanceTo(scene.owner) < 4.0F,
							"The pig did not come back beside its kidnapper");
					helper.assertTrue(scene.fixture.rooms.kidnapTicksLeft(scene.owner.getUUID(), scene.pigId) == 0
							&& !scene.roomIsHeld(), "The room is still held after the return");
				})
				// it goes at once: nothing else kept the room loaded all the time
				.thenWaitUntil(() -> helper.assertTrue(scene.roomLevel.getChunkSource().getChunkNow(scene.roomChunk.x, scene.roomChunk.z) == null,
						"The empty room stays loaded"))
				.thenExecute(scene::close)
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = "mr_president_kidnap_logout")
	public static void theRoomIsLetGoWhenItsOwnerLogsOut(GameTestHelper helper) {
		Scene scene = new Scene(helper, 17);
		scene.kidnap();
		helper.startSequence()
				.thenIdle(5)
				.thenExecute(() -> {
					helper.assertTrue(scene.roomIsHeld(), "Setup: the room is not held");
					scene.server.getPlayerList().remove(scene.owner);
				})
				.thenIdle(2)
				.thenExecute(() -> {
					helper.assertTrue(!scene.roomIsHeld(), "The room is held for an owner who has left");
					helper.assertTrue(helper.getLevel().getEntity(scene.pigId) != null, "The pig was not put out as its owner left");
					scene.close();
				})
				.thenSucceed();
	}

	// a world saved with three kidnappings in it: only the one whose owner is there and whose victim can be there counts
	@GameTest(template = "empty", timeoutTicks = 20, batch = "mr_president_kidnap_saved")
	public static void aSavedKidnappingWaitsForItsOwnerAndHoldsForHalfAMinuteAtMost(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = helper.getLevel();
		UUID away = UUID.randomUUID();
		UUID here = scene.player(1.5D, 2.0D, 1.5D).getUUID();
		UUID ofPlayer = scene.player(3.5D, 2.0D, 1.5D).getUUID();
		UUID victim = UUID.randomUUID();
		ListTag rooms = new ListTag();
		ListTag kidnapped = new ListTag();
		int x = 9000;
		for (UUID owner : List.of(away, here, ofPlayer)) {
			rooms.add(new RoomRecord(owner, UUID.randomUUID(), true, level.dimension().location().toString(), x++, 12, 9000,
					null, List.of(victim), null, null, null, null, null, null, null, null).toNbt());
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Owner", owner);
			entry.putUUID("Id", victim);
			entry.putInt("Ticks", 100);
			if (owner.equals(ofPlayer)) entry.putBoolean("Player", true);
			kidnapped.add(entry);
		}
		CompoundTag saved = new CompoundTag();
		saved.put("Rooms", rooms);
		saved.put("Kidnapped", kidnapped);
		MrPresidentRoomStateOwner state = MrPresidentRoomStateOwner.load(saved, level.registryAccess());
		ChunkPos awayRoom = new ChunkPos(9000, 9000);
		ChunkPos hereRoom = new ChunkPos(9001, 9000);
		ChunkPos playersRoom = new ChunkPos(9002, 9000);
		try {
			helper.assertTrue(!isHeld(level, hereRoom), "Loading the world held a room by itself");
			for (int tick = 1; tick <= LONGEST_HOLD_TICKS; tick++) {
				state.tickKidnapped(scene.server);
				helper.assertTrue(isHeld(level, hereRoom), "The room was let go after " + tick + " ticks");
				helper.assertTrue(!isHeld(level, awayRoom), "A room is held while its owner is away");
				helper.assertTrue(!isHeld(level, playersRoom), "A room is held for a kidnapped player who is away");
			}
			state.tickKidnapped(scene.server);
			helper.assertTrue(!isHeld(level, hereRoom), "The room is held for longer than " + LONGEST_HOLD_TICKS + " ticks");
			helper.assertTrue(state.kidnapTicksLeft(away, victim) == 100, "The time ran on while the owner was away");
			helper.assertTrue(state.kidnapTicksLeft(here, victim) == 1, "The time of the owner who is there did not run");

			state.addKidnapped(here, victim, MrPresidentPlayerRooms.KIDNAP_TICKS);
			state.tickKidnapped(scene.server);
			helper.assertTrue(isHeld(level, hereRoom), "A new kidnapping does not time the hold anew");
		}
		finally {
			MrPresidentRoomFixture.stopRoomWork(state);
		}
		helper.assertTrue(!isHeld(level, hereRoom), "The room is still held after the server's stop");
		helper.succeed();
	}

	private static boolean isHeld(ServerLevel level, ChunkPos chunk) {
		try {
			var manager = ServerChunkCache.class.getDeclaredField("distanceManager");
			manager.setAccessible(true);
			var tickets = DistanceManager.class.getDeclaredField("tickets");
			tickets.setAccessible(true);
			Object entries = ((Long2ObjectMap<?>) tickets.get(manager.get(level.getChunkSource()))).get(chunk.toLong());
			if (entries instanceof Iterable<?> active) {
				for (Object entry : active) {
					if (entry instanceof Ticket<?> ticket && ticket.getType().toString().equals("jojo_ripples_room_work")) return true;
				}
			}
			return false;
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not read the room's tickets", error);
		}
	}

	/** A player with Mr. President outside, a pig before them, and the room nobody else holds. */
	private static final class Scene implements GameTestListener {
		final GameTestHelper helper;
		final MinecraftServer server;
		final WorldHistoryScene world;
		final ServerPlayer owner;
		final StandPower power;
		final Pig pig;
		final UUID pigId;
		final MrPresidentRoomFixture fixture;
		final ServerLevel roomLevel;
		final ChunkPos roomChunk;

		Scene(GameTestHelper helper, int slot) {
			this.helper = helper;
			world = new WorldHistoryScene(helper);
			server = world.server;
			world.floor(2);
			owner = world.player(1.5D, 2.0D, 1.5D);
			pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 1));
			pigId = pig.getUUID();
			power = PowerClass.STAND.attachGet(owner);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.MR_PRESIDENT.get()))
					.status() == StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
			power.skipProgression();
			power.setStamina(power.getMaxStamina());
			fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), pigId, slot);
			roomLevel = fixture.level;
			roomChunk = new ChunkPos(fixture.corner);
			helper.testInfo.addListener(this);
		}

		void kidnap() {
			owner.lookAt(EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
			LivingComponentAction.getComponent(owner).entityAim.setTarget(new ActionTarget(pig));
			helper.assertTrue(press("mr_president_kidnap"), "The kidnap was refused, saying " + told());
			helper.assertTrue(helper.getLevel().getEntity(pigId) == null, "The pig is still outside");
			fixture.letGoOfRoom();
		}

		boolean press(String move) {
			Ability ability = power.getAbility(move);
			if (!AbilityInput.withConditionCheck(power.recomputeAvailableMoves().getContextVariationContainer(ability), owner, InputMethod.CLICK)) {
				return false;
			}
			AbilityInput.keyPress((short) 91, ability, owner, null, InputMethod.CLICK, 0, BufferingState.clickOnly(), ability.getAbilityId());
			AbilityInput.keyRelease((short) 91, owner);
			return true;
		}

		List<String> told() {
			return world.sentToPlayers.stream()
					.map(packet -> packet instanceof ClientboundSystemChatPacket chat
							&& chat.content().getContents() instanceof TranslatableContents line ? line.getKey() : null)
					.filter(line -> line != null).toList();
		}

		boolean roomIsHeld() {
			return isHeld(roomLevel, roomChunk);
		}

		void close() {
			fixture.close();
		}

		private void closeAfterFailure() {
			try {
				close();
			}
			catch (GameTestAssertException failed) {
				// the test has failed already; the fixture gave the server its rooms back before it found this
			}
		}

		@Override public void testStructureLoaded(GameTestInfo test) {}
		@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { closeAfterFailure(); }
		@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { closeAfterFailure(); }
		@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { closeAfterFailure(); }
	}
}
