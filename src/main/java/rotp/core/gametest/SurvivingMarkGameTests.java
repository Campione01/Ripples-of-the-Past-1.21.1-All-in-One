package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.RewindStartEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.mixin.history.ServerLevelHistoryAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.world.LoadedChunks;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SurvivingMarkGameTests {
	private static final String BATCH = "jojo_ripples_surviving_mark_";
	private static UUID immune;

	static {
		TimeImmunities.register(JojoMod.resLoc("gametest_surviving_mark"), (entity, question, point, rewinder) ->
				question == TimeImmunities.Question.EXEMPT_FROM_REWIND && entity.getUUID().equals(immune));
	}

	private SurvivingMarkGameTests() {}

	private static WholeWorldRequest square(WorldHistoryScene scene, ServerPlayer owner) {
		return WholeWorldRequest.of(JojoMod.resLoc("gametest_survivor"), owner.getUUID(),
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1))
				.surviveRewinds().keepSavedData("gametest").withCloseOnOwnerLogout(false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "start")
	public static void theStartHoldsWhatTheWorldRewindTakesAway(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer user = scene.player(1.5, 2, 1.5);
		ServerPlayer owner = scene.player(3.5, 2, 1.5);
		BlockPos chest = scene.at(1, 2, 3);
		BlockPos block = scene.at(2, 2, 3);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Pig first = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3));
		List<String> prior = StandHolders.get(scene.server).discRecords();
		scene.afterTest(() -> StandHolders.get(scene.server).discRecords().stream().filter(id -> !prior.contains(id))
				.toList().forEach(StandHolders.get(scene.server)::removeDiscRecord));
		WholeWorldSession world = scene.open("before_blast");
		WholeWorldSession[] mark = new WholeWorldSession[1];
		UUID[] born = new UUID[1];
		UUID[] disc = new UUID[1];
		AABB region = new AABB(block).inflate(160);
		Consumer<RewindStartEvent> listener = event -> {
			if (event.getSource().equals(world.source())) {
				helper.assertTrue(event.getLevel() == scene.level && event.getRewinder() == user
						&& event.getRegion().equals(region) && user.position().equals(event.getOrigin()), "wrong start");
				helper.assertTrue(mark[0] == null, "two announcements");
				mark[0] = scene.open(square(scene, owner));
			}
		};
		NeoForge.EVENT_BUS.addListener(RewindStartEvent.class, listener);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
		helper.runAfterDelay(1, () -> {
			first.remove(Entity.RemovalReason.KILLED);
			born[0] = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(3, 2, 3)).getUUID();
			scene.level.setBlockAndUpdate(block, Blocks.GOLD_BLOCK.defaultBlockState());
			Container box = (Container) scene.level.getBlockEntity(chest);
			box.setItem(0, new ItemStack(Items.EMERALD, 7));
			ItemStack record = StandDiscItem.withStand(new StandInstance(ModStands.STAR_PLATINUM.get()));
			StandDiscItem.markPutOut(user, record);
			disc[0] = StandDiscItem.discId(record);
			box.setItem(1, record);
			PowerClass.STAND.attachGet(owner).setStand(ModStands.HIEROPHANT_GREEN.get());
			owner.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
			owner.getEnderChestInventory().setItem(0, new ItemStack(Items.REDSTONE));
			owner.setHealth(11);
			WorldHistorySquareGameTests.send(owner, scene.at(4, 2, 1));
			RewindStartEvent.post(user, scene.level, region, world.source(), user.position());
			scene.rewind(world, RewindRequest.by(user.getUUID()));
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(mark[0].state() == HistorySession.State.OPEN && mark[0].markGameTime() > world.markGameTime(),
					"the later mark must stand");
			helper.assertTrue(scene.level.getBlockState(block).isAir() && ((Container) scene.level.getBlockEntity(chest)).isEmpty()
					&& scene.level.getEntity(first.getUUID()) != null && scene.level.getEntity(born[0]) == null
					&& scene.online(owner.getUUID()).getInventory().getItem(0).isEmpty(), "the world did not go back");
			scene.rewind(mark[0], RewindRequest.by(owner.getUUID()));
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			Container box = (Container) scene.level.getBlockEntity(chest);
			ServerPlayer back = scene.online(owner.getUUID());
			helper.assertTrue(scene.level.getBlockState(block).is(Blocks.GOLD_BLOCK) && box.countItem(Items.EMERALD) == 7
					&& disc[0].equals(StandDiscItem.discId(box.getItem(1))) && StandHolders.get(scene.server).isOnRecord(disc[0]),
					"the block, its neighbour's contents and the disc record must return");
			helper.assertTrue(scene.level.getEntity(first.getUUID()) == null && scene.level.getEntity(born[0]) instanceof Pig,
					"only the pig alive at the announcement belongs here");
			helper.assertTrue(back.getInventory().countItem(Items.DIAMOND) == 3 && back.getEnderChestInventory().getItem(0).is(Items.REDSTONE)
					&& back.blockPosition().equals(scene.at(4, 2, 1)) && back.getHealth() == 11
					&& PowerClass.STAND.attachGet(back).getPowerType() == ModStands.HIEROPHANT_GREEN.get()
					&& ModStands.HIEROPHANT_GREEN.getId().equals(StandHolders.get(scene.server).getHeld(owner.getUUID())),
					"the holder must come back whole");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "cold")
	public static void theSquareCanReturnBeforeItsChunkLoads(GameTestHelper helper) {
		fromStorage(helper, false);
	}

	@GameTest(template = "empty", timeoutTicks = 600, batch = BATCH + "reload")
	public static void theSquareSeesTheContentsBeforeThePatchLands(GameTestHelper helper) {
		fromStorage(helper, true);
	}

	private static void fromStorage(GameTestHelper helper, boolean loadFirst) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, loadFirst ? 46 : 45));
		tickets.holdChunk(chunk);
		BlockPos chest = WorldHistorySquareGameTests.in(scene, chunk, 6, 6);
		BlockPos block = chest.east(2);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, chest, block));
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Marker constant = EntityType.MARKER.create(scene.level);
		constant.setPos(chest.above(3).getCenter());
		scene.level.addFreshEntity(constant);
		WholeWorldSession early = scene.open("before_unload");
		helper.runAfterDelay(1, () -> {
			((Container) scene.level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
			if (!loadFirst) scene.level.setBlockAndUpdate(block, Blocks.GOLD_BLOCK.defaultBlockState());
			Marker later = EntityType.MARKER.create(scene.level);
			later.setPos(block.above(3).getCenter());
			scene.level.addFreshEntity(later);
			WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_cold_mark"), null,
					new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
			helper.runAfterDelay(1, () -> {
				tickets.release();
				scene.when(() -> LoadedChunks.find(scene.level, chunk.toLong()) == null
						&& !((ServerLevelHistoryAccessor) scene.level).jojo_ripples$entityManager().isLoaded(later.getUUID()),
						300, "the chest and its neighbours unload", () -> {
							scene.rewind(early, RewindRequest.EVERYTHING);
							helper.runAfterDelay(1, () -> {
								scene.rewound();
								helper.assertTrue(PendingStore.of(scene.level).patch(chunk.toLong()) != null
										&& PendingStore.global(scene.server).hasTombstone(later.getUUID()), "no deferred work");
								if (loadFirst) {
									tickets.holdChunk(chunk);
									helper.assertTrue(((Container) scene.level.getBlockEntity(chest)).isEmpty(),
											"the contents-only patch never landed");
								}
								scene.rewind(mark, RewindRequest.EVERYTHING);
								helper.runAfterDelay(1, () -> {
									scene.rewound();
									if (!loadFirst) tickets.holdChunk(chunk);
									scene.when(() -> scene.level.getEntity(constant.getUUID()) != null, 200,
											"stored neighbours return", () -> {
												helper.assertTrue(scene.level.getEntity(later.getUUID()) instanceof Marker
														&& !PendingStore.global(scene.server).hasTombstone(later.getUUID()),
														"the kept marker is missing or has a second copy");
												Container box = (Container) scene.level.getBlockEntity(chest);
												helper.assertTrue(box.countItem(Items.AMETHYST_SHARD) == 4
														&& (loadFirst || scene.level.getBlockState(block).is(Blocks.GOLD_BLOCK)),
														"the old patch overwrote the later mark");
												helper.succeed();
											});
								});
							});
						});
			});
		});
	}

	private static void carry(WorldHistoryScene scene, ServerPlayer player, BlockPos chest) {
		player.gameMode.useItemOn(player, scene.level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(chest.getCenter().add(0, 0.5, 0), Direction.UP, chest, false));
		scene.helper.assertTrue(player.containerMenu != player.inventoryMenu, "could not open the chest");
		Slot from = player.containerMenu.slots.stream().filter(slot -> slot.getItem().is(Items.DIAMOND)).findFirst().orElseThrow();
		player.containerMenu.clicked(from.index, 0, ClickType.QUICK_MOVE, player);
		scene.helper.assertTrue(!from.hasItem(), "the diamond did not move");
		player.closeContainer();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "paid_before")
	public static void whatTheImmunePlayerPutInBeforeTheMarkReturnsOnce(GameTestHelper helper) {
		paid(helper, true);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "paid_after")
	public static void whatTheImmunePlayerPutInAfterTheMarkIsPaidOnce(GameTestHelper helper) {
		paid(helper, false);
	}

	private static void paid(GameTestHelper helper, boolean before) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(1.5, 2, 2.5);
		player.setGameMode(GameType.SURVIVAL);
		immune = player.getUUID();
		scene.afterTest(() -> immune = null);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
		BlockPos chest = scene.at(1, 2, 3);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		WholeWorldSession early = scene.open("before_the_gift");
		WholeWorldSession[] mark = new WholeWorldSession[1];
		helper.runAfterDelay(1, () -> {
			if (before) carry(scene, player, chest);
		});
		helper.runAfterDelay(2, () -> mark[0] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_gift"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(chest), 1)).surviveRewinds()));
		helper.runAfterDelay(3, () -> {
			if (!before) carry(scene, player, chest);
			helper.assertTrue(((Container) scene.level.getBlockEntity(chest)).countItem(Items.DIAMOND) == 1
					&& player.getInventory().countItem(Items.DIAMOND) == 0, "one diamond given");
			scene.rewind(early, RewindRequest.EVERYTHING.respectingTimeImmunities());
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			helper.assertTrue(scene.online(immune) == player && player.getInventory().countItem(Items.DIAMOND) == 1
					&& ((Container) scene.level.getBlockEntity(chest)).isEmpty() && scene.itemsAround() == 0,
					"the immune giver must be paid once");
			scene.rewind(mark[0], RewindRequest.EVERYTHING.respectingTimeImmunities().withoutWhatOthersGot());
		});
		helper.runAfterDelay(5, () -> {
			scene.rewound();
			helper.assertTrue(scene.online(immune) == player && player.getInventory().countItem(Items.DIAMOND) == (before ? 0 : 1)
					&& ((Container) scene.level.getBlockEntity(chest)).countItem(Items.DIAMOND) == (before ? 1 : 0)
					&& scene.itemsAround() == 0, "the gift and its repayment must account for exactly one diamond");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "away_put")
	public static void aPlayerAwayAtTheMarkHadFilledTheChest(GameTestHelper helper) {
		away(helper, true);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "away_took")
	public static void aPlayerAwayAtTheMarkHadEmptiedTheChest(GameTestHelper helper) {
		away(helper, false);
	}

	private static void away(GameTestHelper helper, boolean put) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(1.5, 2, 2.5);
		player.setGameMode(GameType.SURVIVAL);
		UUID id = player.getUUID();
		BlockPos chest = scene.at(1, 2, 3);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Container source = put ? player.getInventory() : (Container) scene.level.getBlockEntity(chest);
		source.setItem(0, new ItemStack(Items.DIAMOND));
		WholeWorldSession early = scene.open("before_logout");
		WholeWorldSession[] mark = new WholeWorldSession[1];
		helper.runAfterDelay(1, () -> carry(scene, player, chest));
		helper.runAfterDelay(2, () -> scene.server.getPlayerList().remove(player));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(scene.server.getPlayerList().getPlayer(id) == null, "still online at the square mark");
			mark[0] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_away"), null,
					new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(chest), 1)).surviveRewinds());
			scene.rewind(early, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			helper.assertTrue(PendingStore.global(scene.server).player(id) != null, "no queued player");
			scene.login(player.getGameProfile());
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(scene.online(id).getInventory().countItem(Items.DIAMOND) == (put ? 1 : 0)
					&& ((Container) scene.level.getBlockEntity(chest)).countItem(Items.DIAMOND) == (put ? 0 : 1)
					&& scene.itemsAround() == 0, "one diamond, as before the trade");
			scene.rewind(mark[0], RewindRequest.EVERYTHING.withoutWhatOthersGot());
		});
		helper.runAfterDelay(7, () -> {
			scene.rewound();
			helper.assertTrue(scene.online(id).getInventory().countItem(Items.DIAMOND) == (put ? 0 : 1)
					&& ((Container) scene.level.getBlockEntity(chest)).countItem(Items.DIAMOND) == (put ? 1 : 0)
					&& scene.itemsAround() == 0, "one diamond, as at logout");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "carried")
	public static void theDiamondIsTakenFromItsLastHolder(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 47));
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		tickets.holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos inside = WorldHistorySquareGameTests.in(scene, chunk, 1, 6);
		BlockPos outside = inside.west(3);
		BlockPos last = outside.north(3);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, inside, outside, last));
		for (BlockPos pos : List.of(inside, outside, last)) scene.level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
		((Container) scene.level.getBlockEntity(outside)).setItem(0, new ItemStack(Items.DIAMOND));
		ServerPlayer carrier = scene.player(1.5, 2, 1.5);
		ServerPlayer stranger = scene.player(2.5, 2, 2.5);
		carrier.setGameMode(GameType.SURVIVAL);
		stranger.setGameMode(GameType.SURVIVAL);
		WorldHistorySquareGameTests.send(carrier, inside.west().south());
		WorldHistorySquareGameTests.send(stranger, outside.north());
		WholeWorldSession early = scene.open("outside_diamond");
		WholeWorldSession[] mark = new WholeWorldSession[1];
		helper.runAfterDelay(1, () -> carry(scene, carrier, outside));
		helper.runAfterDelay(2, () -> {
			carry(scene, carrier, inside);
			mark[0] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_inside"), carrier.getUUID(),
					new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
			scene.rewind(early, RewindRequest.by(stranger.getUUID()));
		});
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).isEmpty(), "the diamond stayed inside");
			carry(scene, scene.online(stranger.getUUID()), outside);
		});
		helper.runAfterDelay(4, () -> carry(scene, scene.online(stranger.getUUID()), last));
		helper.runAfterDelay(5, () -> scene.rewind(mark[0], RewindRequest.by(carrier.getUUID()).withoutWhatOthersGot()));
		helper.runAfterDelay(6, () -> {
			scene.rewound();
			helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).countItem(Items.DIAMOND) == 1
					&& ((Container) scene.level.getBlockEntity(outside)).isEmpty()
					&& ((Container) scene.level.getBlockEntity(last)).isEmpty()
					&& scene.online(stranger.getUUID()).getInventory().countItem(Items.DIAMOND) == 0
					&& scene.online(carrier.getUUID()).getInventory().countItem(Items.DIAMOND) == 0,
					"only the inside chest must have the diamond");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper")
	public static void aHopperPutsOneAcrossTheBoundary(GameTestHelper helper) {
		push(helper, true);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper_out")
	public static void aHopperPushesOutOfTheSquare(GameTestHelper helper) {
		push(helper, false);
	}

	private static void push(GameTestHelper helper, boolean intoSquare) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 48));
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		tickets.holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos inside = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		BlockPos outside = inside.west();
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, inside, outside));
		scene.level.setBlockAndUpdate(inside, Blocks.CHEST.defaultBlockState());
		scene.level.setBlockAndUpdate(outside, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(outside);
		hopper.setItem(0, new ItemStack(Items.DIAMOND, 2));
		hopper.setCooldown(30);
		WholeWorldSession early = scene.open("before_hopper");
		helper.runAfterDelay(1, () -> {
			hopper.setCooldown(0);
			scene.when(() -> ((Container) scene.level.getBlockEntity(inside)).countItem(Items.DIAMOND) == 1, 8,
					"hopper pushes one", () -> {
						WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_hopper"), null,
								new WholeWorldRequest.Square(scene.level.dimension(), intoSquare ? chunk : new ChunkPos(outside), 0))
								.surviveRewinds());
						scene.rewind(early, RewindRequest.EVERYTHING);
						helper.runAfterDelay(1, () -> {
							scene.rewound();
							helper.assertTrue(((Container) scene.level.getBlockEntity(outside)).countItem(Items.DIAMOND) == 2
									&& ((Container) scene.level.getBlockEntity(inside)).isEmpty(),
									"the earlier rewind did not refill the hopper");
							scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
						});
						helper.runAfterDelay(2, () -> {
							scene.rewound();
							helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).countItem(Items.DIAMOND) == 1
									&& ((Container) scene.level.getBlockEntity(outside)).countItem(Items.DIAMOND) == 1,
									"the hopper and chest must have one each");
							helper.succeed();
						});
					});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "hopper_double_out")
	public static void aHopperPushesIntoTheLeftHalfAndFillsTheRight(GameTestHelper helper) {
		doubleChest(helper, false);
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "hopper_double_under")
	public static void aHopperUnderTheLeftHalfDrawsFromTheRight(GameTestHelper helper) {
		doubleChest(helper, true);
	}

	private static void doubleChest(GameTestHelper helper, boolean draw) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 52));
		ChunkPos square = new ChunkPos(chunk.x - 1, chunk.z);
		new GameTestChunkTickets(helper).holdChunk(chunk).holdChunk(square);
		BlockPos left = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		BlockPos right = left.east();
		BlockPos machine = draw ? left.below() : left.west();
		BlockPos across = draw ? machine.west() : machine;
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, left, right, machine, across));
		var half = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		scene.level.setBlock(left, half.setValue(ChestBlock.TYPE, ChestType.LEFT), flags);
		scene.level.setBlock(right, half.setValue(ChestBlock.TYPE, ChestType.RIGHT), flags);
		if (draw) scene.level.setBlockAndUpdate(across, Blocks.BARREL.defaultBlockState());
		scene.level.setBlockAndUpdate(machine, Blocks.HOPPER.defaultBlockState()
				.setValue(HopperBlock.FACING, draw ? Direction.WEST : Direction.EAST));
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(machine);
		hopper.setCooldown(30);
		((Container) scene.level.getBlockEntity(draw ? right : machine)).setItem(0, new ItemStack(Items.DIAMOND));
		WholeWorldSession early = scene.open("before_double_chest");
		helper.runAfterDelay(1, () -> {
			hopper.setCooldown(0);
			scene.when(() -> diamonds(scene, draw ? across : right) == 1, 18, "the transfer through the left half", () -> {
				helper.assertTrue(diamonds(scene, left) == 0 && diamonds(scene, machine) == 0
						&& diamonds(scene, right) == (draw ? 0 : 1), "the right half alone must change");
				WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_double_chest"), null,
						new WholeWorldRequest.Square(scene.level.dimension(), square, 0)).surviveRewinds());
				scene.rewind(early, RewindRequest.EVERYTHING);
				helper.runAfterDelay(1, () -> {
					scene.rewound();
					helper.assertTrue(diamonds(scene, left) == 0 && diamonds(scene, right) == (draw ? 1 : 0)
							&& diamonds(scene, across) == (draw ? 0 : 1), "the older rewind must undo the transfer");
					scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
				});
				helper.runAfterDelay(2, () -> {
					scene.rewound();
					helper.assertTrue(diamonds(scene, left) + diamonds(scene, right) == (draw ? 0 : 1)
							&& diamonds(scene, machine) == 0 && diamonds(scene, across) == (draw ? 1 : 0),
							"one diamond between both halves, the hopper and its destination");
					helper.succeed();
				});
			});
		});
	}

	private static int diamonds(WorldHistoryScene scene, BlockPos pos) {
		return ((Container) scene.level.getBlockEntity(pos)).countItem(Items.DIAMOND);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "hopper_cart")
	public static void aHopperDrawsFromTheChestCartAcrossTheEdge(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 50));
		new GameTestChunkTickets(helper).holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos edge = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		BlockPos outside = edge.west();
		scene.level.setBlockAndUpdate(outside, Blocks.HOPPER.defaultBlockState());
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(outside);
		hopper.setCooldown(40);
		MinecartChest cart = EntityType.CHEST_MINECART.create(scene.level);
		cart.setPos(edge.getX() + 0.05, edge.getY() + 1, edge.getZ() + 0.5);
		cart.setNoGravity(true);
		cart.setItem(0, new ItemStack(Items.DIAMOND, 2));
		scene.level.addFreshEntity(cart);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, new ChunkPos(outside), outside));
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk));
		WholeWorldSession early = scene.open("before_cart");
		helper.runAfterDelay(1, () -> {
			hopper.setCooldown(0);
			scene.when(() -> hopper.countItem(Items.DIAMOND) == 1, 8, "hopper took one from the cart", () -> {
				helper.assertTrue(cart.countItem(Items.DIAMOND) == 1, "cart did not give up one");
				WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_cart"), null,
						new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
				scene.rewind(early, RewindRequest.EVERYTHING);
				helper.runAfterDelay(1, () -> {
					scene.rewound();
					helper.assertTrue(((Container) scene.level.getBlockEntity(outside)).isEmpty()
							&& ((Container) scene.level.getEntity(cart.getUUID())).countItem(Items.DIAMOND) == 2,
							"the first rewind did not refill the cart");
					scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
				});
				helper.runAfterDelay(2, () -> {
					scene.rewound();
					helper.assertTrue(((Container) scene.level.getBlockEntity(outside)).countItem(Items.DIAMOND) == 1
							&& ((Container) scene.level.getEntity(cart.getUUID())).countItem(Items.DIAMOND) == 1,
							"the cart and hopper must have one each");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "partial")
	public static void aHopperTakesOnlyPartOfALooseStack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 49));
		new GameTestChunkTickets(helper).holdChunk(chunk).holdChunk(new ChunkPos(chunk.x - 1, chunk.z));
		BlockPos inside = WorldHistorySquareGameTests.in(scene, chunk, 0, 6);
		scene.afterTest(() -> {
			WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk, inside);
			WorldHistoryDataGameTests.clearFarPlace(scene.level, new ChunkPos(inside.west()));
		});
		scene.level.setBlockAndUpdate(inside, Blocks.HOPPER.defaultBlockState());
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(inside);
		hopper.setCooldown(30);
		for (int slot = 0; slot < 5; slot++) hopper.setItem(slot, new ItemStack(Items.DIAMOND, slot == 0 ? 63 : 64));
		ItemEntity stack = new ItemEntity(scene.level, inside.getX() - 0.05, inside.getY() + 1, inside.getZ() + 0.5,
				new ItemStack(Items.DIAMOND, 2));
		stack.setNoGravity(true);
		stack.setDeltaMovement(Vec3.ZERO);
		scene.level.addFreshEntity(stack);
		WholeWorldSession early = scene.open("before_sweep");
		helper.runAfterDelay(1, () -> {
			helper.assertTrue(!HopperBlockEntity.addItem(hopper, stack) && stack.getItem().getCount() == 1, "one must fit");
			WholeWorldSession mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_swept"), null,
					new WholeWorldRequest.Square(scene.level.dimension(), chunk, 0)).surviveRewinds());
			scene.rewind(early, RewindRequest.EVERYTHING);
			helper.runAfterDelay(1, () -> {
				scene.rewound();
				helper.assertTrue(((ItemEntity) scene.level.getEntity(stack.getUUID())).getItem().getCount() == 2,
						"the loose stack was not restored");
				scene.rewind(mark, RewindRequest.EVERYTHING.withoutWhatOthersGot());
			});
			helper.runAfterDelay(2, () -> {
				scene.rewound();
				helper.assertTrue(((Container) scene.level.getBlockEntity(inside)).countItem(Items.DIAMOND) == 320
						&& ((ItemEntity) scene.level.getEntity(stack.getUUID())).getItem().getCount() == 1,
						"the hopper must get exactly one back from the loose stack");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square")
	public static void aSquareOnlySparesForeignOptedInMarks(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer user = scene.player(1.5, 2, 1.5);
		ServerPlayer owner = scene.player(3.5, 2, 1.5);
		WholeWorldSession early = WorldHistorySquareGameTests.open(scene, "earlier");
		WholeWorldSession[] marks = new WholeWorldSession[3];
		helper.runAfterDelay(1, () -> {
			marks[0] = scene.open(square(scene, owner));
			marks[1] = scene.open(square(scene, user));
			marks[2] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("ordinary"), owner.getUUID(), square(scene, owner).square()));
			scene.rewind(early, RewindRequest.by(user.getUUID()));
		});
		helper.runAfterDelay(2, () -> {
			scene.rewound();
			helper.assertTrue(marks[0].state() == HistorySession.State.OPEN
					&& marks[1].closeReason() == HistoryCloseReason.MARK_UNDONE
					&& marks[2].closeReason() == HistoryCloseReason.MARK_UNDONE, "only the foreign opt-in stands");
			helper.succeed();
		});
	}
}
