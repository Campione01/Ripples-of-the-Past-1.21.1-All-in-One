package rotp.core.gametest;

import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WorldHistory;
import rotp.core.core.JojoMod;

/** A mod chest with its own type and no item capability. The hopper has to use the container itself. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HopperContainerHistoryGameTests {
	private static CrateBlock crate;
	private static BlockEntityType<Crate> type;

	private HopperContainerHistoryGameTests() {}

	@SubscribeEvent
	public static void register(RegisterEvent event) {
		if (!Boolean.getBoolean("neoforge.gameTestServer")
				|| !JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) return;
		var id = JojoMod.resLoc("gametest_hopper_crate");
		event.register(Registries.BLOCK, blocks -> blocks.register(id, crate = new CrateBlock()));
		event.register(Registries.BLOCK_ENTITY_TYPE, types ->
				types.register(id, type = BlockEntityType.Builder.of(Crate::new, crate).build(null)));
	}

	private static final class CrateBlock extends ChestBlock {
		CrateBlock() {
			super(BlockBehaviour.Properties.of(), () -> type);
		}

		@Override
		public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
			return new Crate(pos, state);
		}
	}

	private static final class Crate extends ChestBlockEntity {
		Crate(BlockPos pos, BlockState state) {
			super(HopperContainerHistoryGameTests.type, pos, state);
		}
	}

	@GameTest(template = "empty", batch = "history_hopper_push_crate", timeoutTicks = 60)
	public static void theHolderTakesWhatTheHopperPushedIntoAnEmptySlot(GameTestHelper helper) {
		move(helper, false);
	}

	@GameTest(template = "empty", batch = "history_hopper_pull_crate", timeoutTicks = 60)
	public static void theHolderTakesWhatTheHopperDrewOntoItsStack(GameTestHelper helper) {
		move(helper, true);
	}

	@GameTest(template = "empty", batch = "history_hopper_composter", timeoutTicks = 130)
	public static void theHolderKeepsBothBatchesWithoutRestoringTheFirst(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer holder = scene.player(2.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
		BlockPos bin = scene.at(2, 3, 2);
		scene.level.setBlockAndUpdate(bin, Blocks.COMPOSTER.defaultBlockState().setValue(ComposterBlock.LEVEL, 8));
		scene.level.setBlockAndUpdate(bin.above(), Blocks.HOPPER.defaultBlockState());
		scene.level.setBlockAndUpdate(bin.below(), Blocks.HOPPER.defaultBlockState());
		var input = (HopperBlockEntity) at(scene, bin.above());
		var output = (HopperBlockEntity) at(scene, bin.below());
		input.setItem(0, new ItemStack(Items.PUMPKIN_PIE, 7));
		input.setCooldown(10);
		output.setCooldown(3);
		var pies = new Transfer(bin.above(), bin, new ItemStack(Items.PUMPKIN_PIE));
		var meal = new Transfer(bin, bin.below(), new ItemStack(Items.BONE_MEAL));
		scene.afterTest(WorldHistory.watchItems(scene.server, pies)::close);
		scene.afterTest(WorldHistory.watchItems(scene.server, meal)::close);
		var mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_composter"), holder.getUUID(),
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(bin), 1)).surviveRewinds());
		scene.when(() -> output.countItem(Items.BONE_MEAL) == 2, 110, "two batches of bone meal", () -> {
			helper.assertTrue(input.isEmpty() && scene.level.getBlockState(bin).getValue(ComposterBlock.LEVEL) == 0,
					"The seven pies must have made the second batch");
			helper.runAfterDelay(1, () -> {
				open(holder, scene, bin.below());
				holder.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, holder);
				holder.closeContainer();
				helper.assertValueEqual(holder.getInventory().countItem(Items.BONE_MEAL), 2, "bone meal taken");
				scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
				helper.runAfterDelay(1, () -> {
					scene.rewound();
					helper.assertValueEqual(scene.level.getBlockState(bin).getValue(ComposterBlock.LEVEL), 0,
							"composter after keeping both batches, transfers in " + pies.moved + ", out " + meal.moved);
					helper.assertTrue(at(scene, bin.above()).isEmpty() && at(scene, bin.below()).isEmpty()
							&& holder.getInventory().countItem(Items.BONE_MEAL) == 2 && holder.getInventory().countItem(Items.PUMPKIN_PIE) == 0
							&& holder.containerMenu.getCarried().isEmpty() && scene.itemsAround() == 0, "Only the two kept bone meal may remain");
					helper.assertValueEqual(pies.moved, 7L, "pies composted");
					helper.assertValueEqual(meal.moved, 2L, "bone meal extracted");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", batch = "history_hopper_double_crate", timeoutTicks = 60)
	public static void aPullFromTheSecondHalfDoesNotPayForWhatTheHolderTookElsewhere(GameTestHelper helper) {
		var scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer holder = scene.player(2.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
		BlockPos first = scene.at(2, 3, 2);
		BlockPos second = first.west();
		BlockPos barrel = scene.at(3, 2, 3);
		var north = crate.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
		scene.level.setBlockAndUpdate(first, north);
		scene.level.setBlockAndUpdate(second, north.setValue(ChestBlock.TYPE, ChestType.LEFT));
		scene.level.setBlockAndUpdate(barrel, Blocks.BARREL.defaultBlockState());
		scene.level.setBlockAndUpdate(first.below(), Blocks.HOPPER.defaultBlockState());
		var hopper = (HopperBlockEntity) at(scene, first.below());
		hopper.setCooldown(40);
		at(scene, second).setItem(4, new ItemStack(Items.DIAMOND));
		at(scene, barrel).setItem(2, new ItemStack(Items.DIAMOND));
		helper.assertTrue(scene.level.getCapability(Capabilities.ItemHandler.BLOCK, first, Direction.DOWN) == null,
				"The double crate must have no item handler");
		var transfer = new Transfer(second, first.below(), new ItemStack(Items.DIAMOND));
		scene.afterTest(WorldHistory.watchItems(scene.server, transfer)::close);
		var mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_double_crate"), holder.getUUID(),
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(first), 1)).surviveRewinds());
		helper.runAfterDelay(1, () -> {
			// In one tick the player looks in the back half, takes from the barrel and the hopper takes from the crate.
			open(holder, scene, second);
			holder.closeContainer();
			open(holder, scene, barrel);
			holder.containerMenu.clicked(2, 0, ClickType.QUICK_MOVE, holder);
			holder.closeContainer();
			helper.assertTrue(HopperBlockEntity.suckInItems(scene.level, hopper) && at(scene, second).isEmpty()
					&& hopper.countItem(Items.DIAMOND) == 1 && holder.getInventory().countItem(Items.DIAMOND) == 1
					&& at(scene, barrel).isEmpty(), "The hopper and the holder must each get one diamond");
			scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
			helper.runAfterDelay(1, () -> {
				scene.rewound();
				helper.assertTrue(at(scene, second).getItem(4).is(Items.DIAMOND) && at(scene, second).countItem(Items.DIAMOND) == 1
						&& at(scene, first).isEmpty() && at(scene, barrel).isEmpty() && at(scene, first.below()).isEmpty()
						&& holder.getInventory().countItem(Items.DIAMOND) == 1 && scene.itemsAround() == 0,
						"After rewind, back slot " + at(scene, second).getItem(4) + ", barrel " + at(scene, barrel).getItem(2)
								+ ", pulls from the back " + transfer.moved);
				helper.assertValueEqual(transfer.moved, 1L, "pulls from the back half");
				helper.succeed();
			});
		});
	}

	private static void open(ServerPlayer holder, WorldHistoryScene scene, BlockPos pos) {
		holder.gameMode.useItemOn(holder, scene.level, holder.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
		scene.helper.assertTrue(holder.containerMenu != holder.inventoryMenu, "The holder must open the container at " + pos);
	}

	private static void move(GameTestHelper helper, boolean pull) {
		var scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer holder = scene.player(2.5, 2, 4.5);
		holder.setGameMode(GameType.SURVIVAL);
		BlockPos machine = scene.at(2, 2, 2);
		BlockPos box = pull ? machine.above() : machine.east();
		BlockPos source = pull ? box : machine;
		BlockPos destination = pull ? machine : box;
		scene.level.setBlockAndUpdate(box, crate.defaultBlockState());
		scene.level.setBlockAndUpdate(machine, Blocks.HOPPER.defaultBlockState()
				.setValue(HopperBlock.FACING, pull ? Direction.DOWN : Direction.EAST));
		helper.assertTrue(scene.level.getCapability(Capabilities.ItemHandler.BLOCK, box, pull ? Direction.DOWN : Direction.WEST) == null,
				"The fixture must offer no item handler");
		var hopper = (HopperBlockEntity) scene.level.getBlockEntity(machine);
		hopper.setCooldown(40);
		var gem = new ItemStack(Items.DIAMOND);
		gem.set(DataComponents.CUSTOM_NAME, Component.literal("Cut"));
		at(scene, source).setItem(3, gem.copyWithCount(2));
		at(scene, destination).setItem(0, new ItemStack(Items.DIAMOND));
		int before = pull ? 1 : 0;
		if (pull) hopper.setItem(1, gem.copy());
		var totals = new Transfer(source, destination, gem);
		ItemWatch watch = WorldHistory.watchItems(scene.server, totals);
		scene.afterTest(watch::close);
		var mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_crate"), holder.getUUID(),
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(machine), 1)).surviveRewinds());
		helper.runAfterDelay(1, () -> {
			totals.count(scene, holder, 2, before, 0);
			hopper.setCooldown(0);
			scene.when(() -> at(scene, source).countItem(Items.DIAMOND) == 1, 12, "one hopper transfer", () -> {
				hopper.setCooldown(40);
				totals.count(scene, holder, 1, before + 1, 0);
				helper.runAfterDelay(1, () -> {
					holder.gameMode.useItemOn(holder, scene.level, holder.getMainHandItem(), InteractionHand.MAIN_HAND,
							new BlockHitResult(Vec3.atCenterOf(destination), Direction.UP, destination, false));
					helper.assertTrue(holder.containerMenu != holder.inventoryMenu, "The holder must open the receiving container");
					holder.containerMenu.clicked(1, 0, ClickType.QUICK_MOVE, holder);
					holder.closeContainer();
					totals.count(scene, holder, 1, 0, before + 1);
					scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).withoutWhatOthersGot());
					helper.runAfterDelay(1, () -> {
						scene.rewound();
						totals.count(scene, holder, 1, 0, before + 1);
						helper.runAfterDelay(2, () -> {
							totals.count(scene, holder, 1, 0, before + 1);
							helper.assertValueEqual(totals.moved, 1L, "Named diamonds booked between the two blocks");
							helper.succeed();
						});
					});
				});
			});
		});
	}

	private static Container at(WorldHistoryScene scene, BlockPos pos) {
		return (Container) scene.level.getBlockEntity(pos);
	}

	private static final class Transfer implements ItemWatch.Account {
		final BlockPos source;
		final BlockPos destination;
		final ItemStack gem;
		long moved;

		Transfer(BlockPos source, BlockPos destination, ItemStack gem) {
			this.source = source;
			this.destination = destination;
			this.gem = gem;
		}

		@Override
		public void moved(ItemWatch.Holder from, ItemWatch.Holder to, ItemForm form, long count) {
			if (source.equals(from.pos()) && destination.equals(to.pos()) && ItemStack.isSameItemSameComponents(gem, form.stack(1))) {
				moved += count;
			}
		}

		@Override public void made(UUID player, Map<ItemForm, Long> used, Map<ItemForm, Long> made) {}
		@Override public void ended(UUID being) {}

		void count(WorldHistoryScene scene, ServerPlayer holder, int left, int received, int kept) {
			check(scene, at(scene, source), left, 0, "source");
			check(scene, at(scene, destination), received, 1, "destination");
			check(scene, holder.getInventory(), kept, 0, "holder");
			scene.helper.assertTrue(holder.containerMenu.getCarried().isEmpty() && scene.itemsAround() == 0,
					"A stack escaped to the cursor or the ground");
		}

		private void check(WorldHistoryScene scene, Container container, int named, int plain, String where) {
			int count = 0;
			for (int i = 0; i < container.getContainerSize(); i++) {
				ItemStack stack = container.getItem(i);
				if (ItemStack.isSameItemSameComponents(gem, stack)) count += stack.getCount();
			}
			scene.helper.assertValueEqual(count, named, where + " named diamonds");
			scene.helper.assertValueEqual(container.countItem(Items.DIAMOND) - count, plain, where + " plain diamonds");
		}
	}
}
