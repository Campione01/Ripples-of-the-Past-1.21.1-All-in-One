package rotp.core.gametest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModBlocks;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.mrpresident.MrPresidentRoomStateOwner.RoomRecord;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A room's shell is 1.16's: a plain block, as unbreakable as bedrock, explosions included, and it drops nothing. Only a
 * retirement takes it down: what guests built comes back to the owner, the shell gives nothing, and the section goes to
 * the next room the allocator makes. Whatever the retirement leaves of the old room (at most its exit gems), the next room
 * is the template's as new, and each of its gems leads out of it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MrPresidentRoomReuseGameTests {
	// one fake player per room level, kept by the factory
	private static final UUID DIGGER = UUID.fromString("7c1e0b48-0000-4000-8000-0000c0c05e11");

	private MrPresidentRoomReuseGameTests() {}

	// a batch of its own: the fixture holds the server's room state while the server tick retires the room
	@GameTest(template = "empty", timeoutTicks = 400, batch = "mr_president_room_reuse")
	public static void aRetiredRoomsSectionGoesToTheNextRoomAsNew(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Pig first = pig(helper, 1, 1);
		Pig firstGuest = pig(helper, 3, 1);
		Pig next = pig(helper, 1, 3);
		Pig nextGuest = pig(helper, 3, 3);
		var fixture = MrPresidentRoomFixture.firstFree(helper, first.getUUID(), firstGuest.getUUID()).retiring();
		Runnable cleanUp = cleanUp(helper, fixture, List.of(first, firstGuest, next, nextGuest), returns(first));
		MrPresidentRoomStateOwner rooms = fixture.rooms;
		ServerLevel roomLevel = fixture.level;
		BlockPos corner = fixture.corner;
		rooms.rememberOwnerPosition(first);
		helper.assertTrue(rooms.enterTargets(helper.getLevel(), first.getUUID(), List.of(firstGuest)), "Setup: the first room was refused");
		helper.assertTrue(corner.equals(section(rooms.getForTurtle(first.getUUID()))),
				"Setup: the first room is not in the allocator's first free section");
		Map<BlockPos, BlockState> asNew = blocks(roomLevel, corner);
		Map<BlockPos, BlockState> gems = gems(asNew);
		int templateGems = roomLevel.getStructureManager().get(MrPresidentRoomStateOwner.ROOM_TEMPLATE).orElseThrow()
				.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), ModBlocks.MR_PRESIDENT_EXIT.get()).size();
		helper.assertTrue(templateGems > 0 && gems.size() == templateGems,
				"Setup: the first room has " + gems.size() + " exit gems, the template " + templateGems);
		// a guest's build, which the retirement takes down
		roomLevel.setBlockAndUpdate(corner.offset(4, 5, 4), Blocks.GLASS.defaultBlockState());
		rooms.retireLifeformCopyRoom(server, first.getUUID());
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(rooms.getForTurtle(first.getUUID()) == null, "The copy's room did not retire"))
				.thenExecute(() -> {
					// at most the unbreakable gems may stay, each where and as the template has it
					Map<BlockPos, BlockState> left = blocks(roomLevel, corner);
					left.forEach((pos, state) -> helper.assertTrue(state.equals(gems.get(pos)),
							"The retired room left " + state + " at " + pos));
					BlockPos gem = gems.keySet().iterator().next();
					helper.assertTrue(rooms.findRoomByBlockPos(gem) == null, "A retired room's gem still leads out of a room");

					rooms.rememberOwnerPosition(next);
					helper.assertTrue(rooms.enterTargets(helper.getLevel(), next.getUUID(), List.of(nextGuest)), "The next room was refused");
					BlockPos reused = section(rooms.getForTurtle(next.getUUID()));
					helper.assertTrue(corner.equals(reused), "The next room did not get the freed section but " + reused);
					Map<BlockPos, BlockState> made = blocks(roomLevel, corner);
					BlockState air = Blocks.AIR.defaultBlockState();
					for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
						BlockState now = made.getOrDefault(pos, air);
						BlockState fresh = asNew.getOrDefault(pos, air);
						helper.assertTrue(now == fresh, "The next room has " + now + " at " + pos + " where a new room has " + fresh);
					}
					gems.keySet().forEach(exit -> {
						RoomRecord leads = rooms.findRoomByBlockPos(exit);
						helper.assertTrue(leads != null && next.getUUID().equals(leads.turtleUuid()),
								"The gem at " + exit + " leads out of " + leads + ", not the next room");
					});
					helper.assertTrue(roomLevel.getEntity(nextGuest.getUUID()) instanceof Pig guest
							&& rooms.isInRoom(server, next.getUUID(), guest), "The next room's guest is not in it");
					cleanUp.run();
				})
				.thenSucceed();
	}

	// a batch of its own, as the reuse test's
	@GameTest(template = "empty", timeoutTicks = 400, batch = "mr_president_room_drops")
	public static void aRetiredRoomGivesBackWhatGuestsBuiltButNotItsShell(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Pig owner = pig(helper, 1, 1);
		Pig guest = pig(helper, 3, 1);
		// slots 0 to 4 are taken; the retiring slot 4 once dropped shells below its section
		var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), guest.getUUID(), 8).retiring();
		AABB returns = returns(owner);
		Runnable cleanUp = cleanUp(helper, fixture, List.of(owner, guest), returns);
		MrPresidentRoomStateOwner rooms = fixture.rooms;
		ServerLevel roomLevel = fixture.level;
		BlockPos corner = fixture.corner;
		rooms.rememberOwnerPosition(owner);
		helper.assertTrue(rooms.enterTargets(helper.getLevel(), owner.getUUID(), List.of(guest)), "Setup: the room was refused");
		helper.assertTrue(roomLevel.getBlockState(corner).is(ModBlocks.COCO_JUMBO_SHELL.get()), "Setup: the room has no shell");
		// a guest's build; planks drop themselves without a tool. Taken down late, it is still in the room for the return.
		roomLevel.setBlockAndUpdate(corner.offset(11, 5, 11), Blocks.OAK_PLANKS.defaultBlockState());
		rooms.retireLifeformCopyRoom(server, owner.getUUID());
		// What fell out of the room before the return is still falling through the section below. Drops resting further
		// down would be older than this test.
		AABB fallen = new AABB(corner.getX() - 8, corner.getY() - 16, corner.getZ() - 8,
				corner.getX() + 24, corner.getY() + 24, corner.getZ() + 24);
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(rooms.getForTurtle(owner.getUUID()) == null, "The copy's room did not retire"))
				.thenExecute(() -> {
					// the unbreakable shell is taken down all the same
					blocks(roomLevel, corner).forEach((pos, state) -> helper.assertTrue(state.is(ModBlocks.MR_PRESIDENT_EXIT.get()),
							"The retired room left " + state + " at " + pos));
					Item shell = ModItems.COCO_JUMBO_SHELL.get();
					int shells = count(helper.getLevel(), returns, shell) + count(roomLevel, fallen, shell);
					helper.assertTrue(shells == 0, "The retired room dropped " + shells + " pieces of its shell");
					int planks = count(helper.getLevel(), returns, Items.OAK_PLANKS);
					helper.assertTrue(planks == 1, "The guest's planks came back " + planks + " times");
					cleanUp.run();
				})
				.thenSucceed();
	}

	// a batch of its own: a real player holds Mr. President, and the fixture holds the server's room state
	@GameTest(template = "empty", timeoutTicks = 40, batch = "mr_president_room_death")
	public static void whoeverDiedInTheRoomOrLeftItOtherwiseEntersItAgain(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		MinecraftServer server = scene.server;
		ServerPlayer owner = scene.player(1.5D, 2.0D, 1.5D);
		UUID id = owner.getUUID();
		try (var fixture = MrPresidentRoomFixture.reserved(helper, id, UUID.randomUUID(), 12)) {
			MrPresidentRoomStateOwner rooms = fixture.rooms;
			ServerLevel roomLevel = fixture.level;
			BlockPos laid = fixture.corner.offset(5, 8, 5);
			ItemEntity item = new ItemEntity(roomLevel, laid.getX() + 0.5D, laid.getY() + 1.0D, laid.getZ() + 0.5D,
					new ItemStack(Items.DIAMOND));
			try {
				pressEnterRoom(helper, owner);
				helper.assertTrue(rooms.isInRoom(server, id, owner), "Setup: the owner is not in the room");
				RoomRecord first = rooms.getForTurtle(id);
				roomLevel.setBlockAndUpdate(laid, Blocks.GLASS.defaultBlockState());
				helper.assertTrue(roomLevel.addFreshEntity(item), "Setup: the item was not laid in the room");

				owner.die(owner.damageSources().generic());
				owner = server.getPlayerList().respawn(owner, false, Entity.RemovalReason.KILLED);
				owner.connection.player = owner;
				helper.assertTrue(!rooms.isInRoom(server, id, owner), "Setup: the owner came back to life in the room");
				pressEnterRoom(helper, owner);
				assertBackInside(helper, rooms, owner, first, laid, item, "after dying in it");

				// a command, or a world saved before the names were cleared: outside, with the old name in the record
				leaveByCommand(helper, owner);
				helper.assertTrue(rooms.getForTurtle(id).enteredEntities().contains(id), "Setup: the old name is gone already");
				pressEnterRoom(helper, owner);
				assertBackInside(helper, rooms, owner, first, laid, item, "with an old name in the record");
				leaveByCommand(helper, owner);
				helper.assertTrue(rooms.enterTargets(owner.serverLevel(), id, List.of(owner)), "The turtle's way in refused an old name");
				assertBackInside(helper, rooms, owner, first, laid, item, "by the turtle's way");

				// really inside: neither way takes them in again
				Vec3 at = Vec3.atBottomCenterOf(fixture.corner.offset(6, 6, 9));
				owner.teleportTo(at.x, at.y, at.z);
				pressEnterRoom(helper, owner);
				helper.assertTrue(!rooms.enterTargets(roomLevel, id, List.of(owner)) && owner.level() == roomLevel
						&& owner.position().equals(at), "Whoever is inside was taken in again, to " + owner.position());
			}
			finally {
				leaveByCommand(helper, owner);
				item.discard();
			}
		}
		helper.succeed();
	}

	// A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
	@GameTest(template = "empty", timeoutTicks = 40, batch = "mr_president_room_host_renamed")
	public static void theRoomStaysWithTheHostUnderAnotherNameAndBackAgain(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer first = scene.player(1.5D, 2.0D, 1.5D);
		ServerPlayer second = scene.player(3.5D, 2.0D, 1.5D);
		try (var fixture = MrPresidentRoomFixture.reserved(helper, first.getUUID(), UUID.randomUUID(), 17)) {
			MrPresidentRoomStateOwner rooms = fixture.rooms;
			BlockPos chest = fixture.corner.offset(5, 8, 5);
			try {
				pressEnterRoom(helper, first);
				helper.assertTrue(rooms.isInRoom(scene.server, first.getUUID(), first), "Setup: the owner is not in the room");
				UUID room = rooms.getForTurtle(first.getUUID()).roomId();
				fixture.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
				((Container) fixture.level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
				UUID marker = rooms.getMarker(first.getUUID());
				UUID held = UUID.randomUUID();
				rooms.addKidnapped(first.getUUID(), held, 100);
				// the other name has had a room of its own, never entered
				UUID others = rooms.getOrCreateForTurtle(second.getUUID()).roomId();
				leaveByCommand(helper, first);

				StandUniqueness.hostGoesOn(second, first.saveWithoutId(new CompoundTag()));
				RoomRecord now = rooms.getForTurtle(second.getUUID());
				helper.assertTrue(now.roomId().equals(room) && now.turtleUuid().equals(second.getUUID()),
						"The room stayed with the name the host had before");
				helper.assertTrue(now.enteredEntities().equals(List.of(second.getUUID()))
						&& second.getUUID().equals(now.occupyingPlayer()), "The room still waits for the former name: " + now);
				helper.assertTrue(marker != null && marker.equals(rooms.getMarker(second.getUUID()))
						&& rooms.kidnapTicksLeft(second.getUUID(), held) == 100 && rooms.kidnapTicksLeft(first.getUUID(), held) == 0,
						"The marker or whoever is held in the room stayed with the former name");
				RoomRecord left = rooms.getForTurtle(first.getUUID());
				helper.assertTrue(left != null && left.roomId().equals(others) && left.turtleUuid().equals(first.getUUID()),
						"The new name's own room is gone");
				assertChestInOwnRoom(helper, rooms, second, chest);
				leaveByCommand(helper, second);

				StandUniqueness.hostGoesOn(first, second.saveWithoutId(new CompoundTag()));
				helper.assertTrue(rooms.getForTurtle(second.getUUID()).roomId().equals(others), "The names did not change places again");
				assertChestInOwnRoom(helper, rooms, first, chest);
			}
			finally {
				leaveByCommand(helper, first);
				leaveByCommand(helper, second);
			}
		}
		helper.succeed();
	}

	private static void assertChestInOwnRoom(GameTestHelper helper, MrPresidentRoomStateOwner rooms, ServerPlayer owner, BlockPos chest) {
		pressEnterRoom(helper, owner);
		helper.assertTrue(rooms.isInRoom(owner.server, owner.getUUID(), owner), "The host did not get into their room");
		helper.assertTrue(rooms.findRoomByBlockPos(chest) == rooms.getForTurtle(owner.getUUID())
				&& owner.level().getBlockEntity(chest) instanceof Container inside
				&& inside.getItem(0).is(Items.DIAMOND) && inside.getItem(0).getCount() == 5, "The host's room is not the one with their chest");
	}

	private static void assertBackInside(GameTestHelper helper, MrPresidentRoomStateOwner rooms, ServerPlayer owner,
			RoomRecord first, BlockPos laid, ItemEntity item, String when) {
		RoomRecord now = rooms.getForTurtle(owner.getUUID());
		helper.assertTrue(rooms.isInRoom(owner.server, owner.getUUID(), owner), "The owner does not get in " + when + ": "
				+ owner.level().dimension().location() + " " + owner.position());
		helper.assertTrue(now.enteredEntities().equals(List.of(owner.getUUID())), "The record names " + now.enteredEntities());
		helper.assertTrue(now.roomId().equals(first.roomId()) && section(now).equals(section(first)), "It is another room " + when);
		helper.assertTrue(owner.level().getBlockState(laid).is(Blocks.GLASS) && item.isAlive() && item.level() == owner.level(),
				"What was laid in the room is gone " + when);
	}

	private static void leaveByCommand(GameTestHelper helper, ServerPlayer player) {
		Vec3 out = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.teleportTo(helper.getLevel(), out.x, out.y, out.z, 0.0F, 0.0F);
	}

	private static void pressEnterRoom(GameTestHelper helper, ServerPlayer player) {
		StandPower power = PowerClass.STAND.attachGet(player);
		if (power.getPowerType() != ModStands.MR_PRESIDENT.get()) {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.MR_PRESIDENT.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
		}
		power.getAbility("mr_president_enter_room").onClick(player.level(), player, new FriendlyByteBuf(Unpooled.buffer()));
	}

	// a batch of its own, as the reuse test's
	@GameTest(template = "empty", timeoutTicks = 400, batch = "mr_president_room_left")
	public static void aRetiredRoomLetsGoOfWhoDiedInItAndWhoeverLeft(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		Pig owner = pig(helper, 1, 1);
		Pig dying = pig(helper, 3, 1);
		Pig leaving = pig(helper, 1, 3);
		var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), dying.getUUID(), 13).retiring();
		Runnable cleanUp = cleanUp(helper, fixture, List.of(owner, dying, leaving), returns(owner));
		MrPresidentRoomStateOwner rooms = fixture.rooms;
		rooms.rememberOwnerPosition(owner);
		helper.assertTrue(rooms.enterTargets(helper.getLevel(), owner.getUUID(), List.of(dying, leaving)), "Setup: the room was refused");
		Vec3 elsewhere = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
		Entity left = fixture.level.getEntity(leaving.getUUID());
		Entity dead = fixture.level.getEntity(dying.getUUID());
		helper.assertTrue(left != null && dead != null, "Setup: the guests are not in the room");
		left.teleportTo(helper.getLevel(), elsewhere.x, elsewhere.y, elsewhere.z, Set.of(), 0.0F, 0.0F);
		dead.kill();
		// the end of LivingEntity.tickDeath: a dimension without players does not tick its mobs
		dead.remove(Entity.RemovalReason.KILLED);
		rooms.retireLifeformCopyRoom(server, owner.getUUID());
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(rooms.getForTurtle(owner.getUUID()) == null,
						"The room waits for " + rooms.getForTurtle(owner.getUUID())))
				.thenExecute(() -> {
					Entity stays = helper.getLevel().getEntity(leaving.getUUID());
					helper.assertTrue(stays != null && stays.position().distanceTo(elsewhere) < 0.1D,
							"The clearing fetched a guest who had left, to " + (stays == null ? "nowhere" : stays.position()));
					cleanUp.run();
				})
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRoomsShellIsAsUnbreakableAsBedrock(GameTestHelper helper) {
		Pig owner = pig(helper, 1, 1);
		Pig guest = pig(helper, 3, 1);
		try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), guest.getUUID(), 9)) {
			ServerLevel roomLevel = fixture.level;
			BlockPos corner = fixture.corner;
			AABB room = room(corner);
			try {
				enter(helper, fixture, owner, guest);
				BlockPos wall = corner.offset(2, 6, 7);
				BlockPos gem = corner.offset(5, 11, 7);
				BlockPos bedrock = corner.offset(4, 5, 9);
				BlockPos planks = corner.offset(4, 5, 6);
				roomLevel.setBlockAndUpdate(bedrock, Blocks.BEDROCK.defaultBlockState());
				roomLevel.setBlockAndUpdate(planks, Blocks.OAK_PLANKS.defaultBlockState());
				BlockState shell = roomLevel.getBlockState(wall);
				BlockState exit = roomLevel.getBlockState(gem);
				helper.assertTrue(shell.is(ModBlocks.COCO_JUMBO_SHELL.get()) && exit.is(ModBlocks.MR_PRESIDENT_EXIT.get()),
						"Setup: the room has no shell wall or gem where the template has them");
				helper.assertTrue(!shell.isValidSpawn(roomLevel, wall, EntityType.ZOMBIE), "A zombie may spawn on the shell");

				// a survival player in the room, standing by the wall; the planks show that he digs
				FakePlayer player = FakePlayerFactory.get(roomLevel, new GameProfile(DIGGER, "RoomShellDigger"));
				player.setGameMode(GameType.SURVIVAL);
				player.moveTo(corner.getX() + 3.5D, corner.getY() + 5.0D, corner.getZ() + 7.5D, 90.0F, 0.0F);
				player.setOnGround(true);
				for (BlockPos pos : List.of(planks, wall, gem, bedrock)) dig(player, pos);
				helper.assertTrue(roomLevel.getBlockState(planks).isAir(), "Setup: a survival player could not dig planks in the room");
				helper.assertTrue(roomLevel.getBlockState(wall) == shell, "A survival player dug the room's shell");
				helper.assertTrue(roomLevel.getBlockState(gem) == exit, "A survival player dug the room's gem");
				helper.assertTrue(roomLevel.getBlockState(bedrock).is(Blocks.BEDROCK), "Setup: a survival player dug bedrock");

				player.setGameMode(GameType.CREATIVE);
				dig(player, wall);
				dig(player, bedrock);
				helper.assertTrue(roomLevel.getBlockState(wall).isAir() && roomLevel.getBlockState(bedrock).isAir(),
						"A creative player could not break the shell and bedrock alike");
				Item shellItem = ModItems.COCO_JUMBO_SHELL.get();
				int shells = count(roomLevel, room, shellItem) + player.getInventory().countItem(shellItem);
				helper.assertTrue(shells == 0, "Digging the room gave " + shells + " shell items");
			}
			finally {
				roomLevel.getEntitiesOfClass(ItemEntity.class, room).forEach(Entity::discard);
			}
		}
		finally {
			owner.discard();
			guest.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRoomsShellAndGemsStandUpToTnt(GameTestHelper helper) {
		Pig owner = pig(helper, 1, 1);
		Pig guest = pig(helper, 3, 1);
		try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), guest.getUUID(), 10)) {
			ServerLevel roomLevel = fixture.level;
			BlockPos corner = fixture.corner;
			AABB room = room(corner);
			try {
				enter(helper, fixture, owner, guest);
				// out of the blast
				Entity inside = roomLevel.getEntity(guest.getUUID());
				if (inside != null) inside.discard();
				Map<BlockPos, BlockState> before = blocks(roomLevel, corner);
				// TNT's power in a corner of the floor, then under the gems
				roomLevel.explode(null, corner.getX() + 3.5D, corner.getY() + 5.5D, corner.getZ() + 3.5D, 4.0F,
						Level.ExplosionInteraction.TNT);
				roomLevel.explode(null, corner.getX() + 7.5D, corner.getY() + 10.5D, corner.getZ() + 7.5D, 4.0F,
						Level.ExplosionInteraction.TNT);
				Map<BlockPos, BlockState> after = blocks(roomLevel, corner);
				before.forEach((pos, state) -> helper.assertTrue(after.get(pos) == state,
						"The explosion took " + state + " at " + pos));
				int shells = count(roomLevel, room, ModItems.COCO_JUMBO_SHELL.get());
				helper.assertTrue(shells == 0, "The explosion dropped " + shells + " shell items");
			}
			finally {
				roomLevel.getEntitiesOfClass(ItemEntity.class, room).forEach(Entity::discard);
			}
		}
		finally {
			owner.discard();
			guest.discard();
		}
		helper.succeed();
	}

	// 1.16's shell was a plain block; a turtle's room is not furnished
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aNewRoomCarriesNoBlockEntity(GameTestHelper helper) {
		helper.assertTrue(!ModBlocks.COCO_JUMBO_SHELL.get().defaultBlockState().hasBlockEntity(),
				"The shell is a block with a block entity");
		MinecraftServer server = helper.getLevel().getServer();
		Pig owner = pig(helper, 1, 1);
		Pig guest = pig(helper, 3, 1);
		try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), guest.getUUID(), 11)) {
			ServerLevel roomLevel = fixture.level;
			BlockPos corner = fixture.corner;
			enter(helper, fixture, owner, guest);
			helper.assertTrue(roomLevel.getEntity(guest.getUUID()) instanceof Pig inside
					&& fixture.rooms.isInRoom(server, owner.getUUID(), inside), "Setup: the guest is not in the room");
			int templateShells = roomLevel.getStructureManager().get(MrPresidentRoomStateOwner.ROOM_TEMPLATE).orElseThrow()
					.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), ModBlocks.COCO_JUMBO_SHELL.get()).size();
			int shells = 0;
			for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
				BlockState state = roomLevel.getBlockState(pos);
				if (state.is(ModBlocks.COCO_JUMBO_SHELL.get())) shells++;
				BlockEntity entity = roomLevel.getBlockEntity(pos);
				helper.assertTrue(entity == null, "The new room carries " + entity + " at " + pos + " in " + state);
			}
			helper.assertTrue(templateShells > 0 && shells == templateShells,
					"Setup: the room has " + shells + " shell blocks, the template " + templateShells);
		}
		finally {
			owner.discard();
			guest.discard();
		}
		helper.succeed();
	}

	private static void enter(GameTestHelper helper, MrPresidentRoomFixture fixture, Pig owner, Pig guest) {
		fixture.rooms.rememberOwnerPosition(owner);
		helper.assertTrue(fixture.rooms.enterTargets(helper.getLevel(), owner.getUUID(), List.of(guest)), "Setup: the room was refused");
	}

	// the room's section and what drops around it
	private static AABB room(BlockPos corner) {
		return new AABB(corner.getX(), corner.getY(), corner.getZ(), corner.getX() + 16, corner.getY() + 16, corner.getZ() + 16)
				.inflate(4.0D);
	}

	// Starts digging, holds on for ten seconds, stops: what a survival player breaks so, he breaks. A creative one breaks
	// at the start.
	private static void dig(ServerPlayer player, BlockPos pos) {
		int top = player.serverLevel().getMaxBuildHeight();
		player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, top, 0);
		for (int tick = 0; tick < 200; tick++) player.gameMode.tick();
		player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, Direction.UP, top, 0);
	}

	// the retired room's drops come back to its owner
	private static AABB returns(Pig owner) {
		return new AABB(owner.blockPosition()).inflate(8.0D);
	}

	private static int count(ServerLevel level, AABB area, Item item) {
		return level.getEntitiesOfClass(ItemEntity.class, area, drop -> drop.getItem().is(item)).stream()
				.mapToInt(drop -> drop.getItem().getCount()).sum();
	}

	/** Discards the pigs and the drops that came back, then closes the fixture; on a failure too. */
	private static Runnable cleanUp(GameTestHelper helper, MrPresidentRoomFixture fixture, List<Pig> spawned, AABB returns) {
		MinecraftServer server = helper.getLevel().getServer();
		List<UUID> pigs = spawned.stream().map(Entity::getUUID).toList();
		Runnable cleanUp = () -> {
			for (ServerLevel level : server.getAllLevels()) {
				pigs.forEach(id -> {
					Entity pig = level.getEntity(id);
					if (pig != null) pig.discard();
				});
			}
			helper.getLevel().getEntitiesOfClass(ItemEntity.class, returns).forEach(Entity::discard);
			fixture.close();
		};
		helper.testInfo.addListener(new GameTestListener() {
			private void clean() {
				try {
					cleanUp.run();
				}
				catch (GameTestAssertException failed) {
					// the test has failed already; the fixture gave the server its rooms back before it found this
				}
			}
			@Override public void testStructureLoaded(GameTestInfo test) {}
			@Override public void testPassed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testFailed(GameTestInfo test, GameTestRunner runner) { clean(); }
			@Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { clean(); }
		});
		return cleanUp;
	}

	private static Pig pig(GameTestHelper helper, int x, int z) {
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(x, 2, z));
		pig.setNoGravity(true);
		return pig;
	}

	private static BlockPos section(RoomRecord room) {
		return room == null || room.roomSectionX() == null ? null
				: new BlockPos(room.roomSectionX() << 4, room.roomSectionY() << 4, room.roomSectionZ() << 4);
	}

	private static Map<BlockPos, BlockState> blocks(ServerLevel level, BlockPos corner) {
		Map<BlockPos, BlockState> found = new LinkedHashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(15, 15, 15))) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir()) found.put(pos.immutable(), state);
		}
		return found;
	}

	private static Map<BlockPos, BlockState> gems(Map<BlockPos, BlockState> blocks) {
		Map<BlockPos, BlockState> gems = new LinkedHashMap<>();
		blocks.forEach((pos, state) -> {
			if (state.is(ModBlocks.MR_PRESIDENT_EXIT.get())) gems.put(pos, state);
		});
		return gems;
	}
}
