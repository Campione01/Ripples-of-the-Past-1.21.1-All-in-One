package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The fate ledger and a player's use of a block (owner, R773 G9): what he did to an anvil, a container or a consumable
 * block in the span comes again at its moment with his side of it, at a place that still holds that kind of block.
 * States only move forward; items are moved between him and the container, never made.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateBlockUseGameTests {
	private static final String BATCH = "jojo_ripples_fate_ledger_block_";

	private FateBlockUseGameTests() {}

	// ---- fixtures

	private static LedgerRecording record(WorldHistoryScene scene, String name, WholeWorldSession reach) {
		LedgerRecording recording = FateLedger.record(scene.server,
				new LedgerRequest(JojoMod.resLoc("gametest_fate_block_" + name), null, reach)).orElseThrow();
		scene.afterTest(recording::close);
		return recording;
	}

	private static LedgerSession apply(WorldHistoryScene scene, Ledger ledger, ApplyRequest request) {
		LedgerSession session = FateLedger.apply(scene.server, ledger, request).orElseThrow();
		scene.afterTest(() -> session.end(JojoMod.resLoc("gametest_over")));
		return session;
	}

	private static ServerPlayer survivor(WorldHistoryScene scene, double x, double z) {
		ServerPlayer player = scene.player(x, 2.0, z);
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	// a right-click on the block with what he holds in his main hand, as the game's packet handler makes it
	private static void use(GameTestHelper helper, ServerPlayer player, BlockPos pos) {
		boolean used = player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)).consumesAction();
		helper.assertTrue(used, "Fixture: the use of " + player.serverLevel().getBlockState(pos) + " did nothing");
	}

	private static List<FateNode> nodes(Ledger ledger, UUID subject, net.minecraft.resources.ResourceLocation kind) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && node.kind().equals(kind)).toList();
	}

	private static FateNode useAt(GameTestHelper helper, Ledger ledger, UUID subject, BlockPos pos) {
		List<FateNode> found = nodes(ledger, subject, FateKinds.BLOCK_USE).stream()
				.filter(node -> node.payload().getInt("X") == pos.getX() && node.payload().getInt("Y") == pos.getY()
						&& node.payload().getInt("Z") == pos.getZ())
				.toList();
		helper.assertTrue(found.size() == 1, "one use of the block at " + pos.toShortString() + " is a node: " + ledger.nodes());
		return found.get(0);
	}

	private static int count(Container container, Item item) {
		int found = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (container.getItem(slot).is(item)) {
				found += container.getItem(slot).getCount();
			}
		}
		return found;
	}

	private static int onTheGround(WorldHistoryScene scene, Item item) {
		int found = 0;
		for (ItemEntity entity : scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.at(2, 2, 2)).inflate(6.0))) {
			if (entity.isAlive() && entity.getItem().is(item)) {
				found += entity.getItem().getCount();
			}
		}
		return found;
	}

	private static Container container(ServerLevel level, BlockPos pos) {
		return (Container) level.getBlockEntity(pos);
	}

	// the rewind to the session's mark, and the ledger applied right after it, in the same safe point
	private static void rewindAndApply(WorldHistoryScene scene, WholeWorldSession session, Ledger ledger,
			LedgerSession[] fate, String[] failure) {
		WorldHistory.runAtSafePoint(scene.server, () -> {
			RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
			if (!rewind.run()) {
				failure[0] = "the rewind did not run: " + rewind.refusal();
				return;
			}
			fate[0] = apply(scene, ledger, ApplyRequest.plain());
		});
	}

	// ---- tests

	// An anvil repair in the span comes again at its moment as a whole (G10): the sword he put in becomes the repaired
	// one again, with the wear it has now moved by what the repair did; the ingot and the levels are taken once; the
	// anvil is worn again, facing as it stands. The next loop's record holds the use once. The same use is skipped when
	// he no longer has the sword, the anvil's wear with it, and a place that holds another block does not take it.
	@GameTest(template = "empty", timeoutTicks = 140, batch = BATCH + "anvil")
	public static void anAnvilRepairComesAgainWithItsResultAtItsMoment(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos anvil = scene.at(2, 2, 2);
		level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.EAST));
		ServerPlayer first = survivor(scene, 2.5, 3.5);
		UUID id = first.getUUID();
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		sword.setDamageValue(100);
		first.getInventory().setItem(0, sword);
		first.getInventory().setItem(1, new ItemStack(Items.IRON_INGOT));
		first.giveExperienceLevels(30);
		// the wear is a roll of 12%: this anvil always wears
		Consumer<AnvilRepairEvent> sure = event -> {
			if (event.getEntity().getUUID().equals(id)) {
				event.setBreakChance(1.0F);
			}
		};
		NeoForge.EVENT_BUS.addListener(sure);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(sure));
		WholeWorldSession session = scene.open("fate_block_anvil");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		String[] failure = new String[1];
		int[] at = new int[1];
		int[] cost = new int[1];
		FateNode[] recorded = new FateNode[1];
		ItemStack[] made = new ItemStack[1];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "anvil", session));

		helper.runAfterDelay(3, () -> {
			use(helper, first, anvil);
			helper.assertTrue(first.containerMenu instanceof AnvilMenu, "Fixture: the anvil's screen did not open");
		});
		helper.runAfterDelay(4, () -> {
			// the sword and the ingot into the anvil, as a shift-click puts them there
			first.containerMenu.clicked(30, 0, ClickType.QUICK_MOVE, first);
			first.containerMenu.clicked(31, 0, ClickType.QUICK_MOVE, first);
			cost[0] = ((AnvilMenu) first.containerMenu).getCost();
			helper.assertTrue(cost[0] > 0 && !first.containerMenu.getSlot(2).getItem().isEmpty(),
					"Fixture: the anvil offers no repair");
		});
		helper.runAfterDelay(5, () -> {
			at[0] = recording[0].offset();
			first.containerMenu.clicked(2, 0, ClickType.QUICK_MOVE, first);
			BlockState worn = level.getBlockState(anvil);
			helper.assertTrue(worn.is(Blocks.CHIPPED_ANVIL) && worn.getValue(AnvilBlock.FACING) == Direction.EAST
					&& first.experienceLevel == 30 - cost[0], "Fixture: the repair did not wear the anvil or take the levels: "
							+ worn + ", level " + first.experienceLevel);
			made[0] = ItemStack.EMPTY;
			for (int slot = 0; slot < first.getInventory().getContainerSize(); slot++) {
				if (first.getInventory().getItem(slot).is(Items.IRON_SWORD)) {
					made[0] = first.getInventory().getItem(slot).copy();
				}
			}
			helper.assertTrue(made[0].is(Items.IRON_SWORD) && made[0].getDamageValue() < 100,
					"Fixture: the repaired sword is not in his inventory: " + made[0]);
		});
		helper.runAfterDelay(6, first::closeContainer);
		helper.runAfterDelay(8, () -> {
			Ledger ledger = recording[0].cut();
			FateNode use = useAt(helper, ledger, id, anvil);
			recorded[0] = use;
			helper.assertTrue(use.offset() == at[0] && use.payload().getCompound("From").getString("Name").equals("minecraft:anvil")
					&& use.payload().getCompound("To").getString("Name").equals("minecraft:chipped_anvil")
					&& !use.payload().contains("Moves") && !use.payload().contains("Took"),
					"the use is the anvil's wear, at its moment: " + use);
			ListTag crafts = use.payload().getList("Crafts", Tag.TAG_COMPOUND);
			CompoundTag craft = crafts.isEmpty() ? new CompoundTag() : crafts.getCompound(0);
			ItemStack input = ItemStack.parseOptional(level.registryAccess(), craft.getCompound("Input"));
			ItemStack result = ItemStack.parseOptional(level.registryAccess(), craft.getCompound("Result"));
			helper.assertTrue(crafts.size() == 1 && input.is(Items.IRON_SWORD) && input.getDamageValue() == 100
					&& ItemStack.matches(result, made[0]) && craft.getInt("Levels") == cost[0]
					&& craft.getCompound("Material").getString("id").equals("minecraft:iron_ingot")
					&& craft.getInt("MaterialCount") == 1,
					"with the repair: the sword he put in, the ingot, the levels and the sword it made: " + craft);
			helper.assertTrue(nodes(ledger, id, FateKinds.EXPERIENCE_SPENT).isEmpty(),
					"the levels are the repair's own cost, no node of their own: " + nodes(ledger, id, FateKinds.EXPERIENCE_SPENT));
			helper.assertTrue(nodes(ledger, id, FateKinds.ITEMS_USED).isEmpty(),
					"what went into the anvil's screen is no item used up: " + nodes(ledger, id, FateKinds.ITEMS_USED));
			rewindAndApply(scene, session, ledger, fate, failure);
		});
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			ServerPlayer player = scene.online(id);
			Inventory inventory = player.getInventory();
			helper.assertTrue(level.getBlockState(anvil).is(Blocks.ANVIL) && player.experienceLevel == 30
					&& inventory.getItem(0).is(Items.IRON_SWORD) && inventory.getItem(0).getDamageValue() == 100
					&& inventory.countItem(Items.IRON_INGOT) == 1, "Fixture: the rewind put the anvil, his sword, his ingot and his levels back");
			// this time the sword is worn more before the moment: the repair is put on the wear it has
			inventory.getItem(0).setDamageValue(120);
			int expected = 120 + made[0].getDamageValue() - 100;
			scene.when(() -> fate[0].offset() > at[0], 30, "the anvil's moment", () -> {
				BlockState now = level.getBlockState(anvil);
				helper.assertTrue(now.is(Blocks.CHIPPED_ANVIL) && now.getValue(AnvilBlock.FACING) == Direction.EAST,
						"at its moment the anvil is worn again, facing as it stands: " + now);
				ItemStack expect = made[0].copy();
				expect.setDamageValue(expected);
				helper.assertTrue(inventory.countItem(Items.IRON_SWORD) == 1 && ItemStack.matches(inventory.getItem(0), expect),
						"the sword he put in is the repaired one again, its wear moved by the repair: " + inventory.getItem(0)
								+ " for " + expect);
				helper.assertTrue(player.experienceLevel == 30 - cost[0] && inventory.countItem(Items.IRON_INGOT) == 0,
						"and the levels and the ingot are taken once: " + player.experienceLevel + ", "
								+ inventory.countItem(Items.IRON_INGOT));
				helper.runAfterDelay(2, () -> {
					Ledger again = recording[0].cut();
					helper.assertTrue(nodes(again, id, FateKinds.BLOCK_USE).size() == 1
							&& nodes(again, id, FateKinds.EXPERIENCE_SPENT).isEmpty()
							&& nodes(again, id, FateKinds.ITEMS_USED).isEmpty(),
							"the next loop's record holds the use once, as it came due: " + again.nodes());
					theUseIsSkippedWhenTheSwordIsGone(scene, anvil, player, recorded[0]);
				});
			});
		});
	}

	private static void theUseIsSkippedWhenTheSwordIsGone(WorldHistoryScene scene, BlockPos anvil, ServerPlayer player,
			FateNode use) {
		GameTestHelper helper = scene.helper;
		Inventory inventory = player.getInventory();
		scene.level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState().setValue(AnvilBlock.FACING, Direction.EAST));
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(Items.IRON_SWORD)) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		inventory.add(new ItemStack(Items.IRON_INGOT));
		player.giveExperienceLevels(30 - player.experienceLevel);
		LedgerSession fate = apply(scene, Ledger.builder(JojoMod.resLoc("gametest_fate_block_anvil_no_input"))
				.node(FateKinds.BLOCK_USE, player.getUUID(), 2, use.payload(), null).build(), ApplyRequest.plain());
		scene.when(() -> !fate.running(), 20, "the node of the use without its sword came due", () -> {
			helper.assertTrue(scene.level.getBlockState(anvil).is(Blocks.ANVIL) && player.experienceLevel == 30
					&& inventory.countItem(Items.IRON_INGOT) == 1 && inventory.countItem(Items.IRON_SWORD) == 0,
					"without the sword he put in nothing of the use comes, the anvil's wear neither: "
							+ scene.level.getBlockState(anvil) + ", level " + player.experienceLevel);
			helper.assertTrue(fate.summary().applied() == 0 && fate.summary().voided() == 1,
					"and the node is void: " + fate.summary());
			aPlaceThatHoldsAnotherBlockDoesNotTakeTheUse(scene, anvil, player.getUUID(), use);
		});
	}

	private static void aPlaceThatHoldsAnotherBlockDoesNotTakeTheUse(WorldHistoryScene scene, BlockPos anvil, UUID id,
			FateNode use) {
		GameTestHelper helper = scene.helper;
		scene.level.setBlockAndUpdate(anvil, Blocks.STONE.defaultBlockState());
		Ledger gone = Ledger.builder(JojoMod.resLoc("gametest_fate_block_anvil_gone"))
				.node(FateKinds.BLOCK_USE, id, 2, use.payload(), null).build();
		LedgerSession fate = apply(scene, gone, ApplyRequest.plain());
		scene.when(() -> !fate.running(), 20, "the node of the gone anvil came due", () -> {
			helper.assertTrue(scene.level.getBlockState(anvil).is(Blocks.STONE)
					&& fate.summary().applied() == 0 && fate.summary().voided() == 1,
					"a place that holds stone does not take the anvil's use, and the node is void: " + fate.summary());
			helper.succeed();
		});
	}

	// An enchant at an enchanting table comes again at its moment (G10): the sword he put in becomes the enchanted one he
	// made then, and the lapis and the level it took are taken once. The levels are the enchant's own, no node of
	// their own.
	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "enchanting")
	public static void anEnchantComesAgainWithItsResultAtItsMoment(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos table = scene.at(2, 2, 2);
		level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState());
		ServerPlayer first = survivor(scene, 2.5, 3.5);
		UUID id = first.getUUID();
		first.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
		first.getInventory().setItem(1, new ItemStack(Items.LAPIS_LAZULI, 3));
		first.giveExperienceLevels(30);
		WholeWorldSession session = scene.open("fate_block_enchanting");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		String[] failure = new String[1];
		int[] at = new int[1];
		ItemStack[] made = new ItemStack[1];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "enchanting", session));

		helper.runAfterDelay(3, () -> {
			use(helper, first, table);
			helper.assertTrue(first.containerMenu instanceof EnchantmentMenu, "Fixture: the enchanting table's screen did not open");
		});
		helper.runAfterDelay(4, () -> {
			// the sword and the lapis into the table, as a shift-click puts them there
			first.containerMenu.clicked(29, 0, ClickType.QUICK_MOVE, first);
			first.containerMenu.clicked(30, 0, ClickType.QUICK_MOVE, first);
			helper.assertTrue(((EnchantmentMenu) first.containerMenu).costs[0] > 0, "Fixture: the table offers no enchant");
		});
		helper.runAfterDelay(5, () -> {
			at[0] = recording[0].offset();
			helper.assertTrue(first.containerMenu.clickMenuButton(first, 0), "Fixture: the enchant was refused");
			made[0] = first.containerMenu.getSlot(0).getItem().copy();
			helper.assertTrue(made[0].is(Items.IRON_SWORD) && made[0].isEnchanted() && first.experienceLevel == 29
					&& first.containerMenu.getSlot(1).getItem().getCount() == 2,
					"Fixture: the enchant did not happen as the game makes it: " + made[0] + ", level " + first.experienceLevel);
		});
		helper.runAfterDelay(6, first::closeContainer);
		helper.runAfterDelay(8, () -> {
			Ledger ledger = recording[0].cut();
			CompoundTag use = useAt(helper, ledger, id, table).payload();
			ListTag crafts = use.getList("Crafts", Tag.TAG_COMPOUND);
			CompoundTag craft = crafts.isEmpty() ? new CompoundTag() : crafts.getCompound(0);
			ItemStack input = ItemStack.parseOptional(level.registryAccess(), craft.getCompound("Input"));
			ItemStack result = ItemStack.parseOptional(level.registryAccess(), craft.getCompound("Result"));
			helper.assertTrue(crafts.size() == 1 && input.is(Items.IRON_SWORD) && !input.isEnchanted()
					&& ItemStack.matches(result, made[0]) && craft.getInt("Levels") == 1
					&& craft.getCompound("Material").getString("id").equals("minecraft:lapis_lazuli")
					&& craft.getInt("MaterialCount") == 1 && !use.contains("To"),
					"the use is the enchant: the plain sword, one lapis, one level and the sword it made: " + use);
			helper.assertTrue(nodes(ledger, id, FateKinds.EXPERIENCE_SPENT).isEmpty() && nodes(ledger, id, FateKinds.ITEMS_USED).isEmpty(),
					"the level is the enchant's own cost and nothing is used up: " + ledger.nodes());
			rewindAndApply(scene, session, ledger, fate, failure);
		});
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			ServerPlayer player = scene.online(id);
			Inventory inventory = player.getInventory();
			helper.assertTrue(player.experienceLevel == 30 && inventory.countItem(Items.LAPIS_LAZULI) == 3
					&& inventory.getItem(0).is(Items.IRON_SWORD) && !inventory.getItem(0).isEnchanted(),
					"Fixture: the rewind put his plain sword, his lapis and his levels back");
			scene.when(() -> fate[0].offset() > at[0], 30, "the enchant's moment", () -> {
				helper.assertTrue(inventory.countItem(Items.IRON_SWORD) == 1 && ItemStack.matches(inventory.getItem(0), made[0]),
						"the sword he put in is the enchanted one he made then: " + inventory.getItem(0) + " for " + made[0]);
				helper.assertTrue(player.experienceLevel == 29 && inventory.countItem(Items.LAPIS_LAZULI) == 2,
						"and the level and the lapis are taken once: " + player.experienceLevel + ", "
								+ inventory.countItem(Items.LAPIS_LAZULI));
				helper.succeed();
			});
		});
	}

	// A chest he emptied in the span is emptied again with no duplicate: he took 10 diamonds through the cursor and 5
	// gold with a shift-click; in this loop he took 6 diamonds back himself before the moment, and the moment gives him
	// the other 4. A barrel he filled, closing its screen in the same tick, is filled again from him. None of it is an
	// item used up, and the next loop's record holds each use once.
	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "containers")
	public static void aChestEmptiedInTheSpanIsEmptiedAgainWithNoDuplicate(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 2);
		BlockPos barrel = scene.at(3, 2, 1);
		level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
		container(level, chest).setItem(3, new ItemStack(Items.DIAMOND, 10));
		container(level, chest).setItem(7, new ItemStack(Items.GOLD_INGOT, 5));
		ServerPlayer first = survivor(scene, 2.5, 3.5);
		UUID id = first.getUUID();
		first.getInventory().setItem(0, new ItemStack(Items.EMERALD, 4));
		WholeWorldSession session = scene.open("fate_block_containers");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		String[] failure = new String[1];
		int[] at = new int[2];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "containers", session));

		helper.runAfterDelay(3, () -> {
			use(helper, first, chest);
			helper.assertTrue(first.containerMenu instanceof ChestMenu, "Fixture: the chest's screen did not open");
		});
		// the diamonds stay on his cursor over this tick's end: they are still his
		helper.runAfterDelay(4, () -> first.containerMenu.clicked(3, 0, ClickType.PICKUP, first));
		helper.runAfterDelay(5, () -> {
			at[0] = recording[0].offset();
			first.containerMenu.clicked(30, 0, ClickType.PICKUP, first);
			first.containerMenu.clicked(7, 0, ClickType.QUICK_MOVE, first);
			helper.assertTrue(first.getInventory().countItem(Items.DIAMOND) == 10 && first.getInventory().countItem(Items.GOLD_INGOT) == 5
					&& container(level, chest).isEmpty(), "Fixture: he did not empty the chest");
			first.closeContainer();
		});
		helper.runAfterDelay(6, () -> {
			use(helper, first, barrel);
			helper.assertTrue(first.containerMenu instanceof ChestMenu, "Fixture: the barrel's screen did not open");
		});
		// put in and the screen closed in one tick
		helper.runAfterDelay(7, () -> {
			at[1] = recording[0].offset();
			first.containerMenu.clicked(54, 0, ClickType.QUICK_MOVE, first);
			first.closeContainer();
			helper.assertTrue(count(container(level, barrel), Items.EMERALD) == 4, "Fixture: the emeralds are not in the barrel");
		});
		helper.runAfterDelay(9, () -> {
			Ledger ledger = recording[0].cut();
			ListTag taken = useAt(helper, ledger, id, chest).payload().getList("Moves", Tag.TAG_COMPOUND);
			helper.assertTrue(taken.size() == 2 && move(taken, 3, -10, "diamond") && move(taken, 7, -5, "gold_ingot"),
					"the chest's use moved 10 diamonds and 5 gold out of their slots to him: " + taken);
			ListTag put = useAt(helper, ledger, id, barrel).payload().getList("Moves", Tag.TAG_COMPOUND);
			helper.assertTrue(put.size() == 1 && move(put, 0, 4, "emerald"), "the barrel's moved 4 emeralds in from him: " + put);
			helper.assertTrue(nodes(ledger, id, FateKinds.ITEMS_USED).isEmpty(),
					"neither the stack on his cursor nor what went into the barrel as its screen closed is used up: "
							+ nodes(ledger, id, FateKinds.ITEMS_USED));
			rewindAndApply(scene, session, ledger, fate, failure);
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			ServerPlayer player = scene.online(id);
			Inventory inventory = player.getInventory();
			Container box = container(level, chest);
			helper.assertTrue(count(box, Items.DIAMOND) == 10 && count(box, Items.GOLD_INGOT) == 5
					&& inventory.countItem(Items.DIAMOND) == 0 && inventory.countItem(Items.EMERALD) == 4
					&& container(level, barrel).isEmpty(), "Fixture: the rewind put the chest, the barrel and him back");
			helper.assertTrue(fate[0].offset() < at[0], "Fixture: the chest's moment has passed already");
			// this loop: he takes 6 of the diamonds himself before the moment
			inventory.add(box.removeItem(3, 6));
			box.setChanged();
			scene.when(() -> fate[0].offset() > at[1], 30, "both moments", () -> {
				helper.assertTrue(inventory.countItem(Items.DIAMOND) == 10 && count(box, Items.DIAMOND) == 0
						&& onTheGround(scene, Items.DIAMOND) == 0,
						"the chest gave him the 4 it still held, and no diamond more: he has "
								+ inventory.countItem(Items.DIAMOND) + ", the chest " + count(box, Items.DIAMOND));
				helper.assertTrue(inventory.countItem(Items.GOLD_INGOT) == 5 && count(box, Items.GOLD_INGOT) == 0,
						"and the gold out of its slot: " + inventory.countItem(Items.GOLD_INGOT));
				helper.assertTrue(count(container(level, barrel), Items.EMERALD) == 4 && inventory.countItem(Items.EMERALD) == 0,
						"the barrel is filled again from him: " + count(container(level, barrel), Items.EMERALD));
				helper.runAfterDelay(2, () -> {
					Ledger again = recording[0].cut();
					helper.assertTrue(nodes(again, id, FateKinds.BLOCK_USE).size() == 2
							&& nodes(again, id, FateKinds.ITEMS_USED).isEmpty(),
							"the next loop's record holds the two uses as they came due, and what fate took from him is not"
									+ " his own use: " + again.nodes());
					helper.succeed();
				});
			});
		});
	}

	private static boolean move(ListTag moves, int slot, int count, String item) {
		for (int index = 0; index < moves.size(); index++) {
			CompoundTag move = moves.getCompound(index);
			if (move.getInt("Slot") == slot && move.getInt("Count") == count
					&& move.getCompound("Item").getString("id").equals("minecraft:" + item)) {
				return true;
			}
		}
		return false;
	}

	// A cake he ate twice, a respawn anchor he charged and a composter he fed two pumpkin pies: each comes again at its
	// moment, forward only. Another bite was already gone this time, so the cake loses one more and feeds him once; the
	// glowstone and the pies are taken from him, and the pies are not eaten.
	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "consumables")
	public static void aCakeAnAnchorAndAComposterComeAgainForwardOnly(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos cake = scene.at(2, 2, 2);
		BlockPos anchor = scene.at(3, 2, 3);
		BlockPos composter = scene.at(3, 2, 1);
		level.setBlockAndUpdate(cake, Blocks.CAKE.defaultBlockState());
		level.setBlockAndUpdate(anchor, Blocks.RESPAWN_ANCHOR.defaultBlockState());
		level.setBlockAndUpdate(composter, Blocks.COMPOSTER.defaultBlockState());
		ServerPlayer first = survivor(scene, 2.5, 3.5);
		UUID id = first.getUUID();
		first.getInventory().setItem(0, new ItemStack(Items.GLOWSTONE, 3));
		first.getInventory().setItem(1, new ItemStack(Items.PUMPKIN_PIE, 2));
		first.getFoodData().setFoodLevel(10);
		WholeWorldSession session = scene.open("fate_block_consumables");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		String[] failure = new String[1];
		int[] at = new int[1];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "consumables", session));

		helper.runAfterDelay(3, () -> {
			first.getInventory().selected = 0;
			use(helper, first, cake);
			use(helper, first, anchor);
		});
		helper.runAfterDelay(4, () -> {
			first.getInventory().selected = 1;
			use(helper, first, composter);
			use(helper, first, cake);
		});
		helper.runAfterDelay(5, () -> {
			at[0] = recording[0].offset();
			use(helper, first, composter);
			helper.assertTrue(level.getBlockState(cake).getValue(CakeBlock.BITES) == 2
					&& level.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 1
					&& level.getBlockState(composter).getValue(ComposterBlock.LEVEL) == 2
					&& first.getFoodData().getFoodLevel() == 14 && first.getInventory().countItem(Items.GLOWSTONE) == 2
					&& first.getInventory().countItem(Items.PUMPKIN_PIE) == 0, "Fixture: the uses did not happen as the game makes them");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording[0].cut();
			CompoundTag eaten = useAt(helper, ledger, id, cake).payload();
			helper.assertTrue(eaten.getCompound("From").getCompound("Properties").getString("bites").equals("0")
					&& eaten.getCompound("To").getCompound("Properties").getString("bites").equals("2") && !eaten.contains("Took"),
					"two bites within the window are one use, from the whole cake to two bites: " + eaten);
			CompoundTag charged = useAt(helper, ledger, id, anchor).payload();
			helper.assertTrue(charged.getCompound("To").getCompound("Properties").getString("charges").equals("1")
					&& took(charged, "glowstone") == 1, "the anchor's charge and the glowstone it took: " + charged);
			CompoundTag composted = useAt(helper, ledger, id, composter).payload();
			helper.assertTrue(composted.getCompound("To").getCompound("Properties").getString("level").equals("2")
					&& took(composted, "pumpkin_pie") == 2, "the composter's level and the pies it took: " + composted);
			helper.assertTrue(nodes(ledger, id, FateKinds.ITEMS_USED).isEmpty(),
					"what a use took from his hand is its own cost, no item used up: " + nodes(ledger, id, FateKinds.ITEMS_USED));
			rewindAndApply(scene, session, ledger, fate, failure);
		});
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			ServerPlayer player = scene.online(id);
			helper.assertTrue(level.getBlockState(cake).getValue(CakeBlock.BITES) == 0
					&& level.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 0
					&& level.getBlockState(composter).getValue(ComposterBlock.LEVEL) == 0
					&& player.getFoodData().getFoodLevel() == 10 && player.getInventory().countItem(Items.PUMPKIN_PIE) == 2,
					"Fixture: the rewind put the blocks and him back");
			// this time somebody else ate a bite before the moment
			level.setBlockAndUpdate(cake, Blocks.CAKE.defaultBlockState().setValue(CakeBlock.BITES, 1));
			scene.when(() -> fate[0].offset() > at[0], 30, "the uses' moments", () -> {
				helper.assertTrue(level.getBlockState(cake).getValue(CakeBlock.BITES) == 2,
						"the cake is eaten up to the recorded bites, never grown back: " + level.getBlockState(cake));
				helper.assertTrue(player.getFoodData().getFoodLevel() == 12,
						"he is fed for the one bite the moment took, and the pies are not eaten: "
								+ player.getFoodData().getFoodLevel());
				helper.assertTrue(level.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 1
						&& player.getInventory().countItem(Items.GLOWSTONE) == 2,
						"the anchor is charged again and the glowstone taken: " + player.getInventory().countItem(Items.GLOWSTONE));
				helper.assertTrue(level.getBlockState(composter).getValue(ComposterBlock.LEVEL) == 2
						&& player.getInventory().countItem(Items.PUMPKIN_PIE) == 0,
						"the composter is filled again with the pies he had: " + level.getBlockState(composter));
				helper.succeed();
			});
		});
	}

	private static int took(CompoundTag payload, String item) {
		ListTag took = payload.getList("Took", Tag.TAG_COMPOUND);
		int found = 0;
		for (int index = 0; index < took.size(); index++) {
			if (took.getCompound(index).getCompound("Item").getString("id").equals("minecraft:" + item)) {
				found += took.getCompound(index).getInt("Count");
			}
		}
		return found;
	}
}
