package rotp.core.gametest;

import static rotp.core.gametest.AreaBooksGameTests.looseIn;
import static rotp.core.gametest.AreaHistoryGameTests.WAIT_TICKS;
import static rotp.core.gametest.AreaHistoryGameTests.atSafePoint;
import static rotp.core.gametest.AreaHistoryGameTests.container;
import static rotp.core.gametest.AreaHistoryGameTests.fill;
import static rotp.core.gametest.AreaHistoryGameTests.holds;
import static rotp.core.gametest.AreaHistoryGameTests.label;
import static rotp.core.gametest.AreaHistoryGameTests.labelOf;
import static rotp.core.gametest.AreaHistoryGameTests.pig;
import static rotp.core.gametest.AreaHistoryGameTests.set;
import static rotp.core.gametest.AreaHistoryGameTests.startAgain;
import static rotp.core.gametest.AreaMomentGameTests.LONGEST_BEAT_TICKS;
import static rotp.core.gametest.AreaMomentGameTests.move;
import static rotp.core.gametest.AreaMomentGameTests.shapeOf;
import static rotp.core.gametest.AreaMomentGameTests.whenRemembered;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.EntityCopy;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.impl.stands.crazydiamond.brokenblocks.PrevBlockInfo;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Whose something is when a place goes back to a moment, where that is not plain to see: two who stay have parted with the
 * same, a box was half emptied, somebody's data still shows what they threw away, their Stand had it in its hand, whoever
 * goes back has brought it from elsewhere, it is only like what somebody has lost, its block does not come back, it was
 * given life, or the write that gave it back is undone.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaOwnersGameTests {
	private static final String BATCH = "jojo_ripples_area_owners_";
	/** An entry of a player's data that only shows an item. */
	private static final String PICTURE = "jojo_ripples:gametest_thrown_away";
	/** Up from the place, so that nobody can reach into it and it is still remembered around them. */
	static final double FAR_BLOCKS = 40.0;

	static {
		WorldCopies.nameShownItems(PICTURE);
	}

	private AreaOwnersGameTests() {}

	private static void goBack(WorldHistoryScene scene, AreaLabel write, Runnable then) {
		goBack(scene, write, AreaRules.NONE, then);
	}

	/** The place goes back to the first moment that is known of it. */
	private static void goBack(WorldHistoryScene scene, AreaLabel write, AreaRules rules, Runnable then) {
		atSafePoint(scene, () -> {
			int ago = AreaHistory.rememberedTicks(scene.level, shapeOf(scene));
			AreaWritten written = AreaHistory.planMoment(scene.level, shapeOf(scene), ago, rules).write(write);
			scene.helper.assertTrue(written.written(), "the place goes back: " + written);
		}, then);
	}

	private static void requireBag(WorldHistoryScene scene, String whose, ServerPlayer player, Map<Item, Integer> expected) {
		Map<Item, Integer> bag = new HashMap<>();
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty()) {
				bag.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}
		scene.helper.assertTrue(bag.equals(expected), whose + " should have " + expected + " and has " + bag);
	}

	// ---- things

	// Four who stay beside the place. The first has eaten three loaves of their own, and later the second put five into the
	// chest. Of two boxes the first has placed, half of what was in one was taken out again. The third has been inside and
	// threw apples down there, and their data shows them still. The Stand of the fourth put gold into the chest out of its
	// hand and holds iron that was given to it, while the iron in the chest is the second one's. Everybody has their own
	// again, and nobody more.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "things")
	public static void eachHasTheirOwnAgainAndNobodyMore(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> partWithThings(scene));
	}

	private static void partWithThings(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 1);
		BlockPos halfEmpty = scene.at(1, 2, 2);
		BlockPos untouched = scene.at(3, 2, 2);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		ServerPlayer first = stayer(scene, 0.5, 0.5, new ItemStack(Items.BREAD, 8), box("one", Items.DIAMOND, 64),
				box("other", Items.EMERALD, 16));
		ServerPlayer second = stayer(scene, 4.5, 0.5, new ItemStack(Items.BREAD, 8), new ItemStack(Items.IRON_INGOT, 2));
		ServerPlayer third = stayer(scene, 0.5, 4.5, new ItemStack(Items.APPLE, 3));
		ServerPlayer fourth = stayer(scene, 4.5, 4.5, new ItemStack(Items.GOLD_INGOT, 4), new ItemStack(Items.IRON_INGOT, 2));
		StandPower power = PowerClass.STAND.attachGet(fourth);
		power.setStand(ModStands.STAR_PLATINUM.get());
		helper.assertTrue(power.getPowerType().summon(fourth, power), "Fixture: the Stand comes out");
		StandEntity stand = power.getSummonedStandEntity();

		whenRemembered(scene, first, () -> {
			first.getInventory().removeItem(0, 3);
			// the trail has looked at everybody in between
			helper.runAfterDelay(LONGEST_BEAT_TICKS + 1, () -> {
				move(second.getInventory(), 0, 5, container(level, chest));
				move(second.getInventory(), 1, 2, container(level, chest));
				place(scene, first, 1, halfEmpty);
				place(scene, first, 2, untouched);
				move(container(level, halfEmpty), 0, 32, first.getInventory());
				throwDown(scene, third, scene.at(2, 2, 3));
				giveToStand(fourth, 0, stand);
				container(level, chest).setItem(5, stand.getMainHandItem());
				stand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				giveToStand(fourth, 1, stand);

				helper.runAfterDelay(1, () -> goBack(scene, label(), () -> {
					requireBag(scene, "whoever ate bread and placed the boxes", first,
							Map.of(Items.BREAD, 5, Items.DIAMOND, 64, Items.RED_SHULKER_BOX, 2));
					requireBag(scene, "whoever put bread and iron into the chest", second,
							Map.of(Items.BREAD, 8, Items.IRON_INGOT, 2));
					requireBag(scene, "whoever threw the apples down", third, Map.of(Items.APPLE, 3));
					requireBag(scene, "the user of the Stand", fourth, Map.of(Items.GOLD_INGOT, 4));
					helper.assertTrue(ItemStack.matches(stand.getMainHandItem(), new ItemStack(Items.IRON_INGOT, 2)),
							"the Stand holds " + stand.getMainHandItem());
					helper.assertTrue(boxesOf(first).equals(List.of("one []", "other [16 minecraft:emerald]")),
							"the boxes hold " + boxesOf(first));
					helper.assertTrue(container(level, chest).isEmpty() && level.getBlockState(halfEmpty).isAir()
							&& level.getBlockState(untouched).isAir() && looseIn(scene, ItemEntity.class).isEmpty(),
							"the place is as it was; there lies " + looseIn(scene, ItemEntity.class));
					helper.succeed();
				}));
			});
		});
	}

	private static ServerPlayer stayer(WorldHistoryScene scene, double x, double z, ItemStack... has) {
		ServerPlayer player = scene.player(x, 2.0, z);
		player.setGameMode(GameType.SURVIVAL);
		for (int slot = 0; slot < has.length; slot++) {
			player.getInventory().setItem(slot, has[slot]);
		}
		return player;
	}

	private static ItemStack box(String name, Item item, int count) {
		ItemStack box = new ItemStack(Items.RED_SHULKER_BOX);
		box.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(item, count))));
		return box;
	}

	private static List<String> boxesOf(ServerPlayer player) {
		return player.getInventory().items.stream().filter(stack -> stack.is(Items.RED_SHULKER_BOX))
				.map(box -> box.getHoverName().getString() + " " + box.getOrDefault(DataComponents.CONTAINER,
						ItemContainerContents.EMPTY).nonEmptyStream().map(ItemStack::toString).toList()).sorted().toList();
	}

	private static void place(WorldHistoryScene scene, ServerPlayer player, int slot, BlockPos pos) {
		player.getInventory().selected = slot;
		BlockHitResult click = new BlockHitResult(pos.getBottomCenter(), Direction.UP, pos.below(), false);
		scene.helper.assertTrue(player.gameMode.useItemOn(player, scene.level, player.getMainHandItem(),
				InteractionHand.MAIN_HAND, click).consumesAction(), "Fixture: a block is placed at " + pos + ", where there is "
						+ scene.level.getBlockState(pos));
	}

	private static void throwDown(WorldHistoryScene scene, ServerPlayer player, BlockPos to) {
		ListTag picture = new ListTag();
		picture.add(player.getMainHandItem().save(scene.level.registryAccess()));
		player.getPersistentData().put(PICTURE, picture);
		goInside(player, to, () -> player.drop(true));
		List<ItemEntity> thrown = looseIn(scene, ItemEntity.class);
		scene.helper.assertTrue(thrown.size() == 1, "Fixture: one stack is thrown down: " + thrown);
		lie(thrown.getFirst(), to);
	}

	/** What somebody throws from outside has come in from there and stays, so they step in for it and out again. */
	static void goInside(ServerPlayer player, BlockPos at, Runnable work) {
		Vec3 outside = player.position();
		player.moveTo(at.getBottomCenter());
		work.run();
		player.moveTo(outside);
	}

	private static void lie(Entity entity, BlockPos at) {
		entity.setNoGravity(true);
		entity.setDeltaMovement(Vec3.ZERO);
		entity.setPos(at.getBottomCenter());
	}

	private static void giveToStand(ServerPlayer user, int slot, StandEntity stand) {
		user.getInventory().selected = slot;
		StandItemInput.handlePacket(StandItemInput.Action.SWAP_USER_AND_STAND, stand, user);
	}

	// ---- things from elsewhere

	// One goes back with the place and was far away in between. From there they have cobblestone and bread, and some of both
	// is in the chest of the place by now. The other one stays beside it. They have parted with the same: built with
	// cobblestone beside the place and eaten bread, and used up arrows just as many others went from the chest into the
	// barrel. All that is no concern of the place, and only the diamonds they have put into the chest are theirs again. The
	// data of a virus shows the arrow it came from, and that of a rock what fell out of its stone: neither is there.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "brought")
	public static void whatSomebodyBroughtIsTheirsWhoeverHasLostTheSame(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> bringThings(scene));
	}

	private static void bringThings(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 1);
		BlockPos barrel = scene.at(2, 2, 3);
		List<BlockPos> beside = List.of(scene.at(0, 2, 4), scene.at(0, 3, 4), scene.at(4, 2, 4), scene.at(4, 3, 4));
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		set(scene, barrel, Blocks.BARREL.defaultBlockState());
		fill(scene, chest, Items.ARROW, 6);
		ServerPlayer goer = stayer(scene, 2.5, 2.5);
		ServerPlayer stayer = stayer(scene, 0.5, 0.5, new ItemStack(Items.COBBLESTONE, 4), new ItemStack(Items.BREAD, 8),
				new ItemStack(Items.ARROW, 6), new ItemStack(Items.DIAMOND, 2));

		whenRemembered(scene, stayer, () -> {
			Vec3 inside = goer.position();
			goer.moveTo(inside.add(0.0, FAR_BLOCKS, 0.0));
			// the trail has looked at everybody in between
			helper.runAfterDelay(LONGEST_BEAT_TICKS + 1, () -> {
				goer.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE, 8));
				goer.getInventory().setItem(1, new ItemStack(Items.BREAD, 6));
				goer.moveTo(inside);
				beside.forEach(pos -> place(scene, stayer, 0, pos));
				stayer.getInventory().removeItem(1, 5);
				stayer.getInventory().removeItem(2, 6);
				move(container(level, chest), 0, 6, container(level, barrel));

				helper.runAfterDelay(LONGEST_BEAT_TICKS + 1, () -> {
					move(goer.getInventory(), 0, 5, container(level, chest));
					move(goer.getInventory(), 1, 2, container(level, chest));
					move(stayer.getInventory(), 3, 2, container(level, chest));
					helper.assertTrue(StandArrowItem.onPiercedByArrow(goer, new ItemStack(ModItems.STAND_ARROW.get()), level,
							Optional.empty()), "Fixture: an arrow gives somebody the virus");
					makeRock(scene, scene.at(3, 2, 2));

					helper.runAfterDelay(1, () -> goBack(scene, label(), () -> {
						requireBag(scene, "whoever brought cobblestone and bread", scene.online(goer.getUUID()),
								Map.of(Items.COBBLESTONE, 8, Items.BREAD, 6));
						requireBag(scene, "whoever stays", stayer, Map.of(Items.BREAD, 3, Items.DIAMOND, 2));
						List<Entity> there = looseIn(scene, Entity.class);
						helper.assertTrue(holds(level, chest, Items.ARROW, 6) && container(level, barrel).isEmpty()
								&& countOf(level, beside) == beside.size() && there.stream().allMatch(ServerPlayer.class::isInstance),
								"the place is as it was, and what was built beside it stands; there are " + there);
						helper.succeed();
					}));
				});
			});
		});
	}

	private static void makeRock(WorldHistoryScene scene, BlockPos at) {
		PrevBlockInfo stone = new PrevBlockInfo(at, Blocks.STONE.defaultBlockState(), List.of(new ItemStack(Items.COBBLESTONE)));
		AngeloRockEntity.turnIntoRock(scene.level, pig(scene.level, at.getBottomCenter()), at.getBottomCenter(), 0.0F, stone);
	}

	// Two go back with the place and were far away in between: one has left their pickaxe at home and taken another one, the
	// other one has brought theirs and exchanged it for the plain one in the chest. Somebody who stays has put iron into the
	// chest and taken it out again, and later as much came into it that nobody here has had. Whoever goes back has what they
	// brought, and the plain pickaxe and the iron that came last are in the chest.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "alike")
	public static void whatIsOnlyLikeSomethingIsNotTakenForIt(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> bringLikeThings(scene));
	}

	private static void bringLikeThings(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(2, 2, 1);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		fill(scene, chest, Items.DIAMOND_PICKAXE, 1);
		ServerPlayer changes = stayer(scene, 2.5, 2.5, pickaxe(scene, Enchantments.FORTUNE));
		ServerPlayer exchanges = stayer(scene, 3.5, 2.5);
		ServerPlayer stays = stayer(scene, 0.5, 0.5, new ItemStack(Items.IRON_INGOT, 10));

		whenRemembered(scene, stays, () -> {
			Vec3 up = new Vec3(0.0, FAR_BLOCKS, 0.0);
			List.of(changes, exchanges).forEach(player -> player.moveTo(player.position().add(up)));
			move(stays.getInventory(), 0, 10, container(level, chest));
			// the trail has looked at everybody in between
			helper.runAfterDelay(LONGEST_BEAT_TICKS + 1, () -> {
				changes.getInventory().setItem(0, pickaxe(scene, Enchantments.SILK_TOUCH));
				exchanges.getInventory().setItem(0, pickaxe(scene, Enchantments.EFFICIENCY));
				List.of(changes, exchanges).forEach(player -> player.moveTo(player.position().subtract(up)));
				move(container(level, chest), 1, 10, stays.getInventory());

				helper.runAfterDelay(LONGEST_BEAT_TICKS + 1, () -> {
					move(exchanges.getInventory(), 0, 1, container(level, chest));
					move(container(level, chest), 0, 1, exchanges.getInventory());
					container(level, chest).setItem(5, new ItemStack(Items.IRON_INGOT, 10));
					helper.assertTrue(pickaxesIn(exchanges.getInventory()).equals(List.of("[]"))
							&& pickaxesIn(container(level, chest)).equals(List.of("[minecraft:efficiency]")),
							"Fixture: two pickaxes are exchanged");

					helper.runAfterDelay(1, () -> goBack(scene, label(), () -> {
						List<String> both = pickaxesIn(scene.online(changes.getUUID()).getInventory());
						helper.assertTrue(both.equals(List.of("[minecraft:fortune]", "[minecraft:silk_touch]")),
								"whoever took another pickaxe at home has " + both);
						List<String> brought = pickaxesIn(scene.online(exchanges.getUUID()).getInventory());
						helper.assertTrue(brought.equals(List.of("[minecraft:efficiency]")),
								"whoever put theirs into the chest has " + brought);
						requireBag(scene, "whoever took their iron out again", stays, Map.of(Items.IRON_INGOT, 10));
						helper.assertTrue(pickaxesIn(container(level, chest)).equals(List.of("[]"))
								&& container(level, chest).countItem(Items.IRON_INGOT) == 10
								&& looseIn(scene, ItemEntity.class).isEmpty(), "in the chest are " + pickaxesIn(container(level, chest))
										+ " and " + container(level, chest).countItem(Items.IRON_INGOT) + " iron, there lies "
										+ looseIn(scene, ItemEntity.class));
						helper.succeed();
					}));
				});
			});
		});
	}

	private static ItemStack pickaxe(WorldHistoryScene scene, ResourceKey<Enchantment> enchantment) {
		ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
		pickaxe.enchant(scene.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), 1);
		return pickaxe;
	}

	/** By their enchantments. */
	private static List<String> pickaxesIn(Container holder) {
		return IntStream.range(0, holder.getContainerSize()).mapToObj(holder::getItem)
				.filter(stack -> stack.is(Items.DIAMOND_PICKAXE)).map(stack -> stack.getEnchantments().keySet().stream()
						.map(Holder::getRegisteredName).toList().toString()).sorted().toList();
	}

	// ---- what is left alone

	// Two chests with the same in them are broken. The ability leaves the cell of one as it is now: that chest and what was
	// in it still lie there afterwards, and of the other one nothing does.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "left_alone")
	public static void aBlockThatDoesNotComeBackStillLiesThere(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> breakTwoChests(scene));
	}

	private static void breakTwoChests(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos comesBack = scene.at(2, 2, 1);
		BlockPos leftAlone = scene.at(2, 2, 3);
		List<BlockPos> chests = List.of(comesBack, leftAlone);
		for (BlockPos chest : chests) {
			set(scene, chest, Blocks.CHEST.defaultBlockState());
			fill(scene, chest, Items.DIAMOND, 4);
		}
		AreaRules rules = new AreaRules() {
			@Override
			public boolean leavesBlock(ServerLevel level, BlockPos pos) {
				return pos.equals(leftAlone);
			}
		};
		whenRemembered(scene, stayer(scene, 0.5, 0.5), () -> {
			chests.forEach(chest -> level.destroyBlock(chest, true));
			looseIn(scene, ItemEntity.class).forEach(item -> lie(item, item.blockPosition()));

			helper.runAfterDelay(1, () -> goBack(scene, label(), rules, () -> {
				Map<Item, Integer> lying = looseIn(scene, ItemEntity.class).stream().map(ItemEntity::getItem)
						.collect(Collectors.toMap(ItemStack::getItem, ItemStack::getCount, Integer::sum));
				helper.assertTrue(lying.equals(Map.of(Items.CHEST, 1, Items.DIAMOND, 4)), "there lies " + lying);
				helper.assertTrue(holds(level, comesBack, Items.DIAMOND, 4) && level.getBlockState(leftAlone).isAir(),
						"there are " + level.getBlockState(comesBack) + " and " + level.getBlockState(leftAlone));
				helper.succeed();
			}));
		});
	}

	// ---- the write that gave it back is undone

	// Whoever writes stays beside the place. They have set a chest boat with emeralds down in it, built a column of three
	// and mined dirt; a friend has built one of the same stone, and somebody in the place has mined a diamond. With the write
	// everybody has their own again. They use one stone up and undo it: their boat and two of their stones stand where they
	// stood and are out of their bag. The friend's stones and the dirt are in the bags only, and the diamond is in its ore.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "undone")
	public static void theUndoGivesNothingASecondTime(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> buildAndMine(scene));
	}

	private static void buildAndMine(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos ore = scene.at(2, 2, 1);
		BlockPos dirt = scene.at(3, 4, 2);
		List<BlockPos> column = List.of(scene.at(1, 2, 1), scene.at(1, 3, 1), scene.at(1, 4, 1));
		List<BlockPos> ofTheFriend = List.of(scene.at(3, 2, 1), scene.at(3, 3, 1));
		set(scene, ore, Blocks.DIAMOND_ORE.defaultBlockState());
		set(scene, dirt, Blocks.DIRT.defaultBlockState());
		// a barrier of the test's own frame
		set(scene, column.getFirst(), Blocks.AIR.defaultBlockState());
		ServerPlayer writer = stayer(scene, 0.5, 0.5, new ItemStack(Items.COBBLESTONE, 3),
				new ItemStack(Items.OAK_CHEST_BOAT), new ItemStack(Items.EMERALD, 5));
		ServerPlayer friend = stayer(scene, 4.5, 0.5, new ItemStack(Items.COBBLESTONE, 2));
		ServerPlayer miner = stayer(scene, 2.5, 2.5, new ItemStack(Items.IRON_PICKAXE));
		AreaLabel write = labelOf(writer.getUUID());

		whenRemembered(scene, writer, () -> {
			ChestBoat boat = setDownBoat(scene, writer, 1, scene.at(2, 2, 3).getBottomCenter().add(0.0, 0.0, 0.2));
			move(writer.getInventory(), 2, 5, boat);
			column.forEach(pos -> place(scene, writer, 0, pos));
			ofTheFriend.forEach(pos -> place(scene, friend, 0, pos));
			mine(scene, writer, dirt);
			mine(scene, miner, ore);

			helper.runAfterDelay(1, () -> goBack(scene, write, () -> {
				Map<Item, Integer> ofFriend = Map.of(Items.COBBLESTONE, 2);
				Map<Item, Integer> ofMiner = Map.of(Items.IRON_PICKAXE, 1);
				requireBag(scene, "whoever wrote", writer,
						Map.of(Items.COBBLESTONE, 3, Items.OAK_CHEST_BOAT, 1, Items.EMERALD, 5, Items.DIRT, 1));
				requireBag(scene, "the friend", friend, ofFriend);
				requireBag(scene, "whoever mined the diamond", scene.online(miner.getUUID()), ofMiner);
				helper.assertTrue(level.getBlockState(ore).is(Blocks.DIAMOND_ORE) && level.getBlockState(dirt).is(Blocks.DIRT)
						&& countOf(level, column) == 0 && countOf(level, ofTheFriend) == 0
						&& level.getEntity(boat.getUUID()) == null, "the place is as it was");
				writer.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.COBBLESTONE), 1,
						writer.inventoryMenu.getCraftSlots());

				Supplier<AreaPlan> undo = () -> AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE);
				startAgain(scene, undo, () -> atSafePoint(scene, () -> {
					AreaWritten undone = undo.get().write(label());
					helper.assertTrue(undone.written(), "the write is undone: " + undone);
				}, () -> {
					requireBag(scene, "whoever wrote and undid it", writer, Map.of(Items.EMERALD, 5, Items.DIRT, 1));
					requireBag(scene, "the friend", friend, ofFriend);
					requireBag(scene, "whoever mined the diamond", scene.online(miner.getUUID()), ofMiner);
					helper.assertTrue(countOf(level, column) == 2 && countOf(level, ofTheFriend) == 0,
							"there stand " + countOf(level, column) + " of three and " + countOf(level, ofTheFriend) + " of the friend's");
					helper.assertTrue(level.getBlockState(ore).is(Blocks.DIAMOND_ORE) && level.getBlockState(dirt).isAir(),
							"there are " + level.getBlockState(ore) + " and " + level.getBlockState(dirt));
					helper.assertTrue(level.getEntity(boat.getUUID()) instanceof ChestBoat back && back.isEmpty()
							&& looseIn(scene, ItemEntity.class).isEmpty(), "there are " + looseIn(scene, Entity.class));
					helper.succeed();
				}));
			}));
		});
	}

	private static ChestBoat setDownBoat(WorldHistoryScene scene, ServerPlayer player, int slot, Vec3 at) {
		player.getInventory().selected = slot;
		player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
		scene.helper.assertTrue(player.gameMode.useItem(player, scene.level, player.getMainHandItem(), InteractionHand.MAIN_HAND)
				.consumesAction(), "Fixture: a boat is set down");
		return looseIn(scene, ChestBoat.class).getFirst();
	}

	/** Breaks a block and picks up what falls out of it. */
	private static void mine(WorldHistoryScene scene, ServerPlayer player, BlockPos pos) {
		scene.helper.assertTrue(player.gameMode.destroyBlock(pos), "Fixture: the block at " + pos + " is broken");
		List<ItemEntity> fallen = looseIn(scene, ItemEntity.class);
		scene.helper.assertTrue(fallen.size() == 1, "Fixture: one thing falls out of it: " + fallen);
		fallen.getFirst().setNoPickUpDelay();
		fallen.getFirst().playerTouch(player);
		scene.helper.assertTrue(!fallen.getFirst().isAlive(), "Fixture: it is picked up");
	}

	private static long countOf(ServerLevel level, List<BlockPos> stones) {
		return stones.stream().filter(pos -> level.getBlockState(pos).is(Blocks.COBBLESTONE)).count();
	}

	// ---- things that were given life

	// Two users of Gold Experience: one goes back with the place, the other one stays beside it. At the moment gold that lay
	// there is a chicken of the first, a nugget out of the hand of the second is another one, and a pig is gone. Since then
	// the gold is itself again, the other chicken has walked on, the second user has been inside and made one more there, and
	// is about to make one of a boat with a chest, and the pig was put back by somebody who keeps copies. With the write the
	// two chickens are there, and still their makers' work; the nugget is back in the bag, and the boat stands there with all
	// that was in it.
	@GameTest(template = "empty", timeoutTicks = 3 * WAIT_TICKS, batch = BATCH + "lifeforms")
	public static void whatWasGivenLifeIsThereOnce(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> giveLife(scene));
	}

	private static void giveLife(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		Maker goer = new Maker(scene, 2.5, 2.5);
		Maker stayer = new Maker(scene, 0.5, 0.5);
		helper.onEachTick(() -> List.of(goer, stayer).forEach(Maker::tick));
		stayer.player().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_NUGGET, 2));
		ItemEntity gold = new ItemEntity(level, 0.0, 0.0, 0.0, new ItemStack(Items.GOLD_NUGGET, 3), 0.0, 0.0, 0.0);
		lie(gold, scene.at(3, 2, 2));
		level.addFreshEntity(gold);
		ChestBoat boat = EntityType.CHEST_BOAT.create(level);
		boat.setItem(0, new ItemStack(Items.DIAMOND, 5));
		lie(boat, scene.at(2, 2, 0));
		level.addFreshEntity(boat);
		Pig gone = pig(level, scene.at(2, 2, 4).getBottomCenter());
		EntityCopy copy = WorldCopies.takeEntity(gone);
		WorldCopies.takeOut(gone);
		UUID ofGold = goer.giveLife(new ActionTarget(gold), scene.at(3, 2, 2));
		UUID ofTheHand = stayer.giveLife(ActionTarget.EMPTY, scene.at(1, 2, 3));

		scene.when(() -> areBorn(level, ofGold, ofTheHand), WAIT_TICKS, "two chickens are born", () ->
				whenRemembered(scene, goer.player(), () -> {
					UUID another = stayer.giveLife(ActionTarget.EMPTY, scene.at(1, 2, 2));
					goer.takeLifeBack(ofGold);
					level.getEntity(ofTheHand).setPos(scene.at(3, 2, 3).getBottomCenter());
					Entity putBack = WorldCopies.makeEntity(level, copy, ProofItems.STAY).entity();
					helper.assertTrue(WorldCopies.addEntity(putBack), "Fixture: the pig is put back");

					scene.when(() -> areBorn(level, another) && !looseIn(scene, ItemEntity.class).isEmpty(), WAIT_TICKS,
							"one more is born, and the gold lies there", () -> {
						stayer.giveLife(new ActionTarget(boat), scene.at(2, 2, 0));
						List<ItemEntity> lying = looseIn(scene, ItemEntity.class);
						helper.assertTrue(!boat.isAlive() && lying.size() == 1 && lying.getFirst().getItem().is(Items.GOLD_NUGGET),
								"nothing falls out of a boat that is given life; there lies " + lying);
						helper.runAfterDelay(2, () -> goBack(scene, label(), () -> helper.runAfterDelay(3, () -> {
							requireLives(scene, Set.of(ofGold, ofTheHand));
							helper.assertTrue(level.getEntity(boat.getUUID()) instanceof ChestBoat back
									&& ItemStack.matches(back.getItem(0), new ItemStack(Items.DIAMOND, 5)),
									"the boat is back with all that was in it: " + level.getEntity(boat.getUUID()));
							requireBag(scene, "whoever stays", stayer.player(), Map.of(Items.IRON_NUGGET, 1));
							requireBag(scene, "whoever goes back", goer.player(), Map.of());
							stayer.requireOnlyWork(ofTheHand);
							goer.requireOnlyWork(ofGold);
							helper.succeed();
						})));
					});
				}));
	}

	private static boolean areBorn(ServerLevel level, UUID... chickens) {
		return Arrays.stream(chickens).allMatch(id -> level.getEntity(id) instanceof Chicken chicken && chicken.isAlive());
	}

	private static void requireLives(WorldHistoryScene scene, Set<UUID> chickens) {
		Set<UUID> there = looseIn(scene, Entity.class).stream()
				.filter(entity -> !(entity instanceof ServerPlayer) && !(entity instanceof ChestBoat)).map(Entity::getUUID)
				.collect(Collectors.toSet());
		scene.helper.assertTrue(there.equals(chickens), "there should be only " + chickens + ", there are "
				+ looseIn(scene, Entity.class));
	}

	static final class Maker {
		private static final String CHICKEN = "minecraft:chicken";

		private final WorldHistoryScene scene;
		private final UUID id;

		Maker(WorldHistoryScene scene, double x, double z) {
			this.scene = scene;
			ServerPlayer player = stayer(scene, x, z);
			id = player.getUUID();
			StandPower power = PowerClass.STAND.attachGet(player);
			power.setStand(ModStands.GOLD_EXPERIENCE.get());
			power.setStamina(power.getMaxStamina());
			GoldExperienceLifeformState.get(player).learnLifeformsForEntity(EntityType.CHICKEN.create(scene.level), scene.level);
		}

		ServerPlayer player() {
			return scene.online(id);
		}

		/** The game ticks what a user's Stand does with its user, and nobody's connection ticks those of a scene. */
		void tick() {
			StandPower.get(player()).userStandEffects.tick();
		}

		List<GECreatedLifeformEffect> work() {
			return StandPower.get(player()).userStandEffects
					.getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get()).toList();
		}

		void press(String ability, FriendlyByteBuf input) {
			try {
				StandPower.get(player()).getAbility(ability).onClick(scene.level, player(), input);
			}
			finally {
				input.release();
			}
		}

		/**
		 * @param source empty for what they have in their other hand
		 * @return who begins to form at that place
		 */
		UUID giveLife(ActionTarget source, BlockPos at) {
			return giveLife(source, at, null);
		}

		UUID giveLife(ActionTarget source, BlockPos at, UUID tracker) {
			int before = work().size();
			LivingComponentAction.getComponent(player()).entityAim.setTarget(source);
			FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
			input.writeBoolean(true).writeUtf(CHICKEN).writeBoolean(tracker != null);
			if (tracker != null) input.writeUUID(tracker);
			// what forms out of a hand begins in front of them, or where they stand if they look down
			player().setXRot(90.0F);
			goInside(player(), at, () -> press("create_lifeform", input));
			scene.helper.assertTrue(work().size() == before + 1, "Fixture: something is given life");
			GETransformationEntity body = (GETransformationEntity) work().getLast().getTarget();
			lie(body, at);
			Chicken chicken = (Chicken) body.getTransformationTarget();
			chicken.setNoAi(true);
			chicken.setNoGravity(true);
			return chicken.getUUID();
		}

		void takeLifeBack(UUID lifeform) {
			GECreatedLifeformEffect record = work().stream().filter(work -> lifeform.equals(work.getTargetUUID())).findFirst()
					.orElseThrow();
			press("revert_lifeform", new FriendlyByteBuf(Unpooled.buffer()).writeVarInt(record.getId()));
		}

		private void requireOnlyWork(UUID lifeform) {
			List<GECreatedLifeformEffect> work = work();
			scene.helper.assertTrue(work.size() == 1 && work.getFirst().getTarget() == scene.level.getEntity(lifeform)
					&& scene.level.getEntity(lifeform) != null, lifeform + " should be their only work, there are "
							+ work.stream().map(record -> record.getTargetUUID() + " " + record.getTarget()).toList());
		}
	}
}
