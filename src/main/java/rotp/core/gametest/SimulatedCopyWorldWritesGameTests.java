package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GEItemMarkEffect;
import rotp.core.init.ModCriteriaTriggers;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.mrpresident.MrPresidentKeyItem;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.mrpresident.MrPresidentRoomStateOwner.RoomRecord;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.itemtracking.ItemTracker;
import rotp.core.subsystems.itemtracking.ItemTracking;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A copy that an add-on ticks outside the world (King Crimson's Epitaph, EntitySimulations) writes nothing of the world's:
 * a Coco Jumbo's copy keeps out of the Mr. President rooms (pass 4e's host log: a fate vision saved a room record under a
 * copy's UUID every tick), nobody earns an advancement as or through a copy, and a copy of a Gold Experience record or
 * mark neither takes the real one's place in the server's index nor stops its item's tracking. Each test names its copies
 * under its own rule and drops the rule before it ends; every control runs the same work without the rule.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SimulatedCopyWorldWritesGameTests {
	private SimulatedCopyWorldWritesGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCocoJumbosCopyTicksWithoutARoomRecord(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_coco_tick");
		MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(helper.getLevel().getServer());
		CocoJumboTurtleEntity copy = mrPresidentTurtle(helper);
		EntitySimulations.register(rule, entity -> entity == copy);
		try {
			for (int tick = 0; tick < 3; tick++) {
				copy.tick();
			}
			helper.assertTrue(rooms.getForTurtle(copy.getUUID()) == null,
					"A Coco Jumbo's copy saved a room record under its UUID: " + rooms.getForTurtle(copy.getUUID()));
		}
		finally {
			EntitySimulations.unregister(rule);
		}
		try {
			copy.tick();
			helper.assertTrue(rooms.getForTurtle(copy.getUUID()) != null,
					"Setup: the same turtle, not simulated, made no room record as it ticked");
		}
		finally {
			forget(rooms, copy.getUUID());
			copy.discard();
		}
		helper.succeed();
	}

	// a copy that has its real turtle's UUID: its death must not take the real turtle's room apart
	// The test's private SavedData stays installed while the server advances its queued evacuation.
	@GameTest(template = "empty", timeoutTicks = 220, batch = "mr_president_simulated_copy")
	public static void aCocoJumbosCopyRemovedLeavesTheRoomOfItsUuidAlone(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_coco_remove");
		MinecraftServer server = helper.getLevel().getServer();
		CocoJumboTurtleEntity copy = mrPresidentTurtle(helper);
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
		pig.setNoGravity(true);
		UUID pigId = pig.getUUID();
		var fixture = MrPresidentRoomFixture.reserved(helper, copy.getUUID(), pigId, 3);
		MrPresidentRoomStateOwner rooms = fixture.rooms;
		helper.testInfo.addListener(new GameTestListener() {
			private void clean() {
				fixture.close();
			}
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { clean(); }
		});
		rooms.rememberTurtlePosition(copy);
		helper.assertTrue(rooms.enterTargets(helper.getLevel(), copy.getUUID(), List.of(pig)),
				"Setup: the pig did not go into the turtle's room");
		helper.assertTrue(inRoom(server, rooms, copy.getUUID(), pigId), "Setup: the pig is not in the room");
		EntitySimulations.register(rule, entity -> entity == copy);
		try {
			copy.remove(Entity.RemovalReason.KILLED);
		}
		finally {
			EntitySimulations.unregister(rule);
		}
		ListTag pending = rooms.save(new CompoundTag(), helper.getLevel().registryAccess()).getList("PendingRoomWork", Tag.TAG_COMPOUND);
		helper.assertTrue(inRoom(server, rooms, copy.getUUID(), pigId) && pending.stream().noneMatch(entry ->
				entry instanceof CompoundTag request && request.hasUUID("Owner") && request.getUUID("Owner").equals(copy.getUUID())),
				"A simulated Coco Jumbo's death changed or queued cleanup of its real room");
		// Clear the fixture without loot before CLEAR evacuates the guest. Keep it aloft until the actual return.
		fixture.clearBlocks();
		helper.assertTrue(rooms.cleanupRoomForTurtle(server, copy.getUUID()), "Could not queue the real room's cleanup");
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getEntity(pigId) instanceof Pig returned
						&& returned.isAlive() && !inRoom(server, rooms, copy.getUUID(), pigId),
						"The queued room cleanup did not put the pig out"))
				.thenExecute(fixture::close)
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCocoJumbosCopyTakesAKeyWithoutARoomOrAnAdvancement(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_coco_key");
		MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(helper.getLevel().getServer());
		AdvancementHolder keyAdvancement = advancement(helper, "jojo/coco_jumbo_key");
		ServerPlayer keeper = new TestPlayer(helper, "SimCocoKeeper");
		CocoJumboTurtleEntity copy = mrPresidentTurtle(helper);
		CocoJumboTurtleEntity real = mrPresidentTurtle(helper);
		try {
			EntitySimulations.register(rule, entity -> entity == copy);
			try {
				ItemStack key = new ItemStack(ModItems.MR_PRESIDENT_MASTER_KEY.get());
				helper.assertTrue(copy.interactWithKeyItem(keeper, InteractionHand.MAIN_HAND, key, (MrPresidentKeyItem) key.getItem())
						.consumesAction() && copy.hasKey(), "Setup: the copy did not take the master key");
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(rooms.getForTurtle(copy.getUUID()) == null && !done(keeper, keyAdvancement),
					"A Coco Jumbo's copy that took a key made a room record " + rooms.getForTurtle(copy.getUUID())
							+ " or earned its keeper the key advancement " + done(keeper, keyAdvancement));

			ItemStack key = new ItemStack(ModItems.MR_PRESIDENT_MASTER_KEY.get());
			real.interactWithKeyItem(keeper, InteractionHand.MAIN_HAND, key, (MrPresidentKeyItem) key.getItem());
			helper.assertTrue(rooms.getForTurtle(real.getUUID()) != null && done(keeper, keyAdvancement),
					"Setup: a turtle, not simulated, that took the key made no room record or earned no advancement");
		}
		finally {
			forget(rooms, copy.getUUID());
			forget(rooms, real.getUUID());
			copy.discard();
			real.discard();
			keeper.getAdvancements().stopListening();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void nobodyEarnsAnAdvancementAsOrThroughACopy(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_advancements");
		AdvancementHolder summonStand = advancement(helper, "jojo/summon_stand");
		AdvancementHolder metTurtle = advancement(helper, "jojo/coco_jumbo");
		ServerPlayer copyOfAPlayer = new TestPlayer(helper, "SimPlayerCopy");
		ServerPlayer realPlayer = new TestPlayer(helper, "SimRealPlayer");
		CocoJumboTurtleEntity copyOfATurtle = ModEntityTypes.COCO_JUMBO_TURTLE.get().create(helper.getLevel());
		helper.assertTrue(copyOfATurtle != null, "Setup: could not create the turtle");
		try {
			EntitySimulations.register(rule, entity -> entity == copyOfAPlayer || entity == copyOfATurtle);
			try {
				ModCriteriaTriggers.triggerSummonStand(copyOfAPlayer);
				ModCriteriaTriggers.triggerMetModdedMob(realPlayer, copyOfATurtle);
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(!done(copyOfAPlayer, summonStand) && !done(realPlayer, metTurtle),
					"A player's copy earned summon_stand (" + done(copyOfAPlayer, summonStand)
							+ ") or a player met a turtle's copy (" + done(realPlayer, metTurtle) + ")");

			ModCriteriaTriggers.triggerSummonStand(copyOfAPlayer);
			ModCriteriaTriggers.triggerMetModdedMob(realPlayer, copyOfATurtle);
			helper.assertTrue(done(copyOfAPlayer, summonStand) && done(realPlayer, metTurtle),
					"Setup: without the rule the same triggers did not grant summon_stand and coco_jumbo");
		}
		finally {
			copyOfAPlayer.getAdvancements().stopListening();
			realPlayer.getAdvancements().stopListening();
			copyOfATurtle.discard();
		}
		helper.succeed();
	}

	// a copy of a Gold Experience user carries a copy of each record: as it starts it must not be indexed for the creature
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCopysLifeformRecordLeavesTheServerIndexToTheRealOne(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_ge_index");
		ServerLevel level = helper.getLevel();
		FakePlayer realUser = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SimGeUser"));
		FakePlayer copyUser = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SimGeUserCopy"));
		Pig lifeform = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1));
		StandPower realPower = PowerClass.STAND.attachGet(realUser);
		StandPower copyPower = PowerClass.STAND.attachGet(copyUser);
		GECreatedLifeformEffect realRecord = lifeformRecord(level, lifeform);
		GECreatedLifeformEffect copyRecord = lifeformRecord(level, lifeform);
		GECreatedLifeformEffect controlRecord = lifeformRecord(level, lifeform);
		try {
			realPower.userStandEffects.addEffect(realRecord);
			helper.assertTrue(indexed(lifeform) == realRecord, "Setup: the real record was not indexed for its creature");
			EntitySimulations.register(rule, entity -> entity == copyUser);
			try {
				copyPower.userStandEffects.addEffect(copyRecord);
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(indexed(lifeform) == realRecord,
					"A copy of the user indexed its copy of the record in the real one's place: " + indexed(lifeform));

			copyPower.userStandEffects.addEffect(controlRecord);
			helper.assertTrue(indexed(lifeform) == controlRecord,
					"Setup: the same user, not simulated, did not index a record as it started");
		}
		finally {
			// no target left: ending a record would turn the pig back into its apple
			for (GECreatedLifeformEffect record : List.of(realRecord, copyRecord, controlRecord)) {
				record.setTargetEntity(null);
			}
			endIfAdded(realPower, realRecord);
			endIfAdded(copyPower, copyRecord);
			endIfAdded(copyPower, controlRecord);
			lifeform.discard();
			realUser.discard();
			copyUser.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aPlayersCopyAtItsStandsMaximumEarnsNothing(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_stand_max");
		AdvancementHolder standMax = advancement(helper, "jojo/stand_max");
		ServerPlayer copy = new TestPlayer(helper, "SimStandMax");
		try {
			StandPower power = PowerClass.STAND.attachGet(copy);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Setup: could not give the player Star Platinum");
			EntitySimulations.register(rule, entity -> entity == copy);
			try {
				power.setResolveLevel(power.getMaxResolveLevel());
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(!done(copy, standMax), "A player's copy at its Stand's maximum earned stand_max");

			power.setResolveLevel(power.getMaxResolveLevel());
			helper.assertTrue(done(copy, standMax), "Setup: the same player, not simulated, did not earn stand_max");
		}
		finally {
			copy.getAdvancements().stopListening();
			copy.discard();
		}
		helper.succeed();
	}

	// a copy of a Gold Experience mark shares the real mark's tracker: its end must not stop the tracking
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCopysItemMarkEndsWithoutStoppingTheRealTracker(GameTestHelper helper) {
		ResourceLocation rule = JojoMod.resLoc("gametest_sim_ge_mark");
		ServerLevel level = helper.getLevel();
		FakePlayer copyUser = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SimGeMarkCopy"));
		FakePlayer realUser = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SimGeMark"));
		ItemTracking tracking = ItemTracking.getItemTracking(level);
		ItemTracker tracker = tracking.startTracking(new ItemStack(Items.APPLE), level);
		helper.assertTrue(tracker != null, "Setup: could not track the apple");
		UUID trackerId = tracker.trackerId;
		try {
			GEItemMarkEffect copied = ModStandAbilities.EFFECT_GE_ITEM_MARK.get().create(level).withItemTracker(tracker);
			StandPower copyPower = PowerClass.STAND.attachGet(copyUser);
			copyPower.userStandEffects.addEffect(copied);
			EntitySimulations.register(rule, entity -> entity == copyUser);
			try {
				copyPower.userStandEffects.removeEffect(copied);
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(copied.isStopped() && ItemTracking.getItemTracker(trackerId, level) != null,
					"A copy's item mark, ended, stopped the tracking of the real mark's item");

			GEItemMarkEffect mark = ModStandAbilities.EFFECT_GE_ITEM_MARK.get().create(level).withItemTracker(tracker);
			StandPower realPower = PowerClass.STAND.attachGet(realUser);
			realPower.userStandEffects.addEffect(mark);
			realPower.userStandEffects.removeEffect(mark);
			helper.assertTrue(ItemTracking.getItemTracker(trackerId, level) == null,
					"Setup: the end of a mark, not simulated, did not stop the tracking");
		}
		finally {
			if (ItemTracking.getItemTracker(trackerId, level) != null) {
				tracking.stopTracking(trackerId, level);
			}
			copyUser.discard();
			realUser.discard();
		}
		helper.succeed();
	}

	// the records pass 4e's fate visions left: never placed, nobody in them
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void roomRecordsThatHoldNothingAreDroppedOnLoad(GameTestHelper helper) {
		String overworld = "minecraft:overworld";
		RoomRecord orphan = record(UUID.randomUUID(), false, null, null, List.of(), overworld);
		RoomRecord placed = record(UUID.randomUUID(), true, null, null, List.of(), overworld);
		RoomRecord allocated = record(UUID.randomUUID(), false, new int[] { 4, 0, 4 }, null, List.of(), overworld);
		RoomRecord occupied = record(UUID.randomUUID(), false, null, UUID.randomUUID(), List.of(), overworld);
		RoomRecord holdsAGuest = record(UUID.randomUUID(), false, null, null, List.of(UUID.randomUUID()), overworld);
		MrPresidentRoomStateOwner loaded = MrPresidentRoomStateOwner.load(rooms(orphan, placed, allocated, occupied, holdsAGuest),
				helper.getLevel().registryAccess());
		helper.assertTrue(loaded.getForTurtle(orphan.turtleUuid()) == null,
				"A record of a room never placed, with nobody in it, was kept on load");
		for (RoomRecord kept : List.of(placed, allocated, occupied, holdsAGuest)) {
			helper.assertTrue(kept.equals(loaded.getForTurtle(kept.turtleUuid())), "A record that holds a room was dropped or changed on load: "
					+ kept + " -> " + loaded.getForTurtle(kept.turtleUuid()));
		}
		helper.assertTrue(loaded.isDirty(), "Dropping a record on load did not mark the data to be saved without it");

		MrPresidentRoomStateOwner untouched = MrPresidentRoomStateOwner.load(rooms(placed), helper.getLevel().registryAccess());
		helper.assertTrue(!untouched.isDirty() && placed.equals(untouched.getForTurtle(placed.turtleUuid())),
				"Setup: loading only a placed room changed it or marked the data dirty");
		helper.succeed();
	}

	private static CocoJumboTurtleEntity mrPresidentTurtle(GameTestHelper helper) {
		CocoJumboTurtleEntity turtle = ModEntityTypes.COCO_JUMBO_TURTLE.get().create(helper.getLevel());
		helper.assertTrue(turtle != null, "Setup: could not create the turtle");
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		turtle.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(turtle), new StandInstance(ModStands.MR_PRESIDENT.get()))
				.status() == StandPowerTransitions.Status.APPLIED, "Setup: could not give the turtle Mr. President");
		return turtle;
	}

	// a failed assertion can come before a record was added: ending one that was not would hide its message
	private static void endIfAdded(StandPower power, GECreatedLifeformEffect record) {
		if (power.userStandEffects.getById(record.getId()) == record) {
			power.userStandEffects.removeEffect(record);
		}
	}

	private static GECreatedLifeformEffect lifeformRecord(ServerLevel level, Pig lifeform) {
		GECreatedLifeformEffect record = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(level);
		record.setSourceItem(new ItemStack(Items.APPLE));
		record.withTarget(lifeform);
		return record;
	}

	@Nullable
	@SuppressWarnings("unchecked")
	private static GECreatedLifeformEffect indexed(Entity creature) {
		try {
			Field field = GECreatedLifeformEffect.class.getDeclaredField("BY_CREATURE");
			field.setAccessible(true);
			return ((Map<UUID, GECreatedLifeformEffect>) field.get(null)).get(creature.getUUID());
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not reach GECreatedLifeformEffect.BY_CREATURE", error);
		}
	}

	private static RoomRecord record(UUID owner, boolean generated, @Nullable int[] section, @Nullable UUID occupyingPlayer,
			List<UUID> guests, String level) {
		return new RoomRecord(owner, UUID.randomUUID(), generated, generated ? level : null,
				section != null ? section[0] : null, section != null ? section[1] : null, section != null ? section[2] : null,
				occupyingPlayer, guests, null, null, null, null, level, 1.5D, 2.0D, 3.5D);
	}

	private static CompoundTag rooms(RoomRecord... records) {
		ListTag list = new ListTag();
		for (RoomRecord record : records) {
			list.add(record.toNbt());
		}
		CompoundTag tag = new CompoundTag();
		tag.put("Rooms", list);
		return tag;
	}

	private static boolean inRoom(MinecraftServer server, MrPresidentRoomStateOwner rooms, UUID owner, UUID guest) {
		Entity live = live(server, guest);
		return live != null && rooms.isInRoom(server, owner, live);
	}

	@Nullable
	private static Entity live(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null && entity.isAlive()) {
				return entity;
			}
		}
		return null;
	}

	// the test's records go with it: the gametest world is kept between runs
	@SuppressWarnings("unchecked")
	private static void forget(MrPresidentRoomStateOwner rooms, UUID owner) {
		try {
			Field field = MrPresidentRoomStateOwner.class.getDeclaredField("roomsByTurtle");
			field.setAccessible(true);
			((Map<UUID, RoomRecord>) field.get(rooms)).remove(owner);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("Could not reach MrPresidentRoomStateOwner.roomsByTurtle", error);
		}
	}

	private static AdvancementHolder advancement(GameTestHelper helper, String path) {
		AdvancementHolder holder = helper.getLevel().getServer().getAdvancements().get(JojoMod.resLoc(path));
		helper.assertTrue(holder != null, "Missing advancement " + path);
		return holder;
	}

	private static boolean done(ServerPlayer player, AdvancementHolder holder) {
		return player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	/** A real (non-fake) server player, so advancements are granted; not added to the level; its packets are dropped. */
	private static final class TestPlayer extends ServerPlayer {
		TestPlayer(GameTestHelper helper, String name) {
			super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name),
					ClientInformation.createDefault());
			this.connection = new SilentConnection(helper.getLevel(), this);
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 1)));
			moveTo(at.x, at.y, at.z);
		}
	}

	private static final class SilentConnection extends ServerGamePacketListenerImpl {
		SilentConnection(ServerLevel level, ServerPlayer player) {
			super(level.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		// as GameTestHelper.makeMockServerPlayerInLevel: a live channel, so channel lookups do not fail
		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
		}
	}
}
