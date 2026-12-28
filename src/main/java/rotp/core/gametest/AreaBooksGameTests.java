package rotp.core.gametest;

import static rotp.core.gametest.AreaHistoryGameTests.WAIT_TICKS;
import static rotp.core.gametest.AreaHistoryGameTests.atSafePoint;
import static rotp.core.gametest.AreaHistoryGameTests.container;
import static rotp.core.gametest.AreaHistoryGameTests.fill;
import static rotp.core.gametest.AreaHistoryGameTests.holds;
import static rotp.core.gametest.AreaHistoryGameTests.label;
import static rotp.core.gametest.AreaHistoryGameTests.set;
import static rotp.core.gametest.AreaMomentGameTests.anySlot;
import static rotp.core.gametest.AreaMomentGameTests.move;
import static rotp.core.gametest.AreaMomentGameTests.shapeOf;
import static rotp.core.gametest.AreaMomentGameTests.whenRemembered;
import static rotp.core.gametest.AreaOwnersGameTests.FAR_BLOCKS;
import static rotp.core.gametest.AreaOwnersGameTests.goInside;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Stream;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaHistoryGameTests.Picture;
import rotp.core.subsystems.history.image.EntityImages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Whose something is when a place goes back to a moment, and where somebody is who was or is in something else: nobody who
 * stays loses what they had put into the place, and everybody is there once.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaBooksGameTests {
	private static final String BATCH = "jojo_ripples_area_books_";

	private AreaBooksGameTests() {}

	/** The place goes back to the first moment that is known of it. That is taken back whole, and it goes back again. */
	private static void goBack(WorldHistoryScene scene, Runnable then) {
		atSafePoint(scene, () -> {
			Picture before = Picture.of(scene);
			int ago = AreaHistory.rememberedTicks(scene.level, shapeOf(scene));
			AreaLabel write = label();
			AreaWritten written = AreaHistory.planMoment(scene.level, shapeOf(scene), ago, AreaRules.NONE).write(write);
			scene.helper.assertTrue(written.written() && AreaHistory.takeBack(scene.server, write.id()),
					"the place goes back, and that is taken back: " + written);
			before.requireSame(scene.helper, Picture.of(scene), "after the write was taken back");
			written = AreaHistory.planMoment(scene.level, shapeOf(scene), ago, AreaRules.NONE).write(label());
			scene.helper.assertTrue(written.written(), "and it can be written again: " + written);
		}, then);
	}

	// ---- things

	// Some seconds of three people at one place by one fixed seed: stacks wander between its containers, a chest beside it,
	// bags and the ground, planks are made, placed and mined. Two of them stand beside the place and stay; the third goes
	// back with it and was away in between. So much happens in every second that nobody can tell whose each stack is. But the
	// place and the third have what they had, from the others nothing is taken, nothing is lost that anybody had, and what
	// comes on top for somebody was in the place.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "things")
	public static void nothingIsLostWhereThreeShareAPlace(GameTestHelper helper) {
		live(helper, Life.BUSY);
	}

	// The same life, but between any two things that happen there is a look, so that it is known whose each thing is, and
	// nobody hands anybody anything beside the place. Everything of the two who stay that went with the place is theirs
	// again, nothing is lost that anybody had, and of the wood there is as much as before and what the two have made.
	@GameTest(template = "empty", timeoutTicks = 4 * WAIT_TICKS, batch = BATCH + "one_by_one")
	public static void whoStaysHasTheirOwnAgainThatWentThroughThePlace(GameTestHelper helper) {
		live(helper, Life.ONE_BY_ONE);
	}

	private static void live(GameTestHelper helper, Life life) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> new SharedPlace(scene, life).begin());
	}

	private enum Life {
		BUSY, ONE_BY_ONE
	}

	private enum Holder {
		CHEST, BARREL, BLOCKS, FLOOR, GOER, CHEST_OUTSIDE, FLOOR_OUTSIDE, ONE_STAYER, OTHER_STAYER;

		static final List<Holder> PLAYERS = List.of(GOER, ONE_STAYER, OTHER_STAYER);
		static final List<Holder> BOXES = List.of(CHEST, BARREL, CHEST_OUTSIDE);

		boolean goesBack() {
			return compareTo(GOER) <= 0;
		}

		boolean stays() {
			return this == ONE_STAYER || this == OTHER_STAYER;
		}
	}

	/** How many of each there are and with whom, by name; what has no name goes by its item. */
	private record Count(Map<Holder, Map<String, Integer>> byHolder) {
		private Count() {
			this(new EnumMap<>(Holder.class));
		}

		private void add(Holder holder, ItemStack stack) {
			if (!stack.isEmpty()) {
				Component name = stack.get(DataComponents.CUSTOM_NAME);
				add(holder, name != null ? name.getString() : nameOf(stack.getItem()), stack.getCount());
			}
		}

		private void add(Holder holder, String what, int count) {
			byHolder.computeIfAbsent(holder, key -> new HashMap<>()).merge(what, count, Integer::sum);
		}

		private int of(Holder holder, String what) {
			return byHolder.getOrDefault(holder, Map.of()).getOrDefault(what, 0);
		}

		private int all(String what) {
			return Arrays.stream(Holder.values()).mapToInt(holder -> of(holder, what)).sum();
		}

		private int inThePlace(String what) {
			return Arrays.stream(Holder.values()).filter(Holder::goesBack).mapToInt(holder -> of(holder, what)).sum();
		}

		private String told(String what) {
			return Arrays.stream(Holder.values()).filter(holder -> of(holder, what) > 0)
					.map(holder -> holder + " " + of(holder, what)).toList().toString();
		}
	}

	private static String nameOf(Item item) {
		return item.toString();
	}

	private static final class SharedPlace {
		private static final int LIFE_TICKS = 75;
		private static final int ACTIONS_PER_TICK = 4;
		private static final int LEAVES_AT_TICK = 15;
		private static final int RETURNS_AT_TICK = 60;
		/** With whoever goes back, so many times a second the trail looks at a place where one thing happens after the other. */
		private static final int BYSTANDERS = 9;
		private static final int POINTS_EARNED_ELSEWHERE = 7;
		private static final int PLANKS_FROM_A_LOG = 4;
		private static final String PLANKS = nameOf(Items.OAK_PLANKS);
		private static final String LOGS = nameOf(Items.OAK_LOG);
		private static final String BEAMS = "named planks";

		private final WorldHistoryScene scene;
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final AreaShape shape;
		private final Life life;
		private final Random random = new Random(775L);
		private final Map<Holder, BlockPos> boxes;
		private final Map<Holder, UUID> players;
		/** Where blocks are placed and mined. */
		private final List<BlockPos> building;
		/** Where dropped items come to lie. */
		private final List<Vec3> ground;
		/** Whose contents wander about. */
		private final List<Holder> inUse;
		/** A light that is another with everything that happens: nothing else tells that the trail has looked. */
		private final BlockPos clock;
		/** Paper with a name on it: who or what had all of it at the moment. */
		private final Map<String, Holder> pieces = new LinkedHashMap<>();
		/** How many logs somebody has made into planks. */
		private final Map<Holder, Integer> logsUsed = new EnumMap<>(Holder.class);

		private SharedPlace(WorldHistoryScene scene, Life life) {
			this.scene = scene;
			this.life = life;
			this.helper = scene.helper;
			this.level = scene.level;
			this.shape = shapeOf(scene);
			scene.floor(2);
			boxes = Map.of(Holder.CHEST, scene.at(1, 2, 1), Holder.BARREL, scene.at(3, 2, 1),
					Holder.CHEST_OUTSIDE, scene.at(0, 2, 4));
			boxes.forEach((holder, pos) -> set(scene, pos, (holder == Holder.BARREL ? Blocks.BARREL : Blocks.CHEST)
					.defaultBlockState()));
			players = Map.of(Holder.GOER, player(2.5, 2.5), Holder.ONE_STAYER, player(0.5, 0.5),
					Holder.OTHER_STAYER, player(4.5, 0.5));
			building = List.of(scene.at(1, 2, 3), scene.at(2, 2, 3), scene.at(3, 2, 3), scene.at(2, 2, 4), scene.at(4, 2, 2));
			building.subList(0, 2).forEach(pos -> set(scene, pos, Blocks.OAK_PLANKS.defaultBlockState()));
			boolean isOnlyInside = life == Life.ONE_BY_ONE;
			ground = Stream.of(scene.at(1, 2, 2), scene.at(3, 2, 2), scene.at(0, 2, 3)).limit(isOnlyInside ? 2 : 3)
					.map(BlockPos::getBottomCenter).toList();
			inUse = isOnlyInside ? List.of(Holder.CHEST, Holder.BARREL) : Holder.BOXES;
			clock = scene.at(2, 4, 2);
			if (life != Life.BUSY) {
				set(scene, clock, Blocks.LIGHT.defaultBlockState());
			}
			for (Holder holder : Holder.values()) {
				if (Holder.PLAYERS.contains(holder) || Holder.BOXES.contains(holder)) {
					for (String piece : List.of(holder + " a", holder + " b")) {
						pieces.put(piece, holder);
						give(holder, named(Items.PAPER, piece, 16));
					}
				}
				if (Holder.PLAYERS.contains(holder) || holder == Holder.CHEST) {
					give(holder, new ItemStack(Items.OAK_LOG, 6));
					give(holder, new ItemStack(Items.OAK_PLANKS, 9));
				}
				if (holder.stays()) {
					give(holder, named(Items.OAK_PLANKS, BEAMS, 8));
				}
			}
		}

		private UUID player(double x, double z) {
			ServerPlayer player = scene.player(x, 2.0, z);
			player.setGameMode(GameType.SURVIVAL);
			return player.getUUID();
		}

		private static ItemStack named(Item item, String name, int count) {
			ItemStack stack = new ItemStack(item, count);
			stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
			return stack;
		}

		private void give(Holder holder, ItemStack stack) {
			helper.assertTrue(HopperBlockEntity.addItem(null, contentsOf(holder), stack, null).isEmpty(), "Fixture: room for all");
		}

		private ServerPlayer online(Holder player) {
			return scene.online(players.get(player));
		}

		private Container contentsOf(Holder holder) {
			return boxes.containsKey(holder) ? container(level, boxes.get(holder)) : online(holder).getInventory();
		}

		/** In the order they were dropped: the level's own order depends on where the test stands. */
		private List<ItemEntity> lying() {
			return looseIn(scene, ItemEntity.class).stream().sorted(Comparator.comparingInt(Entity::getId)).toList();
		}

		private Count count() {
			Count count = new Count();
			Stream.concat(boxes.keySet().stream(), players.keySet().stream()).forEach(holder -> {
				Container contents = contentsOf(holder);
				for (int slot = 0; slot < contents.getContainerSize(); slot++) {
					count.add(holder, contents.getItem(slot));
				}
			});
			building.forEach(pos -> count.add(Holder.BLOCKS, new ItemStack(level.getBlockState(pos).getBlock())));
			lying().forEach(item -> count.add(shape.contains(item.blockPosition()) ? Holder.FLOOR : Holder.FLOOR_OUTSIDE,
					item.getItem()));
			return count;
		}

		private void begin() {
			List<ServerPlayer> around = new ArrayList<>(List.of(online(Holder.GOER)));
			for (int number = 0; life != Life.BUSY && number < BYSTANDERS; number++) {
				around.add(scene.player(2.5, 2.0 + FAR_BLOCKS, 2.5));
			}
			whenRemembered(scene, around, AreaMemory.MAX_TICKS, () -> {
				Count then = count();
				long beganAt = level.getGameTime();
				live(0, () -> {
					helper.assertTrue(AreaHistory.rememberedTicks(level, shape) >= level.getGameTime() - beganAt,
							"Fixture: it is still known how it began");
					Count now = count();
					requireThatMuchHappened(then, now);
					goBack(scene, () -> {
						if (life == Life.BUSY) {
							check(then, now, count());
						}
						else {
							checkExactly(then, now, count());
						}
						helper.succeed();
					});
				});
			});
		}

		// ---- its life

		private void live(int age, Runnable then) {
			if (age == LIFE_TICKS) {
				then.run();
				return;
			}
			if (age == LEAVES_AT_TICK) {
				goTo(4.5, 4.5);
				online(Holder.GOER).giveExperiencePoints(POINTS_EARNED_ELSEWHERE);
			}
			if (age == RETURNS_AT_TICK) {
				goTo(2.5, 2.5);
			}
			if (life != Life.BUSY) {
				actOneByOne(ACTIONS_PER_TICK, () -> live(age + 1, then));
				return;
			}
			for (int action = 0; action < ACTIONS_PER_TICK; action++) {
				act();
			}
			helper.runAfterDelay(1, () -> live(age + 1, then));
		}

		private void actOneByOne(int times, Runnable then) {
			if (times == 0) {
				then.run();
				return;
			}
			act();
			// how long it takes until the next look must make no difference to what happens
			lying().forEach(ItemEntity::setNeverPickUp);
			level.setBlockAndUpdate(clock, level.getBlockState(clock).cycle(LightBlock.LEVEL));
			scene.when(() -> AreaHistory.planMoment(level, shape, 0, AreaRules.NONE).counts().blocksChanged() == 0, WAIT_TICKS,
					"the trail looks at the place", () -> actOneByOne(times - 1, then));
		}

		private void goTo(double x, double z) {
			Vec3 spot = Vec3.atLowerCornerOf(scene.at(0, 2, 0)).add(x, 0.0, z);
			online(Holder.GOER).teleportTo(level, spot.x, spot.y, spot.z, 0.0F, 0.0F);
		}

		private void act() {
			Holder player = anyOf(Holder.PLAYERS);
			switch (random.nextInt(10)) {
				case 0, 1, 2, 3 -> moveStack(player, anyOf(inUse));
				case 4 -> toss(online(player));
				case 5, 6 -> pickUp(online(player));
				case 7, 8 -> build(online(player), anyOf(building));
				default -> makePlanks(player);
			}
		}

		private <T> T anyOf(List<T> all) {
			return all.get(random.nextInt(all.size()));
		}

		private void moveStack(Holder player, Holder box) {
			boolean isTaken = random.nextBoolean();
			Container from = contentsOf(isTaken ? box : player);
			int slot = anySlot(from, random);
			if (slot >= 0) {
				move(from, slot, 1 + random.nextInt(from.getItem(slot).getCount()), contentsOf(isTaken ? player : box));
			}
		}

		private void takeInHand(ServerPlayer player, int slot) {
			Inventory bag = player.getInventory();
			if (Inventory.isHotbarSlot(slot)) {
				bag.selected = slot;
			}
			else {
				bag.pickSlot(slot);
			}
		}

		private void toss(ServerPlayer player) {
			int slot = anySlot(player.getInventory(), random);
			if (slot >= 0) {
				takeInHand(player, slot);
				boolean isAll = random.nextBoolean();
				if (life == Life.ONE_BY_ONE) {
					goInside(player, scene.at(2, 2, 2), () -> player.drop(isAll));
				}
				else {
					player.drop(isAll);
				}
				comeToLie();
			}
		}

		private void comeToLie() {
			for (ItemEntity item : lying()) {
				if (!item.isNoGravity()) {
					item.setNoGravity(true);
					item.setDeltaMovement(Vec3.ZERO);
					item.setPos(anyOf(ground));
				}
			}
		}

		private void pickUp(ServerPlayer player) {
			List<ItemEntity> lying = lying();
			if (!lying.isEmpty()) {
				ItemEntity item = anyOf(lying);
				item.setNoPickUpDelay();
				item.playerTouch(player);
			}
		}

		private void build(ServerPlayer player, BlockPos pos) {
			if (!level.getBlockState(pos).isAir()) {
				helper.assertTrue(player.gameMode.destroyBlock(pos), "Fixture: a block is mined");
				comeToLie();
				return;
			}
			int slot = anySlot(player.getInventory(), stack -> stack.is(Items.OAK_PLANKS), random);
			if (slot >= 0) {
				takeInHand(player, slot);
				BlockHitResult click = new BlockHitResult(pos.getBottomCenter(), Direction.UP, pos.below(), false);
				helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
						click).consumesAction(), "Fixture: a block is placed");
			}
		}

		private void makePlanks(Holder player) {
			Inventory bag = online(player).getInventory();
			int slot = anySlot(bag, stack -> stack.is(Items.OAK_LOG), random);
			if (slot >= 0) {
				ItemStack logs = bag.removeItem(slot, 1 + random.nextInt(2));
				logsUsed.merge(player, logs.getCount(), Integer::sum);
				online(player).inventoryMenu.getCraftSlots().setItem(0, logs);
				online(player).inventoryMenu.clicked(0, 0, ClickType.QUICK_MOVE, online(player));
				helper.assertTrue(logs.isEmpty(), "Fixture: the logs are made into planks");
			}
		}

		private int logsUsedBy(Holder... who) {
			return Arrays.stream(who).mapToInt(player -> logsUsed.getOrDefault(player, 0)).sum();
		}

		// ---- the books

		private void requireThatMuchHappened(Count then, Count now) {
			List<String> missing = new ArrayList<>();
			for (Holder origin : List.of(Holder.CHEST, Holder.ONE_STAYER, Holder.OTHER_STAYER, Holder.CHEST_OUTSIDE)) {
				boolean isUsed = !Holder.BOXES.contains(origin) || inUse.contains(origin);
				if (isUsed && pieces.entrySet().stream().noneMatch(piece -> piece.getValue() == origin
						&& now.inThePlace(piece.getKey()) != then.inThePlace(piece.getKey()))) {
					missing.add("nothing of " + origin + " has crossed the border");
				}
			}
			if (now.all(BEAMS) == then.all(BEAMS) || logsUsedBy(Holder.GOER) == 0
					|| logsUsedBy(Holder.ONE_STAYER, Holder.OTHER_STAYER) == 0) {
				missing.add("too little was built");
			}
			helper.assertTrue(missing.isEmpty(), "Fixture: " + missing);
		}

		private void check(Count then, Count now, Count after) {
			// the planks whoever goes back has made go with them, and the logs they made them of are theirs again
			Count unmade = new Count();
			now.byHolder().forEach((holder, counts) -> counts.forEach((what, count) -> unmade.add(holder, what, count)));
			unmade.add(Holder.GOER, LOGS, logsUsedBy(Holder.GOER));
			unmade.add(Holder.GOER, PLANKS, -PLANKS_FROM_A_LOG * logsUsedBy(Holder.GOER));

			// planks with a name are there without it once they were placed
			List<List<String>> sorts = new ArrayList<>(List.of(List.of(LOGS, PLANKS, BEAMS)));
			pieces.keySet().forEach(piece -> sorts.add(List.of(piece)));
			List<String> wrong = new ArrayList<>();
			for (List<String> sort : sorts) {
				int wereHere = sort.stream().mapToInt(what -> Math.max(now.inThePlace(what), unmade.inThePlace(what))).sum();
				boolean isRight = worthOfAll(sort, after) >= worthOfAll(sort, now) && sort.stream().allMatch(what ->
						Arrays.stream(Holder.values()).allMatch(holder -> isRight(holder, then.of(holder, what),
								unmade.of(holder, what), after.of(holder, what), wereHere)));
				if (!isRight) {
					sort.forEach(what -> wrong.add(what + ": then " + then.told(what) + ", now " + now.told(what) + ", after "
							+ after.told(what)));
				}
			}
			helper.assertTrue(wrong.isEmpty(), "logs used " + logsUsed + "; " + String.join("; ", wrong));
			helper.assertTrue(online(Holder.GOER).totalExperience == POINTS_EARNED_ELSEWHERE,
					"what was earned elsewhere is kept: " + online(Holder.GOER).totalExperience);
		}

		private void checkExactly(Count then, Count now, Count after) {
			List<String> wrong = new ArrayList<>();
			pieces.forEach((piece, origin) -> {
				int more = now.inThePlace(piece) - then.inThePlace(piece);
				boolean isRight = after.all(piece) == now.all(piece) + Math.max(0, -more)
						&& (!origin.stays() || after.of(origin, piece) == now.of(origin, piece) + Math.max(0, more))
						&& staysWhereItIs(piece, now, after) && isAsThen(piece, then, after, origin == Holder.CHEST_OUTSIDE);
				note(isRight, piece, then, now, after, wrong);
			});
			int byStayers = logsUsedBy(Holder.ONE_STAYER, Holder.OTHER_STAYER);
			boolean noPlanksLost = after.all(PLANKS) + after.all(BEAMS)
					>= then.all(PLANKS) + then.all(BEAMS) + PLANKS_FROM_A_LOG * byStayers;
			for (String wood : List.of(PLANKS, BEAMS, LOGS)) {
				boolean isRight = wood.equals(LOGS) ? after.all(LOGS) >= then.all(LOGS) - byStayers : noPlanksLost;
				for (Holder stayer : List.of(Holder.ONE_STAYER, Holder.OTHER_STAYER)) {
					int made = logsUsedBy(stayer) * (wood.equals(PLANKS) ? PLANKS_FROM_A_LOG : wood.equals(LOGS) ? -1 : 0);
					isRight &= after.of(stayer, wood) <= Math.max(now.of(stayer, wood), then.of(stayer, wood) + made);
				}
				note(isRight && staysWhereItIs(wood, now, after) && isAsThen(wood, then, after, false), wood, then, now, after,
						wrong);
			}
			helper.assertTrue(wrong.isEmpty(), "logs used " + logsUsed + "; " + String.join("; ", wrong));
			helper.assertTrue(online(Holder.GOER).totalExperience == POINTS_EARNED_ELSEWHERE,
					"what was earned elsewhere is kept: " + online(Holder.GOER).totalExperience);
		}

		/** Nothing is taken from where the write does not reach. */
		private static boolean staysWhereItIs(String what, Count now, Count after) {
			return Arrays.stream(Holder.values()).filter(holder -> !holder.goesBack()).allMatch(holder -> holder.stays()
					? after.of(holder, what) >= now.of(holder, what) : after.of(holder, what) == now.of(holder, what));
		}

		/** @param comesOnTop whether it was nobody's here and stays with whoever has it now */
		private static boolean isAsThen(String what, Count then, Count after, boolean comesOnTop) {
			return Arrays.stream(Holder.values()).filter(Holder::goesBack).allMatch(holder -> comesOnTop
					? after.of(holder, what) >= then.of(holder, what) : after.of(holder, what) == then.of(holder, what));
		}

		private static void note(boolean isRight, String what, Count then, Count now, Count after, List<String> wrong) {
			if (!isRight) {
				wrong.add(what + ": then " + then.told(what) + ", now " + now.told(what) + ", after " + after.told(what));
			}
		}

		/** A log is as much as the planks that can be made of it. */
		private static int worthOfAll(List<String> sort, Count count) {
			return sort.stream().mapToInt(what -> count.all(what) * (what.equals(LOGS) ? PLANKS_FROM_A_LOG : 1)).sum();
		}

		/** @param wereHere how many the place had, and whoever goes back with it; nobody is handed more than that */
		private static boolean isRight(Holder holder, int then, int now, int after, int wereHere) {
			int atLeast = holder.goesBack() ? then : now;
			int atMost = (holder.goesBack() ? Math.max(then, now) : now) + (Holder.PLAYERS.contains(holder) ? wereHere : 0);
			return atLeast <= after && after <= atMost;
		}
	}

	// ---- creatures that are in something else

	// A pet on a shoulder is a part of the player and no creature of the place. One leaves the shoulder of somebody who has
	// come in and stays, one gets onto it, and one leaves the shoulder of somebody who goes back: the first stays loose, the
	// second stays on the shoulder, the third sits where it sat.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "shoulders")
	public static void aPetStaysWithWhoeverStays(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> movePets(scene));
	}

	private static void movePets(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		ServerPlayer goer = scene.player(2.5, 2.0, 2.5);
		ServerPlayer stayer = scene.player(0.5, 2.0, 0.5);
		UUID goerId = goer.getUUID();
		Parrot ofTheGoer = still(level, EntityType.PARROT, scene.at(1, 2, 2));
		Parrot ofTheStayer = still(level, EntityType.PARROT, scene.at(0, 2, 1));
		Parrot loose = still(level, EntityType.PARROT, scene.at(2, 2, 3));
		getOnShoulder(helper, ofTheGoer, goer);
		getOnShoulder(helper, ofTheStayer, stayer);
		// a pet stays on a shoulder for its first second whatever happens
		long mayLeaveAt = level.getGameTime() + 22L;
		whenRemembered(scene, goer, () -> scene.when(() -> level.getGameTime() >= mayLeaveAt, WAIT_TICKS, "pets may leave", () -> {
			Vec3 inside = scene.at(3, 2, 2).getBottomCenter();
			stayer.teleportTo(level, inside.x, inside.y, inside.z, 0.0F, 0.0F);
			stayer.hurt(level.damageSources().genericKill(), 1.0F);
			goer.hurt(level.damageSources().genericKill(), 1.0F);
			getOnShoulder(helper, loose, stayer);
			helper.assertTrue(looseIn(scene, Parrot.class).size() == 2, "Fixture: two pets have left their shoulders");

			// they have all their attributes only once they have ticked
			helper.runAfterDelay(1, () -> goBack(scene, () -> {
				List<UUID> looseNow = looseIn(scene, Parrot.class).stream().map(Entity::getUUID).toList();
				helper.assertTrue(looseNow.equals(List.of(ofTheStayer.getUUID())), "loose is " + looseNow);
				helper.assertTrue(onShouldersOf(stayer).equals(List.of(loose.getUUID())),
						"whoever stays carries " + onShouldersOf(stayer));
				helper.assertTrue(onShouldersOf(scene.online(goerId)).equals(List.of(ofTheGoer.getUUID())),
						"whoever goes back carries " + onShouldersOf(scene.online(goerId)));
				helper.succeed();
			}));
		}));
	}

	private static <T extends Mob> T still(ServerLevel level, EntityType<T> type, BlockPos pos) {
		T mob = type.create(level);
		mob.setPos(pos.getBottomCenter());
		mob.setNoAi(true);
		mob.setNoGravity(true);
		level.addFreshEntity(mob);
		return mob;
	}

	static <T extends Entity> List<T> looseIn(WorldHistoryScene scene, Class<T> type) {
		return scene.level.getEntitiesOfClass(type, Picture.area(scene), Entity::isAlive);
	}

	private static void getOnShoulder(GameTestHelper helper, Parrot parrot, ServerPlayer player) {
		player.setOnGround(true);
		helper.assertTrue(parrot.setEntityOnShoulder(player), "Fixture: a pet gets onto a shoulder");
	}

	private static List<UUID> onShouldersOf(ServerPlayer player) {
		return Stream.of(player.getShoulderEntityLeft(), player.getShoulderEntityRight()).map(EntityImages::uuidOf)
				.filter(Objects::nonNull).toList();
	}

	// A bee is no creature while it is in a hive. One leaves a hive of the place and flies over the border, and one from
	// beyond it flies in: that one stays in the hive, for there is room. The three of a full hive come out and another one
	// flies in: they are in it again, and the other one is let out in front of it.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "hives")
	public static void aBeeIsEitherInAHiveOrOutside(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> flyInAndOut(scene));
	}

	private static void flyInAndOut(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos hive = scene.at(1, 2, 2);
		BlockPos full = scene.at(3, 2, 2);
		for (BlockPos pos : List.of(hive, full)) {
			set(scene, pos, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.FACING, Direction.SOUTH));
		}
		beehive(level, hive).addOccupant(bee(scene, "flies out", hive.above()));
		for (String name : List.of("first", "second", "third")) {
			beehive(level, full).addOccupant(bee(scene, name, full.above()));
		}
		Bee fliesIn = bee(scene, "flies in", scene.at(4, 3, 0));
		Bee oneTooMany = bee(scene, "one too many", scene.at(0, 3, 4));
		whenRemembered(scene, scene.player(0.5, 2.0, 0.5), () -> {
			for (BlockPos pos : List.of(hive, full)) {
				beehive(level, pos).emptyAllLivingFromHive(null, level.getBlockState(pos),
						BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
			}
			looseIn(scene, Bee.class).stream().filter(bee -> bee.getName().getString().equals("flies out")).findFirst().orElseThrow()
					.setPos(scene.at(4, 3, 4).getBottomCenter());
			beehive(level, hive).addOccupant(fliesIn);
			beehive(level, full).addOccupant(oneTooMany);
			helper.assertTrue(namesOf(looseIn(scene, Bee.class)).equals(List.of("first", "flies out", "second", "third")),
					"Fixture: outside are " + namesOf(looseIn(scene, Bee.class)));

			helper.runAfterDelay(1, () -> goBack(scene, () -> {
				List<Bee> loose = looseIn(scene, Bee.class);
				helper.assertTrue(namesOf(loose).equals(List.of("flies out", "one too many")), "outside are " + namesOf(loose));
				for (Bee bee : loose) {
					BlockPos at = bee.getName().getString().equals("flies out") ? scene.at(4, 3, 4) : full.south();
					helper.assertTrue(bee.blockPosition().equals(at), bee.getName().getString() + " is at " + bee.blockPosition());
				}
				helper.assertTrue(inHive(level, hive).equals(List.of("flies in")), "in the hive are " + inHive(level, hive));
				helper.assertTrue(inHive(level, full).equals(List.of("first", "second", "third")),
						"in the full hive are " + inHive(level, full));
				helper.succeed();
			}));
		});
	}

	private static BeehiveBlockEntity beehive(ServerLevel level, BlockPos pos) {
		return (BeehiveBlockEntity) level.getBlockEntity(pos);
	}

	private static Bee bee(WorldHistoryScene scene, String name, BlockPos pos) {
		Bee bee = still(scene.level, EntityType.BEE, pos);
		bee.setCustomName(Component.literal(name));
		return bee;
	}

	private static List<String> namesOf(List<Bee> bees) {
		return bees.stream().map(bee -> bee.getName().getString()).sorted().toList();
	}

	private static List<String> inHive(ServerLevel level, BlockPos pos) {
		return beehive(level, pos).saveWithoutMetadata(level.registryAccess()).getList("bees", Tag.TAG_COMPOUND).stream()
				.map(bee -> ((CompoundTag) bee).getCompound("entity_data").getString("CustomName"))
				.map(name -> Component.Serializer.fromJson(name, level.registryAccess()).getString()).sorted().toList();
	}

	// ---- in stopped time

	// Time has stood still around the place since before the moment and does so beyond the write. What came out of its blocks
	// since hangs there, held like everything else, and does not stay beside the blocks that are back.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = GameTestBatches.HELD_TIME_STOP_AREA_HISTORY)
	public static void whatCameOutOfBlocksInStoppedTimeDoesNotStayBesideThem(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> breakInStoppedTime(scene));
	}

	private static void breakInStoppedTime(WorldHistoryScene scene) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(1, 2, 2);
		BlockPos sand = scene.at(3, 2, 2);
		BlockPos tnt = scene.at(2, 2, 3);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		fill(scene, chest, Items.DIAMOND, 5);
		set(scene, sand, Blocks.SAND.defaultBlockState());
		set(scene, tnt, Blocks.TNT.defaultBlockState());
		ServerPlayer player = scene.player(0.5, 2.0, 0.5);
		GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(scene.at(2, 2, 2)), 2, 2 * WAIT_TICKS);

		// the moment comes after the first ticks of the stop, so that the stop began before it by any count
		helper.runAfterDelay(2, () -> whenRemembered(scene, player, () -> {
			level.destroyBlock(chest, true);
			FallingBlockEntity.fall(level, sand, level.getBlockState(sand));
			level.removeBlock(tnt, false);
			level.addFreshEntity(new PrimedTnt(level, tnt.getX() + 0.5, tnt.getY(), tnt.getZ() + 0.5, null));
			ExperienceOrb.award(level, chest.getCenter(), 3);
			helper.assertTrue(outOfBlocks(scene).size() == 5, "Fixture: out of the blocks came " + outOfBlocks(scene));

			helper.runAfterDelay(1, () -> goBack(scene, () -> {
				helper.assertTrue(stop.isActive(), "Fixture: time still stands");
				helper.assertTrue(holds(level, chest, Items.DIAMOND, 5) && level.getBlockState(sand).is(Blocks.SAND)
						&& level.getBlockState(tnt).is(Blocks.TNT), "the blocks are back, with what was in them");
				helper.assertTrue(outOfBlocks(scene).isEmpty(), "beside them there still is " + outOfBlocks(scene));
				helper.succeed();
			}));
		}));
	}

	private static List<Entity> outOfBlocks(WorldHistoryScene scene) {
		return looseIn(scene, Entity.class).stream().filter(entity -> entity instanceof ItemEntity
				|| entity instanceof ExperienceOrb || entity instanceof FallingBlockEntity || entity instanceof PrimedTnt).toList();
	}
}
