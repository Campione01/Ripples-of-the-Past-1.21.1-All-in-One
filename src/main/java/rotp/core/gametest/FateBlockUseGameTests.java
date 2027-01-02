package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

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
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;

import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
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
			ListTag crafts = use.payload().getList("Crafts", Tag.TAG_COMPOUND);
			CompoundTag craft = crafts.isEmpty() ? new CompoundTag() : crafts.getCompound(0);
			helper.assertTrue(use.offset() == at[0] && craft.getCompound("AnvilFrom").getString("Name").equals("minecraft:anvil")
					&& craft.getCompound("AnvilTo").getString("Name").equals("minecraft:chipped_anvil")
					&& !use.payload().contains("Moves") && !use.payload().contains("Took"),
					"the use is the anvil's wear, at its moment: " + use);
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
			level.setBlockAndUpdate(anvil, level.getBlockState(anvil).setValue(AnvilBlock.FACING, Direction.NORTH));
			int expected = 120 + made[0].getDamageValue() - 100;
			scene.when(() -> fate[0].offset() > at[0], 30, "the anvil's moment", () -> {
				BlockState now = level.getBlockState(anvil);
				helper.assertTrue(now.is(Blocks.CHIPPED_ANVIL) && now.getValue(AnvilBlock.FACING) == Direction.NORTH,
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

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "fated_deposit")
	public static void aZeroAfterFatePutsFourBackInTheChestLosesNone(GameTestHelper helper) {
		zeroAfterTransfer(helper, true);
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "fated_withdrawal")
	public static void aZeroAfterFateTakesFourFromTheChestDoesNotDoubleThem(GameTestHelper helper) {
		zeroAfterTransfer(helper, false);
	}

	private static void zeroAfterTransfer(GameTestHelper helper, boolean deposit) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		ServerPlayer holder = survivor(scene, 2.5, 3.5);
		UUID id = holder.getUUID();
		Container source = deposit ? holder.getInventory() : container(scene.level, chest);
		source.setItem(0, new ItemStack(Items.EMERALD, 4));
		WholeWorldSession early = scene.open("before_fated_trade");
		LedgerRecording[] recording = new LedgerRecording[1];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "trade", early));
		helper.runAfterDelay(3, () -> use(helper, holder, chest));
		helper.runAfterDelay(4, () -> {
			helper.assertTrue(holder.containerMenu instanceof ChestMenu, "the chest must open");
			holder.containerMenu.clicked(deposit ? 54 : 0, 0, ClickType.QUICK_MOVE, holder);
			holder.closeContainer();
			emeralds(scene, id, chest, deposit, "after the click");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording[0].cut();
			FateNode use = useAt(helper, ledger, id, chest);
			helper.assertTrue(move(use.payload().getList("Moves", Tag.TAG_COMPOUND), 0, deposit ? 4 : -4, "emerald"),
					"the ledger must contain the four emeralds");
			WholeWorldSession square = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_fated_trade"), id,
					new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(chest), 1)).surviveRewinds());
			LedgerSession[] fate = new LedgerSession[1];
			String[] failure = new String[1];
			rewindAndApply(scene, early, ledger, fate, failure);
			helper.runAfterDelay(1, () -> {
				helper.assertTrue(failure[0] == null && fate[0] != null, "the earlier rewind failed: " + failure[0]);
				emeralds(scene, id, chest, !deposit, "before fate");
				scene.when(() -> fate[0].offset() > use.offset(), 25, "the fated transfer", () -> {
					emeralds(scene, id, chest, deposit, "after fate");
					ServerPlayer staying = scene.online(id);
					scene.rewind(square, RewindRequest.by(id).leaving(id).withoutWhatOthersGot());
					helper.runAfterDelay(1, () -> {
						scene.rewound();
						helper.assertTrue(staying == scene.online(id), "the holder must stay through the zero");
						emeralds(scene, id, chest, deposit, "after the zero");
						helper.succeed();
					});
				});
			});
		});
	}

	private static void emeralds(WorldHistoryScene scene, UUID id, BlockPos chest, boolean inside, String when) {
		int stored = count(container(scene.level, chest), Items.EMERALD);
		int held = scene.online(id).getInventory().countItem(Items.EMERALD);
		int loose = onTheGround(scene, Items.EMERALD);
		scene.helper.assertTrue(stored == (inside ? 4 : 0) && held == (inside ? 0 : 4) && loose == 0,
				when + ": chest " + stored + ", holder " + held + ", ground " + loose);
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

	@GameTest(template = "empty", timeoutTicks = 55, batch = BATCH + "same_tick_enchant")
	public static void enchantingUsesTheInputSwappedInThatTick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos table = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.giveExperienceLevels(30);
		LedgerRecording recording = record(scene, "same_tick_enchant", null);
		helper.runAfterDelay(3, () -> {
			use(helper, player, table);
			player.containerMenu.getSlot(0).set(new ItemStack(Items.BOOK));
			player.containerMenu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 3));
		});
		helper.runAfterDelay(5, () -> {
			player.containerMenu.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
			helper.assertTrue(player.containerMenu.clickMenuButton(player, 0)
					&& player.containerMenu.getSlot(0).getItem().isEnchanted(), "Fixture: the sword was not enchanted");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			CompoundTag craft = useAt(helper, ledger, player.getUUID(), table).payload()
					.getList("Crafts", Tag.TAG_COMPOUND).getCompound(0);
			helper.assertTrue(craft.getCompound("Input").getString("id").equals("minecraft:iron_sword"),
					"Enchanting recorded the previous input instead of the sword: " + craft);
			helper.assertTrue(nodes(ledger, player.getUUID(), FateKinds.EXPERIENCE_SPENT).isEmpty(),
					"Enchanting charged standalone levels");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 55, batch = BATCH + "same_tick_rename")
	public static void shiftClickRecordsTheAnvilOfferFromThatTick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos pos = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.giveExperienceLevels(30);
		LedgerRecording recording = record(scene, "same_tick_rename", null);
		helper.runAfterDelay(3, () -> {
			use(helper, player, pos);
			AnvilMenu anvil = (AnvilMenu) player.containerMenu;
			anvil.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
			anvil.setItemName("Alpha");
		});
		helper.runAfterDelay(5, () -> {
			AnvilMenu anvil = (AnvilMenu) player.containerMenu;
			anvil.setItemName("Beta");
			anvil.clicked(AnvilMenu.RESULT_SLOT, 0, ClickType.QUICK_MOVE, player);
			helper.assertTrue(player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.IRON_SWORD)
					&& stack.getHoverName().getString().equals("Beta")), "Fixture: shift-click did not take Beta");
		});
		helper.runAfterDelay(7, () -> {
			FateNode use = useAt(helper, recording.cut(), player.getUUID(), pos);
			CompoundTag craft = use.payload().getList("Crafts", Tag.TAG_COMPOUND).getCompound(0);
			ItemStack result = ItemStack.parseOptional(player.registryAccess(), craft.getCompound("Result"));
			helper.assertTrue(result.getHoverName().getString().equals("Beta"), "Anvil recorded a stale offer: " + result.getHoverName().getString());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "separate_anvil_wear")
	public static void anvilWearRequiresTheInputOfTheCraftThatWoreIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos pos = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.giveExperienceLevels(30);
		Consumer<AnvilRepairEvent> wearSwordOnly = event -> {
			if (event.getEntity() == player) {
				event.setBreakChance(event.getLeft().is(Items.IRON_SWORD) ? 1.0F : 0.0F);
			}
		};
		NeoForge.EVENT_BUS.addListener(wearSwordOnly);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(wearSwordOnly));
		LedgerRecording recording = record(scene, "separate_anvil_wear", null);
		helper.runAfterDelay(3, () -> use(helper, player, pos));
		helper.runAfterDelay(4, () -> prepareRename(player, Items.IRON_SWORD, "Sword"));
		helper.runAfterDelay(5, () -> {
			takeRename(player);
			helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.CHIPPED_ANVIL), "Fixture: the first rename did not wear the anvil");
		});
		helper.runAfterDelay(6, () -> prepareRename(player, Items.IRON_AXE, "Axe"));
		helper.runAfterDelay(7, () -> {
			takeRename(player);
			player.closeContainer();
			helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.CHIPPED_ANVIL)
					&& player.getInventory().countItem(Items.IRON_AXE) == 1, "Fixture: the second rename failed or wore the anvil");
		});
		helper.runAfterDelay(9, () -> {
			Ledger ledger = recording.cut();
			recording.close();
			scene.level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
			player.getInventory().clearContent();
			player.getInventory().setItem(0, new ItemStack(Items.IRON_AXE));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 30, "both anvil results", () -> {
				helper.assertTrue(player.getInventory().getItem(0).getHoverName().getString().equals("Axe"),
						"The available anvil input was not renamed");
				helper.assertTrue(scene.level.getBlockState(pos).is(Blocks.ANVIL), "Anvil wore for its missing input");
				helper.succeed();
			});
		});
	}

	private static void prepareRename(ServerPlayer player, Item item, String name) {
		AnvilMenu anvil = (AnvilMenu) player.containerMenu;
		anvil.getSlot(0).set(new ItemStack(item));
		anvil.setItemName(name);
	}

	private static void takeRename(ServerPlayer player) {
		player.containerMenu.clicked(AnvilMenu.RESULT_SLOT, 0, ClickType.QUICK_MOVE, player);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "opposite_chest_moves")
	public static void twoPlayersOppositeTransfersAreRecordedInTheSameTick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Container container = container(scene.level, chest);
		container.setItem(0, new ItemStack(Items.DIAMOND, 10));
		ServerPlayer withdrawing = survivor(scene, 2.5, 3.5);
		ServerPlayer depositing = survivor(scene, 3.5, 2.5);
		depositing.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
		LedgerRecording recording = record(scene, "opposite_chest_moves", null);
		helper.runAfterDelay(3, () -> {
			use(helper, withdrawing, chest);
			use(helper, depositing, chest);
		});
		helper.runAfterDelay(5, () -> {
			clickMenuPacket(withdrawing, 0);
			clickMenuPacket(depositing, 54);
			helper.assertTrue(container.getItem(0).getCount() == 10
					&& withdrawing.getInventory().countItem(Items.DIAMOND) == 10
					&& depositing.getInventory().countItem(Items.DIAMOND) == 0, "Fixture: the chest transfers did not cancel");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			helper.assertTrue(nodes(ledger, withdrawing.getUUID(), FateKinds.BLOCK_USE).size() == 1
					&& nodes(ledger, depositing.getUUID(), FateKinds.BLOCK_USE).size() == 1,
					"Opposite same-tick transfers were lost: " + ledger.nodes());
			ListTag out = useAt(helper, ledger, withdrawing.getUUID(), chest).payload().getList("Moves", Tag.TAG_COMPOUND);
			ListTag in = useAt(helper, ledger, depositing.getUUID(), chest).payload().getList("Moves", Tag.TAG_COMPOUND);
			helper.assertTrue(out.size() == 1 && move(out, 0, -10, "diamond") && in.size() == 1 && move(in, 0, 10, "diamond"),
					"Each chest transfer retains its direction, slot and count");
			recording.close();
			withdrawing.closeContainer();
			depositing.closeContainer();
			withdrawing.getInventory().clearContent();
			depositing.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "both chest transfers", () -> {
				helper.assertTrue(container.getItem(0).getCount() == 10
						&& withdrawing.getInventory().countItem(Items.DIAMOND) == 10
						&& depositing.getInventory().countItem(Items.DIAMOND) == 0,
						"Both chest transfers replay without creating or losing diamonds");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "same_tick_hopper")
	public static void aHopperDrainDoesNotEraseTheDepositMadeInTheSameTick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = scene.at(2, 3, 2);
		BlockPos hopperPos = chest.below();
		scene.level.setBlockAndUpdate(hopperPos, Blocks.HOPPER.defaultBlockState());
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		Container chestItems = container(scene.level, chest);
		HopperBlockEntity hopper = (HopperBlockEntity) scene.level.getBlockEntity(hopperPos);
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
		LedgerRecording recording = record(scene, "same_tick_hopper", null);
		helper.runAfterDelay(3, () -> use(helper, player, chest));
		helper.runAfterDelay(5, () -> {
			clickMenuPacket(player, 54);
			helper.assertTrue(chestItems.getItem(0).is(Items.DIAMOND), "Fixture: the chest did not receive the diamond");
			hopper.setCooldown(0);
			HopperBlockEntity.pushItemsTick(scene.level, hopperPos, scene.level.getBlockState(hopperPos), hopper);
			player.closeContainer();
			helper.assertTrue(chestItems.isEmpty() && count(hopper, Items.DIAMOND) == 1
					&& player.getInventory().countItem(Items.DIAMOND) == 0, "Fixture: the hopper did not drain the chest in the click tick");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			List<FateNode> uses = nodes(ledger, player.getUUID(), FateKinds.BLOCK_USE);
			helper.assertTrue(uses.size() == 1 && move(uses.getFirst().payload().getList("Moves", Tag.TAG_COMPOUND), 0, 1, "diamond"),
					"The hopper hid the same-tick diamond deposit: " + ledger.nodes());
			helper.assertTrue(nodes(ledger, player.getUUID(), FateKinds.ITEMS_USED).isEmpty(),
					"The same deposit was recorded as an item spent when the screen closed");
			recording.close();
			hopper.clearContent();
			hopper.setCooldown(40);
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the replayed chest deposit", () -> {
				helper.assertTrue(chestItems.getItem(0).is(Items.DIAMOND) && hopper.isEmpty()
						&& player.getInventory().countItem(Items.DIAMOND) == 0,
						"The original deposit comes due once and the hopper's later transfer stays rewound");
				helper.succeed();
			});
		});
	}

	private static void clickMenuPacket(ServerPlayer player, int slot) {
		var menu = player.containerMenu;
		player.connection.handleContainerClick(new net.minecraft.network.protocol.game.ServerboundContainerClickPacket(
				menu.containerId, menu.getStateId(), slot, 0, ClickType.QUICK_MOVE, ItemStack.EMPTY,
				new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>()));
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "owned_stacks")
	public static void blockUsesTakeOwnedItemsFromCursorAndCraftingGrid(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.containerMenu.setCarried(new ItemStack(Items.DIAMOND));
		player.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.DIAMOND));
		LedgerSession fate = applyDeposit(scene, player, chest, "chest", Items.DIAMOND, 2);
		scene.when(() -> !fate.running(), 25, "the chest deposit", () -> {
			helper.assertTrue(count(container(scene.level, chest), Items.DIAMOND) == 2
					&& player.containerMenu.getCarried().isEmpty() && player.inventoryMenu.getCraftSlots().isEmpty(),
					"Replay ignored diamonds the player owns on the cursor and crafting grid");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 50, batch = BATCH + "bookshelf_stack")
	public static void bookshelfAcceptsOneBookFromAnOwnedStack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos shelf = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getInventory().setItem(0, new ItemStack(Items.BOOK, 16));
		LedgerSession fate = applyDeposit(scene, player, shelf, "chiseled_bookshelf", Items.BOOK, 1);
		scene.when(() -> !fate.running(), 25, "the bookshelf deposit", () -> {
			helper.assertTrue(container(scene.level, shelf).getItem(0).is(Items.BOOK)
					&& player.getInventory().countItem(Items.BOOK) == 15, "The bookshelf rejected a book from a larger stack");
			helper.succeed();
		});
	}

	private static LedgerSession applyDeposit(WorldHistoryScene scene, ServerPlayer player, BlockPos pos,
			String block, Item item, int count) {
		CompoundTag use = new CompoundTag();
		use.putString("Dimension", scene.level.dimension().location().toString());
		use.putInt("X", pos.getX());
		use.putInt("Y", pos.getY());
		use.putInt("Z", pos.getZ());
		use.putString("Block", "minecraft:" + block);
		CompoundTag move = new CompoundTag();
		move.putInt("Slot", 0);
		move.putInt("Count", count);
		move.put("Item", new ItemStack(item).save(player.registryAccess()));
		ListTag moves = new ListTag();
		moves.add(move);
		use.put("Moves", moves);
		return apply(scene, Ledger.builder(JojoMod.resLoc("gametest_fate_deposit"))
				.node(FateKinds.BLOCK_USE, player.getUUID(), 2, use, null).build(), ApplyRequest.plain());
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "jukebox_ejection")
	public static void jukeboxEjectionIsRecordedBeforePickup(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos jukebox = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(jukebox, Blocks.JUKEBOX.defaultBlockState());
		container(scene.level, jukebox).setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		LedgerRecording recording = record(scene, "jukebox_ejection", null);
		helper.runAfterDelay(3, () -> {
			use(helper, player, jukebox);
			helper.assertTrue(container(scene.level, jukebox).isEmpty() && onTheGround(scene, Items.MUSIC_DISC_CAT) == 1
					&& player.getInventory().countItem(Items.MUSIC_DISC_CAT) == 0, "Fixture: the record did not eject before pickup");
		});
		helper.runAfterDelay(5, () -> {
			FateNode use = useAt(helper, recording.cut(), player.getUUID(), jukebox);
			recording.close();
			for (ItemEntity entity : scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(jukebox).inflate(2))) {
				if (entity.getItem().is(Items.MUSIC_DISC_CAT)) {
					entity.discard();
				}
			}
			container(scene.level, jukebox).setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
			LedgerSession fate = apply(scene, Ledger.builder(JojoMod.resLoc("gametest_fate_jukebox"))
					.node(FateKinds.BLOCK_USE, player.getUUID(), 2, use.payload(), null).build(), ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the record ejection", () -> {
				helper.assertTrue(container(scene.level, jukebox).isEmpty() && onTheGround(scene, Items.MUSIC_DISC_CAT) == 1
						&& player.getInventory().countItem(Items.MUSIC_DISC_CAT) == 0, "Replay did not eject the record as a world item");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 65, batch = BATCH + "container_replacement")
	public static void unlikeContainersAtOnePlaceKeepSeparateUses(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos pos = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
		player.getInventory().setItem(1, new ItemStack(Items.GOLD_INGOT));
		LedgerRecording recording = record(scene, "container_replacement", null);
		helper.runAfterDelay(3, () -> use(helper, player, pos));
		helper.runAfterDelay(4, () -> {
			clickMenuPacket(player, 54);
			player.closeContainer();
			helper.assertTrue(container(scene.level, pos).getItem(0).is(Items.DIAMOND), "Fixture: no barrel deposit");
		});
		helper.runAfterDelay(6, () -> {
			scene.level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
			use(helper, player, pos);
		});
		helper.runAfterDelay(7, () -> {
			clickMenuPacket(player, 55);
			player.closeContainer();
			helper.assertTrue(container(scene.level, pos).getItem(0).is(Items.GOLD_INGOT), "Fixture: no chest deposit");
		});
		helper.runAfterDelay(9, () -> {
			Ledger ledger = recording.cut();
			List<FateNode> uses = nodes(ledger, player.getUUID(), FateKinds.BLOCK_USE);
			helper.assertTrue(uses.size() == 2 && uses.get(0).payload().getString("Block").equals("minecraft:barrel")
					&& uses.get(1).payload().getString("Block").equals("minecraft:chest"),
					"The barrel and its replacement shared a fate node: " + uses);
			recording.close();
			Container chest = container(scene.level, pos);
			chest.clearContent();
			player.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
			player.getInventory().setItem(1, new ItemStack(Items.GOLD_INGOT));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "both container uses", () -> {
				helper.assertTrue(fate.summary().voided() == 1 && fate.summary().applied() == 1
						&& count(chest, Items.DIAMOND) == 0 && count(chest, Items.GOLD_INGOT) == 1
						&& player.getInventory().countItem(Items.DIAMOND) == 1 && player.getInventory().countItem(Items.GOLD_INGOT) == 0,
						"The barrel deposit reached the chest or the chest deposit was lost: " + fate.summary());
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "composter_reset")
	public static void composterEmptyingKeepsItsBoneMealWhenRefilled(GameTestHelper helper) {
		composterEmptyingKeepsItsBoneMeal(helper, false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "composter_same_tick")
	public static void composterEmptyingKeepsItsBoneMealWhenRefilledInTheSameTick(GameTestHelper helper) {
		composterEmptyingKeepsItsBoneMeal(helper, true);
	}

	private static void composterEmptyingKeepsItsBoneMeal(GameTestHelper helper, boolean sameTick) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos pos = scene.at(2, 2, 2);
		BlockState full = Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8);
		scene.level.setBlockAndUpdate(pos, full);
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getInventory().setItem(1, new ItemStack(Items.PUMPKIN_PIE));
		LedgerRecording recording = record(scene, "composter_reset", null);
		Runnable refill = () -> {
			player.getInventory().selected = 1;
			use(helper, player, pos);
			helper.assertTrue(onTheGround(scene, Items.BONE_MEAL) == 1 && scene.level.getBlockState(pos).getValue(ComposterBlock.LEVEL) == 1,
					"Fixture: the original use did not empty and refill the composter");
		};
		helper.runAfterDelay(3, () -> {
			use(helper, player, pos);
			if (sameTick) {
				refill.run();
			}
		});
		if (!sameTick) {
			helper.runAfterDelay(5, refill);
		}
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			recording.close();
			for (ItemEntity entity : scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2))) {
				if (entity.getItem().is(Items.BONE_MEAL)) {
					entity.discard();
				}
			}
			scene.level.setBlockAndUpdate(pos, full);
			player.getInventory().setItem(1, new ItemStack(Items.PUMPKIN_PIE));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the emptying and refill", () -> {
				helper.assertTrue(scene.level.getBlockState(pos).getValue(ComposterBlock.LEVEL) == 1
						&& onTheGround(scene, Items.BONE_MEAL) == 1 && player.getInventory().countItem(Items.PUMPKIN_PIE) == 0,
						"The coalesced composter use lost the bone meal or the refill");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cake_break")
	public static void breakingCakeAfterABiteDoesNotRecordExtraBites(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos cake = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(cake, Blocks.CAKE.defaultBlockState());
		ServerPlayer eater = survivor(scene, 2.5, 3.5);
		ServerPlayer breaker = survivor(scene, 3.5, 2.5);
		eater.getFoodData().setFoodLevel(6);
		LedgerRecording recording = record(scene, "cake_break", null);
		helper.runAfterDelay(3, () -> {
			use(helper, eater, cake);
			helper.assertTrue(scene.level.getBlockState(cake).getValue(CakeBlock.BITES) == 1
					&& breaker.gameMode.destroyBlock(cake), "Fixture: a bite followed by a break did not happen");
		});
		helper.runAfterDelay(5, () -> {
			Ledger ledger = recording.cut();
			recording.close();
			scene.level.setBlockAndUpdate(cake, Blocks.CAKE.defaultBlockState());
			eater.getFoodData().setFoodLevel(6);
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the cake bite", () -> {
				BlockState state = scene.level.getBlockState(cake);
				helper.assertTrue(state.is(Blocks.CAKE) && state.getValue(CakeBlock.BITES) == 1
						&& eater.getFoodData().getFoodLevel() == 8, "A terrain break replayed as extra cake bites: " + state);
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "candle_cake_merge")
	public static void aCandlePlacedAndBittenInNearbyTicksReturns(GameTestHelper helper) {
		candleCakeReturns(helper, false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "candle_cake_same_tick")
	public static void aCandlePlacedAndBittenInTheSameTickReturns(GameTestHelper helper) {
		candleCakeReturns(helper, true);
	}

	private static void candleCakeReturns(GameTestHelper helper, boolean sameTick) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos cake = scene.at(2, 2, 2);
		BlockState whole = Blocks.CAKE.defaultBlockState();
		scene.level.setBlockAndUpdate(cake, whole);
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getFoodData().setFoodLevel(6);
		player.getInventory().setItem(0, new ItemStack(Items.RED_CANDLE));
		LedgerRecording recording = record(scene, "candle_cake", null);
		Runnable bite = () -> {
			use(helper, player, cake);
			helper.assertTrue(scene.level.getBlockState(cake).getValue(CakeBlock.BITES) == 1
					&& onTheGround(scene, Items.RED_CANDLE) == 1, "Fixture: biting the candle cake did not drop its candle");
		};
		helper.runAfterDelay(3, () -> {
			use(helper, player, cake);
			helper.assertTrue(scene.level.getBlockState(cake).is(Blocks.RED_CANDLE_CAKE)
					&& player.getMainHandItem().isEmpty(), "Fixture: the candle was not placed");
			if (sameTick) {
				bite.run();
			}
		});
		if (!sameTick) {
			helper.runAfterDelay(5, bite);
		}
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			useAt(helper, ledger, player.getUUID(), cake);
			recording.close();
			discardGroundItem(scene, cake, Items.RED_CANDLE);
			scene.level.setBlockAndUpdate(cake, whole);
			player.getFoodData().setFoodLevel(6);
			player.getInventory().setItem(0, new ItemStack(Items.RED_CANDLE));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the candle and cake use", () -> {
				helper.assertTrue(scene.level.getBlockState(cake).is(Blocks.CAKE)
						&& scene.level.getBlockState(cake).getValue(CakeBlock.BITES) == 1
						&& player.getFoodData().getFoodLevel() == 8, "Fate did not replay exactly one bite");
				helper.assertTrue(player.getInventory().countItem(Items.RED_CANDLE) == 0
						&& onTheGround(scene, Items.RED_CANDLE) == 1, "Fate lost the candle on the cake");
				discardGroundItem(scene, cake, Items.RED_CANDLE);
				scene.level.setBlockAndUpdate(cake, sameTick ? whole : whole.setValue(CakeBlock.BITES, 1));
				player.getFoodData().setFoodLevel(6);
				player.getInventory().setItem(0, sameTick ? ItemStack.EMPTY : new ItemStack(Items.RED_CANDLE));
				LedgerSession skipped = apply(scene, ledger, ApplyRequest.plain());
				scene.when(() -> !skipped.running(), 25, "the skipped candle placement", () -> {
					helper.assertTrue(scene.level.getBlockState(cake).is(Blocks.CAKE)
							&& scene.level.getBlockState(cake).getValue(CakeBlock.BITES) == 1
							&& player.getFoodData().getFoodLevel() == (sameTick ? 8 : 6),
							"Skipping the candle placement changed which bite was due");
					helper.assertTrue(onTheGround(scene, Items.RED_CANDLE) == 0
							&& player.getInventory().countItem(Items.RED_CANDLE) == (sameTick ? 0 : 1),
							"A skipped candle placement made or took a candle");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "modded_anvil_offer")
	public static void shiftClickRecordsAnAnvilOfferOverriddenWithoutBroadcast(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos pos = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.giveExperienceLevels(30);
		Consumer<AnvilUpdateEvent> override = event -> {
			if (event.getPlayer() == player && "Beta".equals(event.getName())) {
				ItemStack output = event.getLeft().copy();
				output.set(DataComponents.CUSTOM_NAME, Component.literal("Beta from mod"));
				event.setOutput(output);
				event.setCost(3);
			}
		};
		NeoForge.EVENT_BUS.addListener(override);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(override));
		LedgerRecording recording = record(scene, "modded_anvil_offer", null);
		helper.runAfterDelay(3, () -> {
			use(helper, player, pos);
			prepareRename(player, Items.IRON_SWORD, "Alpha");
		});
		helper.runAfterDelay(5, () -> {
			((AnvilMenu) player.containerMenu).setItemName("Beta");
			takeRename(player);
			helper.assertTrue(player.getInventory().items.stream().anyMatch(stack -> stack.is(Items.IRON_SWORD)
					&& stack.getHoverName().getString().equals("Beta from mod")), "Fixture: the modded offer was not taken");
		});
		helper.runAfterDelay(7, () -> {
			CompoundTag use = useAt(helper, recording.cut(), player.getUUID(), pos).payload();
			CompoundTag craft = use.getList("Crafts", Tag.TAG_COMPOUND).getCompound(0);
			ItemStack result = ItemStack.parseOptional(player.registryAccess(), craft.getCompound("Result"));
			helper.assertTrue(result.getHoverName().getString().equals("Beta from mod") && craft.getInt("Levels") == 3,
					"Fate recorded a stale modded anvil offer: " + result.getHoverName().getString());
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 45, batch = BATCH + "click_lookup_failure")
	public static void aFateLookupFailureDoesNotPreventTheMenuClick(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		boolean[] failLookup = { false };
		ServerPlayer player = new ServerPlayer(scene.server, scene.level,
				new GameProfile(UUID.randomUUID(), "test-fate-lookup"), ClientInformation.createDefault()) {
			@Override
			public UUID getUUID() {
				if (failLookup[0]) {
					failLookup[0] = false;
					throw new IllegalStateException("GameTest: fate player lookup failed");
				}
				return super.getUUID();
			}

			@Override
			public boolean isCreative() {
				return false;
			}
		};
		record(scene, "click_lookup_failure", null);
		int hotbarSlot = 36;
		player.containerMenu.getSlot(hotbarSlot).set(new ItemStack(Items.DIAMOND));
		failLookup[0] = true;
		try {
			player.containerMenu.clicked(hotbarSlot, 0, ClickType.PICKUP, player);
		}
		catch (ReportedException exception) {
			helper.fail("Fate prevented the original menu click after its lookup failed");
		}
		helper.assertTrue(!failLookup[0] && player.containerMenu.getCarried().is(Items.DIAMOND),
				"The original menu click must still move the diamond to the cursor");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "jukebox_insert_eject")
	public static void aJukeboxDepositAndEjectionReplayInOrder(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos jukebox = scene.at(2, 2, 2);
		scene.level.setBlockAndUpdate(jukebox, Blocks.JUKEBOX.defaultBlockState());
		ServerPlayer player = survivor(scene, 2.5, 3.5);
		player.getInventory().setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
		LedgerRecording recording = record(scene, "jukebox_insert_eject", null);
		helper.runAfterDelay(3, () -> {
			use(helper, player, jukebox);
			helper.assertTrue(container(scene.level, jukebox).getItem(0).is(Items.MUSIC_DISC_CAT)
					&& player.getMainHandItem().isEmpty(), "Fixture: the disc did not enter the jukebox");
		});
		helper.runAfterDelay(5, () -> {
			use(helper, player, jukebox);
			helper.assertTrue(container(scene.level, jukebox).isEmpty() && onTheGround(scene, Items.MUSIC_DISC_CAT) == 1,
					"Fixture: the disc did not leave the jukebox");
		});
		helper.runAfterDelay(7, () -> {
			Ledger ledger = recording.cut();
			helper.assertTrue(nodes(ledger, player.getUUID(), FateKinds.BLOCK_USE).size() == 1,
					"The coalesced disc insertion and ejection cancelled each other");
			recording.close();
			discardGroundItem(scene, jukebox, Items.MUSIC_DISC_CAT);
			player.getInventory().setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 25, "the jukebox uses", () -> {
				helper.assertTrue(container(scene.level, jukebox).isEmpty()
						&& player.getInventory().countItem(Items.MUSIC_DISC_CAT) == 0
						&& onTheGround(scene, Items.MUSIC_DISC_CAT) == 1, "Fate did not insert and eject the same disc in order");
				helper.succeed();
			});
		});
	}

	private static void discardGroundItem(WorldHistoryScene scene, BlockPos pos, Item item) {
		for (ItemEntity entity : scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2))) {
			if (entity.getItem().is(item)) {
				entity.discard();
			}
		}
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
