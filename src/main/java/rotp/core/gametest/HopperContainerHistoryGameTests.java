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
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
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
