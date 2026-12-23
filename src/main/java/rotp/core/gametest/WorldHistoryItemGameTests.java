package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a whole-world rewind owes to whom it leaves as they are: the things they had at the mark and have given since to
 * what goes back are with them again, each of them once.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldHistoryItemGameTests {
	private static final String BATCH = "jojo_ripples_world_history_items_";

	private WorldHistoryItemGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "given_away")
	public static void whoIsLeftHasAgainWhatTheyGaveAway(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos empty = barrel(scene, 0, 0);
		BlockPos full = barrel(scene, 4, 0);
		BlockPos ground = scene.at(1, 1, 4);
		stored(scene, full).setItem(0, new ItemStack(Items.DIAMOND, 10));
		ServerPlayer giver = survivor(scene, 1.5, 2.5);
		ServerPlayer other = survivor(scene, 3.5, 2.5);
		UUID otherId = other.getUUID();
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER,
				ItemContainerContents.fromItems(List.of(new ItemStack(Items.LAPIS_LAZULI, 7))));
		give(giver, new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.EMERALD, 2), new ItemStack(Items.STONE),
				new ItemStack(Items.GOLD_INGOT, 5), box.copy());
		WholeWorldSession session = scene.open("items_given_away");
		Runnable everythingOnce = () -> {
			scene.rewound();
			assertHolds(helper, "who is left", giver.getInventory(), Map.of(Items.GOLD_INGOT, 5, Items.IRON_INGOT, 3,
					Items.EMERALD, 2, Items.STONE, 1, Items.DIAMOND, 6, Items.LAPIS_LAZULI, 0));
			List<ItemStack> boxes = giver.getInventory().items.stream()
					.filter(stack -> stack.is(Items.SHULKER_BOX)).toList();
			helper.assertTrue(boxes.size() == 1 && ItemStack.matches(boxes.getFirst(), box),
					"the box came back in pieces or not once: " + boxes);
			assertHolds(helper, "the chest that was empty", stored(scene, empty),
					Map.of(Items.GOLD_INGOT, 0, Items.DIAMOND, 0, Items.SHULKER_BOX, 0));
			assertHolds(helper, "the chest with the diamonds", stored(scene, full), Map.of(Items.DIAMOND, 10));
			assertHolds(helper, "who went back", scene.online(otherId).getInventory(), Map.of(Items.EMERALD, 0));
			helper.assertTrue(scene.level.getBlockState(ground.above()).isAir() && scene.itemsAround() == 0,
					"the block set since is still there, or something lies around: " + scene.itemsAround());
		};

		helper.runAfterDelay(1, () -> carry(scene, giver, empty, Items.GOLD_INGOT, Items.SHULKER_BOX));
		helper.runAfterDelay(2, () -> {
			giver.getInventory().selected = 2;
			use(giver, ground);
			helper.assertTrue(scene.level.getBlockState(ground.above()).is(Blocks.STONE), "Fixture: the stone was set");
			throwAway(scene, giver, 0);
		});
		helper.runAfterDelay(3, () -> {
			ItemEntity thrown = throwAway(scene, giver, 1);
			thrown.setNoPickUpDelay();
			thrown.playerTouch(other);
			assertHolds(helper, "Fixture: who took them", other.getInventory(), Map.of(Items.EMERALD, 2));
		});
		helper.runAfterDelay(4, () -> carry(scene, giver, full, Items.DIAMOND));
		helper.runAfterDelay(5, () -> {
			AbstractContainerMenu menu = open(giver, empty);
			int from = slotOf(menu, Items.DIAMOND).index;
			menu.clicked(from, 0, ClickType.PICKUP, giver);
			for (int put = 0; put < 4; put++) {
				menu.clicked(8, 1, ClickType.PICKUP, giver);
			}
			menu.clicked(from, 0, ClickType.PICKUP, giver);
			giver.closeContainer();
			assertHolds(helper, "Fixture: the first chest", stored(scene, empty),
					Map.of(Items.DIAMOND, 4, Items.GOLD_INGOT, 5));
		});
		helper.runAfterDelay(6, () -> scene.rewind(session, RewindRequest.EVERYTHING.leaving(giver.getUUID())));
		helper.runAfterDelay(7, () -> {
			everythingOnce.run();
			scene.rewind(session, RewindRequest.EVERYTHING.leaving(giver.getUUID()));
		});
		helper.runAfterDelay(8, () -> {
			everythingOnce.run();
			helper.succeed();
		});
	}

	// What is handed on by way of a chest has a new owner, what is lent and given back is home, who has no room or is
	// away finds it on the ground, and there it is still theirs at the next rewind.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "handed_on")
	public static void whatWentThroughOtherHandsIsThereOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = barrel(scene, 0, 0);
		BlockPos away = barrel(scene, 4, 0);
		ServerPlayer owner = survivor(scene, 1.5, 2.5);
		ServerPlayer heir = survivor(scene, 2.5, 2.5);
		ServerPlayer absent = survivor(scene, 3.5, 2.5);
		ServerPlayer borrower = survivor(scene, 2.5, 3.5);
		UUID borrowerId = borrower.getUUID();
		give(owner, new ItemStack(Items.DIAMOND), new ItemStack(Items.GOLD_INGOT, 5),
				new ItemStack(Items.IRON_PICKAXE));
		give(absent, new ItemStack(Items.LAPIS_LAZULI, 7));
		WholeWorldSession session = scene.open("items_handed_on");
		RewindRequest request = RewindRequest.EVERYTHING.leaving(owner.getUUID(), heir.getUUID(), absent.getUUID());
		Runnable everythingOnce = () -> {
			scene.rewound();
			assertHolds(helper, "who had them", owner.getInventory(),
					Map.of(Items.GOLD_INGOT, 0, Items.IRON_PICKAXE, 1, Items.DIAMOND, 0));
			helper.assertTrue(slotOf(owner.inventoryMenu, Items.IRON_PICKAXE).getItem().getDamageValue() == 3,
					"the pickaxe that was lent is not the one that came back");
			assertHolds(helper, "who took the gold", heir.getInventory(), Map.of(Items.GOLD_INGOT, 5));
			assertHolds(helper, "who had the pickaxe for a while", scene.online(borrowerId).getInventory(),
					Map.of(Items.IRON_PICKAXE, 0));
			for (BlockPos pos : List.of(chest, away)) {
				helper.assertTrue(stored(scene, pos).isEmpty(), "something is left in the chest at " + pos);
			}
			assertLies(scene, owner.position(), Items.DIAMOND, 1);
			assertLies(scene, Vec3.atCenterOf(away), Items.LAPIS_LAZULI, 7);
			helper.assertTrue(scene.itemsAround() == 2, scene.itemsAround() + " stacks lie around, not two");
		};

		helper.runAfterDelay(1, () -> {
			carry(scene, owner, chest, Items.GOLD_INGOT, Items.IRON_PICKAXE);
			carry(scene, absent, away, Items.LAPIS_LAZULI);
		});
		helper.runAfterDelay(2, () -> {
			carry(scene, heir, chest, Items.GOLD_INGOT);
			carry(scene, borrower, chest, Items.IRON_PICKAXE);
			scene.server.getPlayerList().remove(absent);
		});
		helper.runAfterDelay(3, () -> slotOf(borrower.inventoryMenu, Items.IRON_PICKAXE).getItem().setDamageValue(3));
		helper.runAfterDelay(4, () -> carry(scene, borrower, chest, Items.IRON_PICKAXE));
		helper.runAfterDelay(5, () -> carry(scene, owner, chest, Items.IRON_PICKAXE));
		helper.runAfterDelay(6, () -> throwAway(scene, owner, 0));
		helper.runAfterDelay(7, () -> {
			owner.getInventory().items.replaceAll(stack -> stack.isEmpty() ? new ItemStack(Items.DIRT, 64) : stack);
			scene.rewind(session, request);
		});
		helper.runAfterDelay(8, () -> {
			everythingOnce.run();
			scene.rewind(session, request);
		});
		helper.runAfterDelay(9, () -> {
			everythingOnce.run();
			helper.succeed();
		});
	}

	// Two presses, the second one further back: what the first left with somebody counts for the older mark as well.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "two_marks")
	public static void anOlderMarkKnowsWhatALaterRewindLeft(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = barrel(scene, 0, 0);
		ServerPlayer player = survivor(scene, 1.5, 2.5);
		give(player, new ItemStack(Items.GOLD_INGOT, 5), new ItemStack(Items.IRON_INGOT, 3));
		RewindRequest request = RewindRequest.EVERYTHING.leaving(player.getUUID());
		WholeWorldSession older = scene.open("items_older_mark");
		WholeWorldSession[] later = new WholeWorldSession[1];

		helper.runAfterDelay(1, () -> carry(scene, player, chest, Items.GOLD_INGOT, Items.IRON_INGOT));
		helper.runAfterDelay(2, () -> later[0] = scene.open("items_later_mark"));
		helper.runAfterDelay(3, () -> carry(scene, player, chest, Items.GOLD_INGOT));
		helper.runAfterDelay(4, () -> scene.rewind(later[0], request));
		helper.runAfterDelay(5, () -> {
			scene.rewound();
			assertHolds(helper, "the chest at the later mark", stored(scene, chest),
					Map.of(Items.GOLD_INGOT, 5, Items.IRON_INGOT, 3));
			assertHolds(helper, "who took the gold out", player.getInventory(),
					Map.of(Items.GOLD_INGOT, 5, Items.IRON_INGOT, 0));
			scene.rewind(older, request);
		});
		helper.runAfterDelay(6, () -> {
			scene.rewound();
			helper.assertTrue(stored(scene, chest).isEmpty(), "the chest was empty at the older mark");
			assertHolds(helper, "who had it all", player.getInventory(),
					Map.of(Items.GOLD_INGOT, 5, Items.IRON_INGOT, 3));
			helper.succeed();
		});
	}

	// What another time ability has undone is neither owed nor paid for: a gift that is with its giver again, and a
	// find that is where it was. What was given away before its point is still away.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "other_rewind")
	public static void whatAnotherRewindHasUndoneIsNotPaid(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		BlockPos chest = barrel(scene, 0, 0);
		ServerPlayer player = survivor(scene, 1.5, 2.5);
		give(player, new ItemStack(Items.GOLD_INGOT, 5), new ItemStack(Items.IRON_INGOT, 3));
		WholeWorldSession session = scene.open("items_other_rewind");
		long[] point = new long[1];

		helper.runAfterDelay(1, () -> carry(scene, player, chest, Items.IRON_INGOT));
		helper.runAfterDelay(2, () -> point[0] = scene.level.getGameTime());
		helper.runAfterDelay(3, () -> {
			carry(scene, player, chest, Items.GOLD_INGOT);
			player.getInventory().add(new ItemStack(Items.DIAMOND));
		});
		helper.runAfterDelay(4, () -> {
			// as an add-on that rewinds the ground around it does
			stored(scene, chest).clearContent();
			stored(scene, chest).setItem(0, new ItemStack(Items.IRON_INGOT, 3));
			player.getInventory().clearContent();
			player.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
			RewindAppliedEvent.post(null, scene.level, point[0], AABB.ofSize(player.position(), 32.0, 32.0, 32.0),
					JojoMod.resLoc("gametest_other_rewind"));
		});
		helper.runAfterDelay(5, () -> scene.rewind(session, RewindRequest.EVERYTHING.leaving(player.getUUID())));
		helper.runAfterDelay(6, () -> {
			scene.rewound();
			assertHolds(helper, "who is left", player.getInventory(),
					Map.of(Items.GOLD_INGOT, 5, Items.IRON_INGOT, 3, Items.DIAMOND, 0));
			helper.assertTrue(stored(scene, chest).isEmpty() && scene.itemsAround() == 0,
					"the chest was empty at the mark, and nothing may lie around: " + scene.itemsAround());
			helper.succeed();
		});
	}

	// Somebody has put a disc with a Stand and gold into a chest since the mark, stays beside it and has them back by a
	// rewind of that place alone: the rewind of the whole world owes them neither.
	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "handed_back")
	public static void whatTheRewindOfAPlaceHandedBackIsNotPaid(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaShape shape = AreaMomentGameTests.shapeOf(scene);
		List<String> discs = StandHolders.get(scene.server).discRecords();
		scene.afterTest(() -> {
			StandHolders ledger = StandHolders.get(scene.server);
			ledger.discRecords().stream().filter(record -> !discs.contains(record)).forEach(ledger::removeDiscRecord);
		});
		AreaHistoryGameTests.whenLoaded(scene, shape, () -> {
			scene.floor(2);
			BlockPos chest = barrel(scene, 2, 1);
			ServerPlayer player = survivor(scene, 0.5, 0.5);
			ItemStack disc = StandDiscItem.withStand(new StandInstance(ModStands.STAR_PLATINUM.get()));
			StandDiscItem.markPutOut(player, disc);
			give(player, disc, new ItemStack(Items.GOLD_INGOT, 5));
			Map<Item, Integer> theirs = Map.of(ModItems.STAND_DISC.get(), 1, Items.GOLD_INGOT, 5);

			AreaMomentGameTests.whenRemembered(scene, player, () -> {
				WholeWorldSession session = scene.open("items_handed_back");
				helper.runAfterDelay(1, () -> carry(scene, player, chest, ModItems.STAND_DISC.get(), Items.GOLD_INGOT));
				helper.runAfterDelay(2, () -> AreaHistoryGameTests.atSafePoint(scene, () -> {
					int ago = AreaHistory.rememberedTicks(scene.level, shape);
					AreaWritten written = AreaHistory.planMoment(scene.level, shape, ago, AreaRules.NONE)
							.write(AreaHistoryGameTests.label());
					helper.assertTrue(written.written(), "Fixture: the place goes back: " + written);
				}, () -> {
					assertHolds(helper, "Fixture: who has them back", player.getInventory(), theirs);
					scene.rewind(session, RewindRequest.EVERYTHING.leaving(player.getUUID()));
					helper.runAfterDelay(1, () -> {
						scene.rewound();
						assertHolds(helper, "who is left", player.getInventory(), theirs);
						helper.assertTrue(stored(scene, chest).isEmpty() && scene.itemsAround() == 0,
								"the chest was empty at the mark, and nothing may lie around: " + scene.itemsAround());
						helper.succeed();
					});
				}));
			});
		});
	}

	// Somebody had put gold into another's bag, made a diamond there and renamed a sword, and undoes it as a zeroing
	// begins. The other is far away by now. The emerald comes out of a record alone.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "undone")
	public static void whatIsUndoneAsAZeroingBeginsIsToldAsTakenBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer giver = survivor(scene, 1.5, 2.5);
		ServerPlayer other = survivor(scene, 3.5, 2.5);
		give(giver, new ItemStack(Items.GOLD_INGOT, 5));
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		ItemStack renamed = sword.copy();
		renamed.set(DataComponents.CUSTOM_NAME, Component.literal("written on"));
		give(other, ItemStack.EMPTY, ItemStack.EMPTY, sword);
		List<String> heard = new ArrayList<>();
		ItemWatch watch = WorldHistory.watchItems(scene.server, writingTo(heard));
		scene.afterTest(watch::close);
		Consumer<ZeroingStartEvent> undo = event -> {
			give(other, ItemStack.EMPTY, ItemStack.EMPTY, sword.copy());
			give(giver, new ItemStack(Items.GOLD_INGOT, 5), new ItemStack(Items.EMERALD));
		};
		NeoForge.EVENT_BUS.addListener(ZeroingStartEvent.class, undo);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(undo));

		helper.runAfterDelay(1, () -> {
			give(giver, ItemStack.EMPTY);
			give(other, new ItemStack(Items.GOLD_INGOT, 5), new ItemStack(Items.DIAMOND), renamed.copy());
		});
		helper.runAfterDelay(2, () -> other.teleportTo(other.getX(), other.getY() + 40.0, other.getZ()));
		helper.runAfterDelay(3, () -> {
			heard.clear();
			ZeroingStartEvent.post(giver, scene.level, AABB.ofSize(giver.position(), 32.0, 32.0, 32.0),
					scene.level.getGameTime() - 3L);
		});
		helper.runAfterDelay(4, () -> {
			Set<String> right = Set.of(
					"taken back 5 " + Items.GOLD_INGOT + " from " + other.getUUID() + " to " + giver.getUUID(),
					other.getUUID() + " has " + counts(sword) + " again and no " + counts(renamed),
					other.getUUID() + " has {} again and no " + counts(new ItemStack(Items.DIAMOND)),
					giver.getUUID() + " has " + counts(new ItemStack(Items.EMERALD)) + " again and no {}");
			helper.assertTrue(heard.size() == right.size() && Set.copyOf(heard).equals(right),
					"of the undo an account hears " + heard + ", not " + right);
			helper.succeed();
		});
	}

	private static Map<ItemForm, Long> counts(ItemStack stack) {
		return Map.of(new ItemForm(stack.getItem(), stack.getComponentsPatch()), (long) stack.getCount());
	}

	private static ItemWatch.Account writingTo(List<String> heard) {
		return new ItemWatch.Account() {
			@Override
			public void moved(ItemWatch.Holder from, ItemWatch.Holder to, ItemForm form, long count) {
				heard.add("moved " + count + " " + form.item() + " from " + from.being() + " to " + to.being());
			}

			@Override
			public void made(UUID player, Map<ItemForm, Long> used, Map<ItemForm, Long> made) {
				heard.add(player + " made " + made + " of " + used);
			}

			@Override
			public void takenBack(ItemWatch.Holder from, ItemWatch.Holder to, ItemForm form, long count) {
				heard.add("taken back " + count + " " + form.item() + " from " + from.being() + " to " + to.being());
			}

			@Override
			public void unmade(UUID being, Map<ItemForm, Long> gone, Map<ItemForm, Long> back) {
				heard.add(being + " has " + back + " again and no " + gone);
			}

			@Override
			public void ended(UUID being) {
				heard.add(being + " is gone");
			}
		};
	}

	// ---- the scene

	private static BlockPos barrel(WorldHistoryScene scene, int x, int z) {
		BlockPos pos = scene.at(x, 2, z);
		scene.level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
		return pos;
	}

	private static Container stored(WorldHistoryScene scene, BlockPos pos) {
		return (Container) scene.level.getBlockEntity(pos);
	}

	private static ServerPlayer survivor(WorldHistoryScene scene, double x, double z) {
		ServerPlayer player = scene.player(x, 2.0, z);
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	private static void give(ServerPlayer player, ItemStack... stacks) {
		for (int slot = 0; slot < stacks.length; slot++) {
			player.getInventory().setItem(slot, stacks[slot]);
		}
	}

	/** A click with the main hand on the top of a block. */
	private static void use(ServerPlayer player, BlockPos pos) {
		player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0), Direction.UP, pos, false));
	}

	private static AbstractContainerMenu open(ServerPlayer player, BlockPos chest) {
		use(player, chest);
		if (player.containerMenu == player.inventoryMenu) {
			throw new IllegalStateException("Fixture: the chest at " + chest + " did not open");
		}
		return player.containerMenu;
	}

	/** Moves things to the other side of the open chest, whichever that is. */
	private static void carry(WorldHistoryScene scene, ServerPlayer player, BlockPos chest, Item... things) {
		AbstractContainerMenu menu = open(player, chest);
		for (Item thing : things) {
			Slot from = slotOf(menu, thing);
			menu.clicked(from.index, 0, ClickType.QUICK_MOVE, player);
			scene.helper.assertTrue(!from.hasItem(), "Fixture: " + thing + " did not go to the other side");
		}
		player.closeContainer();
	}

	private static Slot slotOf(AbstractContainerMenu menu, Item thing) {
		return menu.slots.stream().filter(slot -> slot.getItem().is(thing)).findFirst()
				.orElseThrow(() -> new IllegalStateException("Fixture: no " + thing + " is there"));
	}

	private static ItemEntity throwAway(WorldHistoryScene scene, ServerPlayer player, int slot) {
		player.getInventory().selected = slot;
		Item thing = player.getInventory().getSelected().getItem();
		player.drop(true);
		ItemEntity thrown = lying(scene, player.position(), thing).getFirst();
		thrown.setNoGravity(true);
		thrown.setDeltaMovement(Vec3.ZERO);
		return thrown;
	}

	private static List<ItemEntity> lying(WorldHistoryScene scene, Vec3 near, Item thing) {
		return scene.level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(near, 3.0, 4.0, 3.0),
				item -> item.isAlive() && item.getItem().is(thing));
	}

	private static void assertHolds(GameTestHelper helper, String who, Container holder, Map<Item, Integer> counts) {
		counts.forEach((item, count) -> helper.assertTrue(holder.countItem(item) == count,
				who + ": " + holder.countItem(item) + " of " + item + ", not " + count));
	}

	private static void assertLies(WorldHistoryScene scene, Vec3 near, Item thing, int count) {
		List<ItemEntity> there = lying(scene, near, thing);
		scene.helper.assertTrue(there.size() == 1 && there.getFirst().getItem().getCount() == count,
				"at " + near + " lie " + there + ", not " + count + " of " + thing + " in one stack");
	}
}
