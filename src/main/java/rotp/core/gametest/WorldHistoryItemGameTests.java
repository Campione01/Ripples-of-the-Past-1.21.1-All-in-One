package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingStartEvent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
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
		newDiscsOnRecord(scene);
		AreaHistoryGameTests.whenLoaded(scene, shape, () -> {
			scene.floor(2);
			BlockPos chest = barrel(scene, 2, 1);
			ServerPlayer player = survivor(scene, 0.5, 0.5);
			give(player, disc(player, ModStands.STAR_PLATINUM.get()), new ItemStack(Items.GOLD_INGOT, 5));
			Map<Item, Integer> theirs = Map.of(ModItems.STAND_DISC.get(), 1, Items.GOLD_INGOT, 5);

			AreaMomentGameTests.whenRemembered(scene, player, () -> {
				WholeWorldSession session = scene.open("items_handed_back");
				helper.runAfterDelay(1, () -> carry(scene, player, chest, ModItems.STAND_DISC.get(), Items.GOLD_INGOT));
				List<String> heard = new ArrayList<>();
				List<String> right = new ArrayList<>();
				helper.runAfterDelay(2, () -> AreaHistoryGameTests.atSafePoint(scene, () -> {
					scene.afterTest(WorldHistory.watchItems(scene.server, writingTo(heard))::close);
					int ago = AreaHistory.rememberedTicks(scene.level, shape);
					AreaWritten written = AreaHistory.planMoment(scene.level, shape, ago, AreaRules.NONE)
							.write(AreaHistoryGameTests.label());
					helper.assertTrue(written.written(), "Fixture: the place goes back: " + written);
					right.add("written at " + chest + " as " + (scene.level.getGameTime() - ago));
				}, () -> {
					assertHolds(helper, "Fixture: who has them back", player.getInventory(), theirs);
					helper.assertTrue(heard.size() == theirs.size() + 1 && heard.getLast().equals(right.getLast()),
							"an account hears " + heard + " and not at its end " + right);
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

	// A disc in a chest, one in a frame, one on the ground and a Stand in its user: since the mark one player has got
	// them all, has used the second one, and is left as they are. The mark itself still has them where they were.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stands_kept")
	public static void whoIsLeftKeepsTheStandsTheyHaveByNow(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Supplier<List<String>> onRecord = newDiscsOnRecord(scene);
		BlockPos chest = barrel(scene, 0, 0);
		ServerPlayer taker = survivor(scene, 1.5, 2.5);
		ServerPlayer user = survivor(scene, 3.5, 2.5);
		Map<String, UUID> players = Map.of("who is left", taker.getUUID(), "who goes back", user.getUUID());
		give(user, new ItemStack(Items.GOLD_INGOT, 5));
		PowerClass.STAND.attachGet(user).setStand(ModStands.HIEROPHANT_GREEN.get());
		stored(scene, chest).setItem(0, disc(taker, ModStands.STAR_PLATINUM.get()));
		stored(scene, chest).setItem(1, new ItemStack(Items.GOLD_INGOT, 5));
		ItemFrame frame = new ItemFrame(scene.level, scene.at(2, 2, 4), Direction.UP);
		ItemStack framed = disc(taker, ModStands.THE_WORLD.get());
		frame.setItem(framed.copy());
		scene.level.addFreshEntity(frame);
		Vec3 ground = scene.at(4, 2, 0).getBottomCenter();
		ItemEntity lying = new ItemEntity(scene.level, ground.x, ground.y, ground.z,
				disc(taker, ModStands.SILVER_CHARIOT.get()), 0.0, 0.0, 0.0);
		lying.setNeverPickUp();
		scene.level.addFreshEntity(lying);
		Supplier<List<String>> everyStand = () -> {
			List<String> found = new ArrayList<>(onRecord.get());
			discsIn(stored(scene, chest)).forEach(disc -> found.add("in the chest " + disc));
			ItemStack inFrame = ((ItemFrame) scene.level.getEntity(frame.getUUID())).getItem();
			found.add("in the frame " + (inFrame.isEmpty() ? inFrame : nameOf(inFrame)));
			scene.level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(taker.position(), 16.0, 16.0, 16.0))
					.forEach(item -> found.add("on the ground " + nameOf(item.getItem())));
			found.addAll(standsWith(scene, players));
			return found.stream().sorted().toList();
		};
		List<String> atMark = everyStand.get();
		WholeWorldSession session = scene.open("items_stands_kept");
		RewindRequest request = RewindRequest.EVERYTHING.leaving(taker.getUUID());
		List<String> taken = new ArrayList<>();
		Consumer<List<String>> assertStands = right -> {
			scene.rewound();
			helper.assertTrue(everyStand.get().equals(right), "there is " + everyStand.get() + ", not " + right);
			for (Container goldThen : List.of(stored(scene, chest), scene.online(user.getUUID()).getInventory())) {
				assertHolds(helper, "what else went back", goldThen, Map.of(Items.GOLD_INGOT, 5));
			}
		};

		helper.runAfterDelay(1, () -> {
			carry(scene, taker, chest, ModItems.STAND_DISC.get());
			lying.setNoPickUpDelay();
			lying.playerTouch(taker);
		});
		helper.runAfterDelay(2, () -> {
			((ItemFrame) scene.level.getEntity(frame.getUUID())).setItem(ItemStack.EMPTY);
			taker.getInventory().selected = 4;
			taker.getInventory().setItem(4, framed.copy());
			taker.gameMode.useItem(taker, scene.level, taker.getMainHandItem(), InteractionHand.MAIN_HAND);
			taker.getInventory().add(standOf(user));
			stored(scene, chest).clearContent();
			user.getInventory().clearContent();
			taken.addAll(everyStand.get());
			long theirs = taken.stream().filter(stand -> stand.startsWith("who is left")).count();
			helper.assertTrue(taken.size() == 8 && theirs == 4,
					"Fixture: three discs and a Stand are with one player, and nothing anywhere else: " + taken);
			scene.rewind(session, request);
		});
		helper.runAfterDelay(3, () -> {
			assertStands.accept(taken);
			scene.rewind(session, request);
		});
		helper.runAfterDelay(4, () -> {
			assertStands.accept(taken);
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(5, () -> {
			assertStands.accept(atMark);
			helper.succeed();
		});
	}

	// Four players' Stands went onto discs since the mark, and all four stay. Two of the discs go with the world, one
	// in a chest and one in a bag: their users have them back, also the one who had it on another disc at the mark. The
	// third was put back into its user, and the fourth is with somebody else who stays.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stands_taken")
	public static void whoseStandWasTakenHasItOnceAgain(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Supplier<List<String>> onRecord = newDiscsOnRecord(scene);
		BlockPos chest = barrel(scene, 0, 0);
		ServerPlayer robbed = survivor(scene, 1.5, 1.5);
		ServerPlayer reader = survivor(scene, 2.5, 1.5);
		ServerPlayer healed = survivor(scene, 3.5, 1.5);
		ServerPlayer giver = survivor(scene, 2.5, 3.5);
		ServerPlayer taker = survivor(scene, 3.5, 3.5);
		ServerPlayer thief = survivor(scene, 1.5, 2.5);
		Map<String, UUID> players = Map.of("robbed", robbed.getUUID(), "reader", reader.getUUID(), "healed",
				healed.getUUID(), "giver", giver.getUUID(), "taker", taker.getUUID(), "thief", thief.getUUID());
		PowerClass.STAND.attachGet(robbed).setStand(ModStands.HIEROPHANT_GREEN.get());
		PowerClass.STAND.attachGet(healed).setStand(ModStands.THE_WORLD.get());
		PowerClass.STAND.attachGet(giver).setStand(ModStands.SILVER_CHARIOT.get());
		give(reader, disc(thief, ModStands.MAGICIANS_RED.get()));
		Supplier<List<String>> everyStand = () -> {
			List<String> found = new ArrayList<>(onRecord.get());
			discsIn(stored(scene, chest)).forEach(disc -> found.add("in the chest " + disc));
			found.addAll(standsWith(scene, players));
			return found.stream().sorted().toList();
		};
		List<String> atMark = everyStand.get();
		WholeWorldSession session = scene.open("items_stands_taken");
		RewindRequest request = RewindRequest.EVERYTHING.leaving(robbed.getUUID(), reader.getUUID(), healed.getUUID(),
				giver.getUUID(), taker.getUUID());
		List<String> given = new ArrayList<>();
		Consumer<List<String>> assertStands = right -> {
			scene.rewound();
			List<String> found = everyStand.get();
			helper.assertTrue(found.equals(right) && scene.itemsAround() == 0, "there is " + found + ", not " + right
					+ ", and " + scene.itemsAround() + " stacks lie around");
			List<String> used = new ArrayList<>();
			players.forEach((who, uuid) -> {
				if (StandHolders.get(scene.server).getHeld(uuid) != null) {
					used.add(who + " uses " + StandHolders.get(scene.server).getHeld(uuid));
				}
			});
			helper.assertTrue(used.stream().sorted().toList()
					.equals(found.stream().filter(one -> one.contains(" uses ")).toList()),
					"the record says " + used + ", and there is " + found);
		};

		helper.runAfterDelay(1, () -> reader.gameMode.useItem(reader, scene.level, reader.getMainHandItem(),
				InteractionHand.MAIN_HAND));
		helper.runAfterDelay(2, () -> {
			give(thief, standOf(robbed), standOf(reader), standOf(healed));
			give(taker, standOf(giver));
		});
		helper.runAfterDelay(3, () -> {
			carry(scene, thief, chest, ModItems.STAND_DISC.get());
			ItemStack back = thief.getInventory().getItem(2);
			helper.assertTrue(StandDiscItem.giveStandFromDisc(healed, back), "Fixture: the third is put back");
			back.shrink(1);
		});
		helper.runAfterDelay(4, () -> {
			List<String> before = everyStand.get();
			helper.assertTrue(before.size() == 7 && discsIn(stored(scene, chest)).size() == 1
					&& discsIn(thief.getInventory()).size() == 1 && discsIn(taker.getInventory()).size() == 1,
					"Fixture: three discs, on record too, and one Stand in its user: " + before);
			given.addAll(before.stream().map(one -> one.replace("in the chest", "robbed has")
					.replace("thief has", "reader has")).sorted().toList());
			scene.rewind(session, request);
		});
		helper.runAfterDelay(5, () -> {
			assertStands.accept(given);
			scene.rewind(session, request);
		});
		helper.runAfterDelay(6, () -> {
			assertStands.accept(given);
			scene.rewind(session, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(7, () -> {
			assertStands.accept(atMark);
			helper.succeed();
		});
	}

	// Somebody of a square took gold out of a chest far away. Somebody who never came near put their emeralds into it and
	// threw something away: the square owes them nothing, but a later mark of the whole world, which still stands, does.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "far_from_square")
	public static void whatIsFarFromASquareIsNeitherLostNorDoubled(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos chest = WorldHistorySquareGameTests.in(scene, far, 8, 8);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far, chest));
		scene.level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
		stored(scene, chest).setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
		ServerPlayer taker = survivor(scene, 1.5, 2.5);
		ServerPlayer stranger = survivor(scene, 3.5, 2.5);
		UUID takerId = taker.getUUID();
		Vec3 home = taker.position();
		BlockPos west = chest.west(4);
		BlockPos east = chest.east(4);
		WorldHistorySquareGameTests.send(stranger, east);
		give(stranger, new ItemStack(Items.EMERALD, 4), new ItemStack(Items.LAPIS_LAZULI, 7));
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "items_far");
		WholeWorldSession[] later = new WholeWorldSession[2];

		helper.runAfterDelay(1, () -> WorldHistorySquareGameTests.send(taker, west));
		helper.runAfterDelay(2, () -> carry(scene, taker, chest, Items.GOLD_INGOT));
		helper.runAfterDelay(3, () -> {
			later[0] = scene.open("items_later_mark_of_nobody");
			later[1] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_items_later_mark_of_the_taker"), takerId));
		});
		helper.runAfterDelay(4, () -> {
			carry(scene, stranger, chest, Items.EMERALD);
			throwAway(scene, stranger, 1);
		});
		helper.runAfterDelay(5, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(6, () -> {
			scene.rewound();
			ServerPlayer back = scene.online(takerId);
			helper.assertTrue(back.position().distanceToSqr(home) < 1.0E-6, "who took the gold is at " + back.position());
			assertHolds(helper, "who took the gold", back.getInventory(), Map.of(Items.GOLD_INGOT, 0));
			assertLies(scene, west.getBottomCenter(), Items.GOLD_INGOT, 5);
			assertHolds(helper, "the chest far away", stored(scene, chest), Map.of(Items.GOLD_INGOT, 0, Items.EMERALD, 4));
			assertHolds(helper, "who never came near", stranger.getInventory(),
					Map.of(Items.EMERALD, 0, Items.LAPIS_LAZULI, 0));
			assertLies(scene, east.getBottomCenter(), Items.LAPIS_LAZULI, 7);
			helper.assertTrue(later[0].state() == HistorySession.State.OPEN
					&& later[1].closeReason() == HistoryCloseReason.MARK_UNDONE, "of the later marks only that of somebody"
							+ " who went back is closed: " + later[0].closeReason() + ", " + later[1].closeReason());
			scene.rewind(later[0], RewindRequest.EVERYTHING.leaving(stranger.getUUID()));
		});
		helper.runAfterDelay(7, () -> {
			scene.rewound();
			assertHolds(helper, "who stays at the later mark", stranger.getInventory(),
					Map.of(Items.EMERALD, 4, Items.LAPIS_LAZULI, 7));
			assertHolds(helper, "who had the gold then", scene.online(takerId).getInventory(), Map.of(Items.GOLD_INGOT, 5));
			helper.assertTrue(stored(scene, chest).isEmpty() && lying(scene, west.getBottomCenter(), Items.GOLD_INGOT).isEmpty()
					&& lying(scene, east.getBottomCenter(), Items.LAPIS_LAZULI).isEmpty(),
					"at the later mark the chest was empty and nothing lay there");
			helper.succeed();
		});
	}

	// The record of all discs and of who uses which Stand does not go back with a square: it is told what has gone and
	// what has come. One Stand has been taken since the mark, and a disc of the mark was used by somebody who is away.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square_stands")
	public static void theRecordOfStandsFollowsASquare(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Supplier<List<String>> onRecord = newDiscsOnRecord(scene);
		BlockPos chest = barrel(scene, 0, 0);
		ServerPlayer robbed = survivor(scene, 1.5, 2.5);
		ServerPlayer reader = survivor(scene, 3.5, 2.5);
		Map<String, UUID> players = Map.of("robbed", robbed.getUUID(), "reader", reader.getUUID());
		PowerClass.STAND.attachGet(robbed).setStand(ModStands.HIEROPHANT_GREEN.get());
		stored(scene, chest).setItem(0, disc(reader, ModStands.STAR_PLATINUM.get()));
		Supplier<List<String>> everyStand = () -> {
			List<String> found = new ArrayList<>(onRecord.get());
			discsIn(stored(scene, chest)).forEach(disc -> found.add("in the chest " + disc));
			found.addAll(standsWith(scene, players));
			players.forEach((who, uuid) -> found.add(who + " is said to use " + StandHolders.get(scene.server).getHeld(uuid)));
			return found.stream().sorted().toList();
		};
		List<String> atMark = everyStand.get();
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "items_stands");

		helper.runAfterDelay(1, () -> {
			carry(scene, reader, chest, ModItems.STAND_DISC.get());
			reader.getInventory().selected = slotOf(reader.inventoryMenu, ModItems.STAND_DISC.get()).getContainerSlot();
			reader.gameMode.useItem(reader, scene.level, reader.getMainHandItem(), InteractionHand.MAIN_HAND);
			stored(scene, chest).setItem(1, standOf(robbed));
			List<String> since = everyStand.get();
			helper.assertTrue(since.contains("reader uses " + ModStands.STAR_PLATINUM.getId()) && onRecord.get().size() == 1
					&& onRecord.get().getFirst().startsWith(ModStands.HIEROPHANT_GREEN.getId().toString()),
					"Fixture: one disc is used, the other Stand is on a disc: " + since);
			scene.server.getPlayerList().remove(reader);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			helper.assertTrue(StandHolders.get(scene.server).getHeld(reader.getUUID()) == null,
					"who is away is said to use " + StandHolders.get(scene.server).getHeld(reader.getUUID()));
			scene.login(reader.getGameProfile());
		});
		helper.runAfterDelay(4, () -> {
			helper.assertTrue(everyStand.get().equals(atMark), "there is " + everyStand.get() + ", not " + atMark);
			helper.succeed();
		});
	}

	// Of a square one has lost their Stand since and has taken a disc out of a chest far away, and one has logged off with
	// theirs. A stranger and the one who is named have got Stands of the same kinds by themselves: nobody goes without
	// their own for that.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square_strangers")
	public static void whatOthersHaveGotTakesNobodysStand(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		helper.assertTrue(!StandUniqueness.isOneAtATime(ModStands.STAR_PLATINUM.getId()), "Fixture: several may have one Stand at a time");
		scene.floor(2);
		Supplier<List<String>> onRecord = newDiscsOnRecord(scene);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos chest = WorldHistorySquareGameTests.in(scene, far, 8, 8);
		BlockPos beside = chest.west(4);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far, chest));
		scene.level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
		ServerPlayer robbed = survivor(scene, 1.5, 2.5);
		ServerPlayer away = survivor(scene, 3.5, 2.5);
		ServerPlayer named = survivor(scene, 2.5, 1.5);
		ServerPlayer stranger = survivor(scene, 2.5, 3.5);
		Map<String, UUID> players = Map.of("robbed", robbed.getUUID(), "away", away.getUUID(), "named", named.getUUID(),
				"stranger", stranger.getUUID());
		WorldHistorySquareGameTests.send(stranger, chest.east(4));
		PowerClass.STAND.attachGet(robbed).setStand(ModStands.HIEROPHANT_GREEN.get());
		PowerClass.STAND.attachGet(away).setStand(ModStands.THE_WORLD.get());
		ItemStack taken = disc(robbed, ModStands.STAR_PLATINUM.get());
		stored(scene, chest).setItem(0, taken.copy());
		ItemStack[] made = new ItemStack[1];
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "items_strangers");

		helper.runAfterDelay(1, () -> {
			PowerClass.STAND.attachGet(robbed).setStand(null);
			WorldHistorySquareGameTests.send(robbed, beside);
			scene.server.getPlayerList().remove(away);
		});
		helper.runAfterDelay(2, () -> {
			carry(scene, robbed, chest, ModItems.STAND_DISC.get());
			PowerClass.STAND.attachGet(stranger).setStand(ModStands.HIEROPHANT_GREEN.get());
			PowerClass.STAND.attachGet(named).setStand(ModStands.THE_WORLD.get());
			made[0] = disc(stranger, ModStands.STAR_PLATINUM.get());
			give(stranger, made[0].copy());
		});
		helper.runAfterDelay(3, () -> scene.rewind(session, RewindRequest.EVERYTHING.leaving(named.getUUID())));
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			scene.login(away.getGameProfile());
		});
		helper.runAfterDelay(5, () -> {
			List<String> found = new ArrayList<>(standsWith(scene, players));
			lying(scene, beside.getBottomCenter(), ModItems.STAND_DISC.get())
					.forEach(item -> found.add("beside the chest " + nameOf(item.getItem())));
			Set<String> right = Set.of("robbed uses " + ModStands.HIEROPHANT_GREEN.getId(),
					"stranger uses " + ModStands.HIEROPHANT_GREEN.getId(), "away uses " + ModStands.THE_WORLD.getId(),
					"named uses " + ModStands.THE_WORLD.getId(), "stranger has " + nameOf(made[0]),
					"beside the chest " + nameOf(taken));
			helper.assertTrue(found.size() == right.size() && Set.copyOf(found).equals(right),
					"there is " + found + ", not " + right);
			helper.assertTrue(Set.copyOf(onRecord.get()).equals(Set.of(nameOf(made[0]), nameOf(taken))),
					"on record are " + onRecord.get());
			helper.succeed();
		});
	}

	// Three who go back have lost their Stands onto discs since: one is with a stranger, one in a chest far away, and one
	// lies there. A fourth has the same Stand as the first and still uses it.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square_onto_discs")
	public static void aStandThatIsOnADiscFarAwayIsNotThereTwice(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Supplier<List<String>> onRecord = newDiscsOnRecord(scene);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		BlockPos chest = WorldHistorySquareGameTests.in(scene, far, 8, 8);
		BlockPos west = chest.west(4);
		BlockPos south = chest.south(4);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far, chest));
		scene.level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
		ServerPlayer robbed = survivor(scene, 1.5, 2.5);
		ServerPlayer alike = survivor(scene, 3.5, 2.5);
		ServerPlayer hider = survivor(scene, 2.5, 1.5);
		ServerPlayer thrower = survivor(scene, 2.5, 3.5);
		ServerPlayer stranger = survivor(scene, 2.5, 2.5);
		Map<String, UUID> players = Map.of("robbed", robbed.getUUID(), "alike", alike.getUUID(), "hider", hider.getUUID(),
				"thrower", thrower.getUUID(), "stranger", stranger.getUUID());
		WorldHistorySquareGameTests.send(stranger, chest.east(4));
		PowerClass.STAND.attachGet(robbed).setStand(ModStands.HIEROPHANT_GREEN.get());
		PowerClass.STAND.attachGet(alike).setStand(ModStands.HIEROPHANT_GREEN.get());
		PowerClass.STAND.attachGet(hider).setStand(ModStands.STAR_PLATINUM.get());
		PowerClass.STAND.attachGet(thrower).setStand(ModStands.THE_WORLD.get());
		WholeWorldSession session = WorldHistorySquareGameTests.open(scene, "items_onto_discs");
		List<String> made = new ArrayList<>();

		helper.runAfterDelay(1, () -> {
			for (ServerPlayer user : List.of(robbed, hider, thrower)) {
				ItemStack disc = standOf(user);
				made.add(nameOf(disc));
				give(user == robbed ? stranger : user, disc);
			}
			WorldHistorySquareGameTests.send(hider, west);
			WorldHistorySquareGameTests.send(thrower, south);
		});
		helper.runAfterDelay(2, () -> {
			carry(scene, hider, chest, ModItems.STAND_DISC.get());
			throwAway(scene, thrower, 0);
		});
		helper.runAfterDelay(3, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			List<String> found = new ArrayList<>(standsWith(scene, players));
			discsIn(stored(scene, chest)).forEach(disc -> found.add("in the chest " + disc));
			lying(scene, south.getBottomCenter(), ModItems.STAND_DISC.get())
					.forEach(item -> found.add("on the ground " + nameOf(item.getItem())));
			Set<String> right = Set.of("alike uses " + ModStands.HIEROPHANT_GREEN.getId(), "stranger has " + made.get(0),
					"in the chest " + made.get(1), "on the ground " + made.get(2));
			helper.assertTrue(found.size() == right.size() && Set.copyOf(found).equals(right),
					"there is " + found + ", not " + right);
			helper.assertTrue(Set.copyOf(onRecord.get()).equals(Set.copyOf(made)), "on record are " + onRecord.get());
			helper.succeed();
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

	// An add-on fills two barrels again by silent writes of its own, right after a hand has emptied one of them: an
	// account hears of the hand first, then of each place once.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "own_write")
	public static void whatAnAddOnHasFilledItselfIsToldOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		List<BlockPos> barrels = List.of(barrel(scene, 0, 0), barrel(scene, 4, 0));
		barrels.forEach(pos -> stored(scene, pos).setItem(0, new ItemStack(Items.GOLD_INGOT, 5)));
		ServerPlayer player = survivor(scene, 1.5, 2.5);
		List<String> heard = new ArrayList<>();
		scene.afterTest(WorldHistory.watchItems(scene.server, writingTo(heard))::close);

		helper.runAfterDelay(1, () -> {
			long point = scene.level.getGameTime() - 1L;
			List<CompoundTag> then = barrels.stream().map(pos -> scene.level.getBlockEntity(pos)
					.saveWithFullMetadata(scene.level.registryAccess())).toList();
			SilentBlocks.set(scene.level, barrels.getLast(), Blocks.AIR.defaultBlockState());
			carry(scene, player, barrels.getFirst(), Items.GOLD_INGOT);
			for (int barrel = 0; barrel < barrels.size(); barrel++) {
				SilentBlocks.set(scene.level, barrels.get(barrel), Blocks.BARREL.defaultBlockState());
				helper.assertTrue(SilentBlocks.loadBlockEntity(scene.level, barrels.get(barrel), then.get(barrel)),
						"Fixture: a barrel is filled again");
			}
			WorldHistory.tellWritten(scene.level, barrels, point);

			String byHand = "moved 5 " + Items.GOLD_INGOT + " from " + barrels.getFirst() + " to " + player.getUUID();
			Set<String> places = Set.of("written at " + barrels.getFirst() + " as " + point,
					"written at " + barrels.getLast() + " as " + point);
			helper.assertTrue(heard.size() == 3 && heard.getFirst().equals(byHand)
							&& Set.copyOf(heard.subList(1, heard.size())).equals(places),
					"an account hears " + heard + ", not " + byHand + " and after it " + places);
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
				heard.add("moved " + count + " " + form.item() + " from " + who(from) + " to " + who(to));
			}

			private static Object who(ItemWatch.Holder holder) {
				return holder.being() != null ? holder.being() : holder.pos();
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
			public void written(ItemWatch.Holder place, long point) {
				heard.add("written at " + place.pos() + " as " + point);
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

	private static ItemStack disc(LivingEntity takenFrom, StandType stand) {
		return disc(takenFrom, new StandInstance(stand));
	}

	private static ItemStack disc(LivingEntity takenFrom, StandInstance stand) {
		ItemStack disc = StandDiscItem.withStand(stand);
		StandDiscItem.markPutOut(takenFrom, disc);
		return disc;
	}

	/** Somebody's Stand, taken out of them onto a disc. */
	private static ItemStack standOf(ServerPlayer user) {
		StandPower power = PowerClass.STAND.get(user);
		return disc(user, StandPowerTransitions.extract(power, power.getPowerType().getId()).previous().orElseThrow());
	}

	/** The discs each of them has and the Stand they use. */
	private static List<String> standsWith(WorldHistoryScene scene, Map<String, UUID> players) {
		List<String> found = new ArrayList<>();
		players.forEach((who, uuid) -> {
			ServerPlayer player = scene.online(uuid);
			discsIn(player.getInventory()).forEach(disc -> found.add(who + " has " + disc));
			PowerClass.STAND.attachGet(player).getStandInstance()
					.ifPresent(stand -> found.add(who + " uses " + stand.getStandId()));
		});
		return found;
	}

	private static List<String> discsIn(Container container) {
		List<String> discs = new ArrayList<>();
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (container.getItem(slot).is(ModItems.STAND_DISC.get())) {
				discs.add(nameOf(container.getItem(slot)));
			}
		}
		return discs;
	}

	/** As the record of all discs writes it. */
	private static String nameOf(ItemStack disc) {
		return StandDiscItem.getStandInstance(disc).getStandId() + "#"
				+ StandDiscItem.discId(disc.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
	}

	/** What the record of all discs says now that it did not say before; taken out of it after the test. */
	private static Supplier<List<String>> newDiscsOnRecord(WorldHistoryScene scene) {
		List<String> before = StandHolders.get(scene.server).discRecords();
		Supplier<List<String>> since = () -> StandHolders.get(scene.server).discRecords().stream()
				.filter(record -> !before.contains(record)).toList();
		scene.afterTest(() -> since.get().forEach(StandHolders.get(scene.server)::removeDiscRecord));
		return since;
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
