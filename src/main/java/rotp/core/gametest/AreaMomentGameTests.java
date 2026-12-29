package rotp.core.gametest;

import static rotp.core.gametest.AreaHistoryGameTests.WAIT_TICKS;
import static rotp.core.gametest.AreaHistoryGameTests.WRITES;
import static rotp.core.gametest.AreaHistoryGameTests.atSafePoint;
import static rotp.core.gametest.AreaHistoryGameTests.container;
import static rotp.core.gametest.AreaHistoryGameTests.countOf;
import static rotp.core.gametest.AreaHistoryGameTests.fill;
import static rotp.core.gametest.AreaHistoryGameTests.holds;
import static rotp.core.gametest.AreaHistoryGameTests.io;
import static rotp.core.gametest.AreaHistoryGameTests.label;
import static rotp.core.gametest.AreaHistoryGameTests.pig;
import static rotp.core.gametest.AreaHistoryGameTests.set;
import static rotp.core.gametest.AreaHistoryGameTests.startAgain;
import static rotp.core.gametest.StandProofGameTests.assertHolds;
import static rotp.core.gametest.StandProofGameTests.assertLies;
import static rotp.core.gametest.StandProofGameTests.part;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaMemory;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.AreaHistoryGameTests.Picture;
import rotp.core.gametest.HistoryDoubles.Box;
import rotp.core.gametest.HistoryDoubles.BoxFault;
import rotp.core.gametest.HistoryDoubles.Creature;
import rotp.core.gametest.HistoryDoubles.CreatureFault;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A place that goes back to a moment of its recent past with everything in it, through the public entry: everything is
 * again what it was at that tick or nothing has changed at all, and what there is only once stays with one owner.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AreaMomentGameTests {
	private static final String BATCH = "jojo_ripples_area_moment_";
	private static final int REMEMBERED_TICKS = 200;
	/** On a slow machine the moments lie this far apart at most. */
	static final int LONGEST_BEAT_TICKS = 80;

	/** Around whom the recent past is kept, and how much of it. */
	private static final Map<UUID, AreaMemory> REMEMBERED = new HashMap<>();

	static {
		AreaHistory.remember(JojoMod.resLoc("gametest_area_moment"), player -> REMEMBERED.get(player.getUUID()));
	}

	private AreaMomentGameTests() {}

	/** From when it runs the past is kept around somebody. The scenes share their chunks: an earlier one's is gone by then. */
	private static void rememberAround(WorldHistoryScene scene, List<ServerPlayer> players, int ticks, Runnable then) {
		scene.when(() -> AreaHistory.rememberedTicks(scene.level, shapeOf(scene)) == 0, WAIT_TICKS,
				"the past of an earlier scene is forgotten", () -> {
			players.forEach(player -> REMEMBERED.put(player.getUUID(), new AreaMemory(8, ticks)));
			scene.afterTest(REMEMBERED::clear);
			then.run();
		});
	}

	/** Runs the step once the place can go back to what it is now. */
	static void whenRemembered(WorldHistoryScene scene, ServerPlayer around, Runnable then) {
		whenRemembered(scene, List.of(around), REMEMBERED_TICKS, then);
	}

	/** @param around for each of them the trail looks at the place once a second */
	static void whenRemembered(WorldHistoryScene scene, List<ServerPlayer> around, int ticks, Runnable then) {
		rememberAround(scene, around, ticks, () -> scene.when(() -> AreaHistory.rememberedTicks(scene.level, shapeOf(scene)) > 0,
				WAIT_TICKS, "the place is remembered", then));
	}

	/** The scene's cell without its corners: a round place with the floor under it. */
	static AreaShape shapeOf(WorldHistoryScene scene) {
		return new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
	}

	/** A slot with something in it, or below zero. */
	static int anySlot(Container holder, Random random) {
		return anySlot(holder, stack -> !stack.isEmpty(), random);
	}

	static int anySlot(Container holder, Predicate<ItemStack> which, Random random) {
		List<Integer> filled = new ArrayList<>();
		for (int slot = 0; slot < holder.getContainerSize(); slot++) {
			if (which.test(holder.getItem(slot))) {
				filled.add(slot);
			}
		}
		return filled.isEmpty() ? -1 : filled.get(random.nextInt(filled.size()));
	}

	static void move(Container from, int slot, int count, Container to) {
		ItemStack rest = HopperBlockEntity.addItem(null, to, from.removeItem(slot, count), null);
		if (!rest.isEmpty()) {
			HopperBlockEntity.addItem(null, from, rest, null);
		}
	}

	// ---- back to a moment

	// Some seconds of a lively place by one fixed seed, written down tick by tick: blocks come and go, buttons are about to
	// come out, a furnace burns and tells nobody, stacks wander between containers, bags and the floor, creatures are born,
	// hurt and killed, a player dies, one pig leaves and one comes in, and what another mod made changes too although its
	// saved data is not enough for it. The place goes back, after a fault at the last step that must leave no trace; goes on
	// living; goes back over that write to the oldest moment; and is finished after a crash.
	@GameTest(template = "empty", timeoutTicks = 4 * WAIT_TICKS, batch = BATCH + "past")
	public static void aPlaceGoesBackToAMomentOfItsPast(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> new LivelyPlace(scene).begin());
	}

	private static final class LivelyPlace {
		private static final int FIRST_LIFE_TICKS = 70;
		private static final int SECOND_LIFE_TICKS = 30;
		private static final int AGO_TICKS = 45;
		private static final int ACTIONS_PER_TICK = 4;

		private final WorldHistoryScene scene;
		private final GameTestHelper helper;
		private final ServerLevel level;
		private final AreaShape shape;
		private final Random random = new Random(775L);
		/** What the scene was at the end of each tick, by the level's game time. */
		private final Map<Long, Picture> pictures = new HashMap<>();
		private final List<RewindAppliedEvent> rewinds = new ArrayList<>();
		private final BlockPos chest;
		private final BlockPos barrel;
		private final BlockPos hopper;
		/** Only its contents change, and only once in each life. */
		private final BlockPos goldBarrel;
		/** Cells whose block changes all the time; the last two lie beside the place. */
		private final List<BlockPos> changing;
		private final UUID player;
		private final UUID victim;
		private final UUID stand;
		private final UUID leaver;
		private final UUID enterer;
		/** Another mod's: one box never reads its contents again, one cannot be read at all, the creature forgets something. */
		private final BlockPos foreignBox;
		private final BlockPos minedBox;
		private final UUID foreigner;

		private LivelyPlace(WorldHistoryScene scene) {
			this.scene = scene;
			this.helper = scene.helper;
			this.level = scene.level;
			this.shape = shapeOf(scene);
			scene.floor(2);
			chest = scene.at(1, 2, 1);
			barrel = scene.at(3, 2, 1);
			hopper = scene.at(3, 3, 1);
			goldBarrel = scene.at(2, 2, 0);
			changing = List.of(scene.at(2, 2, 1), scene.at(2, 3, 1), scene.at(4, 2, 2), scene.at(4, 3, 2), scene.at(1, 3, 1),
					scene.at(2, 3, 0), scene.at(0, 2, 0), scene.at(0, 2, 4));
			set(scene, chest, Blocks.CHEST.defaultBlockState());
			fill(scene, chest, Items.DIAMOND, 20);
			container(level, chest).setItem(5, new ItemStack(Items.IRON_INGOT, 64));
			set(scene, barrel, Blocks.BARREL.defaultBlockState());
			fill(scene, barrel, Items.EMERALD, 30);
			container(level, barrel).setItem(3, new ItemStack(Items.IRON_SWORD));
			set(scene, hopper, Blocks.HOPPER.defaultBlockState());
			set(scene, goldBarrel, Blocks.BARREL.defaultBlockState());
			fill(scene, goldBarrel, Items.GOLD_INGOT, 9);
			BlockPos furnace = scene.at(0, 2, 2);
			set(scene, furnace, Blocks.FURNACE.defaultBlockState());
			fill(scene, furnace, Items.RAW_IRON, 3);
			container(level, furnace).setItem(1, new ItemStack(Items.COAL, 2));
			stand = armorStand(scene.at(2, 2, 2));
			leaver = pig(level, scene.at(2, 2, 4).getBottomCenter()).getUUID();
			enterer = pig(level, scene.at(4, 2, 0).getBottomCenter()).getUUID();
			foreignBox = box(BoxFault.FORGETS_CONTENTS, scene.at(1, 4, 3));
			minedBox = box(BoxFault.LOADING_THROWS, scene.at(3, 4, 3));
			foreigner = foreigner(scene.at(1, 4, 1));
			ServerPlayer living = scene.player(1.5, 2.0, 2.5);
			living.getInventory().setItem(0, new ItemStack(Items.STICK, 40));
			living.getInventory().setItem(12, new ItemStack(Items.BREAD, 7));
			player = living.getUUID();
			ServerPlayer dies = scene.player(3.5, 2.0, 2.5);
			dies.getInventory().setItem(0, new ItemStack(Items.GOLDEN_APPLE, 3));
			victim = dies.getUUID();
		}

		private UUID armorStand(BlockPos at) {
			ArmorStand armorStand = EntityType.ARMOR_STAND.create(level);
			armorStand.setPos(at.getBottomCenter());
			armorStand.setNoGravity(true);
			level.addFreshEntity(armorStand);
			return armorStand.getUUID();
		}

		private BlockPos box(BoxFault fault, BlockPos pos) {
			set(scene, pos, HistoryDoubles.box(fault));
			Box box = (Box) level.getBlockEntity(pos);
			box.items.setStackInSlot(0, new ItemStack(Items.LAPIS_LAZULI, 5));
			box.energy.receiveEnergy(40, false);
			box.heat = 7;
			return pos;
		}

		private UUID foreigner(BlockPos at) {
			Creature creature = HistoryDoubles.creature(CreatureFault.FORGETS_MOOD).create(level);
			// without a mood it has nothing to forget and could come back as a new one
			creature.mood = 3;
			creature.setPos(at.getBottomCenter());
			creature.setNoAi(true);
			creature.setNoGravity(true);
			creature.setPersistenceRequired();
			level.addFreshEntity(creature);
			return creature.getUUID();
		}

		private void begin() {
			AreaHistoryEdgeCaseGameTests.settleEarlierWrites(scene);
			Consumer<RewindAppliedEvent> listener = rewinds::add;
			NeoForge.EVENT_BUS.addListener(RewindAppliedEvent.class, listener);
			scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
			rememberAround(scene, List.of(scene.online(player)), REMEMBERED_TICKS, () -> watch(
					() -> AreaHistory.rememberedTicks(level, shape) > 0, () -> {},
					() -> live(FIRST_LIFE_TICKS, FIRST_LIFE_TICKS - AGO_TICKS / 2, () -> {
						turnOver();
						killTheVictim();
					}, this::goBackForTheFirstTime)));
		}

		private void goBackForTheFirstTime() {
			goBack(() -> AGO_TICKS, true, first -> {
				helper.assertTrue(scene.online(victim).isAlive(), "who died in the place is alive again");
				live(SECOND_LIFE_TICKS, SECOND_LIFE_TICKS / 2, this::turnOver, () -> goBack(
						() -> AreaHistory.rememberedTicks(level, shape), false, second -> {
							AreaHistory.forgetWrite(scene.server, first.id());
							crash(second);
						}));
			});
		}

		// ---- its life

		/** Goes on tick by tick and writes down what the scene is at the end of each. */
		private void watch(BooleanSupplier done, Runnable each, Runnable then) {
			if (done.getAsBoolean()) {
				then.run();
				return;
			}
			each.run();
			atSafePoint(scene, () -> pictures.put(level.getGameTime(), Picture.of(scene)), () -> watch(done, each, then));
		}

		/** @param at the tick in which something happens that chance alone might not bring about */
		private void live(int ticks, int at, Runnable something, Runnable then) {
			int[] age = new int[1];
			watch(() -> age[0] == ticks, () -> {
				for (int action = 0; action < ACTIONS_PER_TICK; action++) {
					act();
				}
				if (++age[0] == at) {
					something.run();
				}
			}, then);
		}

		private void act() {
			switch (random.nextInt(10)) {
				case 0, 1 -> changeBlock();
				case 2, 3, 4, 5 -> moveStack();
				case 6 -> dropOrPickUp();
				case 7 -> changePigs();
				case 8 -> changePlayer();
				default -> useUp();
			}
		}

		private void turnOver() {
			level.getEntity(leaver).setPos(scene.at(4, 2, 4).getBottomCenter());
			level.getEntity(enterer).setPos(scene.at(2, 2, 4).getBottomCenter());
			move(container(level, goldBarrel), 0, 9, bag());
			level.getEntity(stand).remove(Entity.RemovalReason.KILLED);
			armorStand(scene.at(3, 2, 2));
			Box box = (Box) level.getBlockEntity(foreignBox);
			box.items.setStackInSlot(2, box.items.extractItem(0, 3, false));
			box.energy.receiveEnergy(20, false);
			box.heat++;
			box.setChanged();
			level.destroyBlock(minedBox, false);
			keepStill();
			LivingEntity creature = (LivingEntity) level.getEntity(foreigner);
			creature.setHealth(creature.getHealth() / 2.0F);
			creature.setPos(scene.at(2, 4, 1).getBottomCenter());
		}

		/** What has just dropped would roll out of so small a place. */
		private void keepStill() {
			for (ItemEntity item : lying()) {
				item.setNoGravity(true);
				item.setDeltaMovement(Vec3.ZERO);
			}
		}

		private void killTheVictim() {
			ServerPlayer dies = scene.online(victim);
			dies.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertTrue(dies.isDeadOrDying() && dies.getInventory().isEmpty() && scene.itemsAround() > 0,
					"Fixture: a player dies and drops what they had");
			keepStill();
		}

		private void changeBlock() {
			BlockPos pos = changing.get(random.nextInt(changing.size()));
			BaseContainerBlockEntity present = container(level, pos);
			if (present != null && !present.isEmpty()) {
				return;
			}
			BlockState state = (switch (random.nextInt(5)) {
				case 0 -> Blocks.AIR;
				case 1 -> Blocks.POLISHED_ANDESITE;
				case 2 -> Blocks.OAK_PLANKS;
				case 3 -> Blocks.BARREL;
				default -> pos.getY() == chest.getY() ? Blocks.STONE_BUTTON : Blocks.AIR;
			}).defaultBlockState();
			if (state.is(Blocks.STONE_BUTTON)) {
				state = state.setValue(ButtonBlock.FACE, AttachFace.FLOOR).setValue(ButtonBlock.POWERED, true);
			}
			level.setBlockAndUpdate(pos, state);
			if (state.is(Blocks.STONE_BUTTON)) {
				level.scheduleTick(pos, Blocks.STONE_BUTTON, 5 + random.nextInt(30));
			}
		}

		private Inventory bag() {
			return scene.online(player).getInventory();
		}

		private Container anyHolder() {
			List<Container> holders = new ArrayList<>(List.of(container(level, chest), container(level, barrel),
					container(level, hopper), bag()));
			for (BlockPos pos : changing) {
				BaseContainerBlockEntity holder = container(level, pos);
				if (holder != null && shape.contains(pos)) {
					holders.add(holder);
				}
			}
			return holders.get(random.nextInt(holders.size()));
		}

		private void moveStack() {
			Container from = anyHolder();
			Container to = anyHolder();
			int slot = anySlot(from, random);
			if (slot >= 0 && from != to) {
				move(from, slot, 1 + random.nextInt(from.getItem(slot).getCount()), to);
			}
		}

		private void useUp() {
			Container from = anyHolder();
			int slot = anySlot(from, random);
			if (slot >= 0) {
				from.removeItem(slot, 1 + random.nextInt(3));
			}
		}

		private List<ItemEntity> lying() {
			return level.getEntitiesOfClass(ItemEntity.class, Picture.area(scene), Entity::isAlive);
		}

		private Vec3 spot() {
			return scene.at(1 + random.nextInt(3), 2, 3).getBottomCenter();
		}

		private void dropOrPickUp() {
			// what one lets fall and another picks up before the next look may stay with both of them
			List<ItemEntity> lying = lying().stream().filter(item -> !item.getItem().is(Items.GOLDEN_APPLE)).toList();
			if (!lying.isEmpty() && random.nextBoolean()) {
				ItemEntity item = lying.get(random.nextInt(lying.size()));
				ItemStack rest = HopperBlockEntity.addItem(null, bag(), item.getItem().copy(), null);
				if (rest.isEmpty()) {
					item.discard();
				}
				else {
					item.setItem(rest);
				}
				return;
			}
			int slot = anySlot(bag(), random);
			if (slot >= 0) {
				Vec3 spot = spot();
				ItemEntity item = scene.online(player).drop(
						bag().removeItem(slot, 1 + random.nextInt(bag().getItem(slot).getCount())), false);
				item.setPos(spot);
				keepStill();
			}
		}

		private void changePigs() {
			List<Pig> pigs = level.getEntitiesOfClass(Pig.class, Picture.area(scene),
					pig -> pig.isAlive() && !pig.getUUID().equals(leaver) && !pig.getUUID().equals(enterer));
			if (pigs.isEmpty() || pigs.size() < 3 && random.nextBoolean()) {
				pig(level, spot());
				return;
			}
			Pig pig = pigs.get(random.nextInt(pigs.size()));
			switch (random.nextInt(4)) {
				case 0 -> pig.remove(Entity.RemovalReason.KILLED);
				case 1 -> pig.setHealth(0.0F);
				case 2 -> pig.setPos(spot());
				default -> pig.setHealth(1.0F + random.nextInt(9));
			}
		}

		private void changePlayer() {
			ServerPlayer changes = scene.online(player);
			switch (random.nextInt(4)) {
				case 0 -> changes.giveExperiencePoints(1 + random.nextInt(30));
				case 1 -> changes.setHealth(1.0F + random.nextInt(19));
				case 2 -> changes.getFoodData().setFoodLevel(random.nextInt(21));
				default -> {
					Vec3 spot = scene.at(1 + random.nextInt(2), 2, 2).getBottomCenter();
					changes.teleportTo(level, spot.x, spot.y, spot.z, random.nextInt(360) - 180.0F, 0.0F);
				}
			}
		}

		// ---- back

		/** @param then gets the label of the write */
		private void goBack(IntSupplier ticksAgo, boolean failFirst, Consumer<AreaLabel> then) {
			AreaLabel write = label();
			Picture[] seen = new Picture[2];
			long[] asked = new long[2];
			int known = rewinds.size();
			atSafePoint(scene, () -> {
				int ago = ticksAgo.getAsInt();
				asked[0] = level.getGameTime() - ago;
				AreaPlan plan = AreaHistory.planMoment(level, shape, ago, AreaRules.NONE);
				asked[1] = level.getGameTime() - plan.ticksAgo();
				helper.assertTrue(plan.ready(), "the place can go back " + ago + " ticks: " + plan.refusal());
				seen[0] = Picture.of(scene);
				Map<BlockPos, BlockState> told = new HashMap<>();
				AreaRefusal refusal = plan.visitBlocks((pos, now, becomes) -> {
					helper.assertTrue(level.getBlockState(pos) == now, "it is told what stands at " + pos + ": " + now);
					told.put(pos, becomes);
				});
				helper.assertTrue(refusal == AreaRefusal.NONE && told.size() == plan.counts().blocksChanged(),
						"it is told of every block that would change: " + told.size() + ", " + refusal + ", " + plan.counts());
				if (failFirst) {
					failAtTheLastStep(plan, write);
					seen[0].requireSame(helper, Picture.of(scene), "after a fault at the last step");
				}
				AreaWritten written = plan.write(write);
				helper.assertTrue(written.written() && written.counts().playersPutBack() > 0
						&& written.counts().contentsChanged() > 0
						&& written.counts().creaturesReturned().containsKey(EntityType.ARMOR_STAND)
						&& written.counts().creaturesGone().containsKey(EntityType.ARMOR_STAND),
						"the place goes back with all that was in it: " + written);
				told.forEach((pos, becomes) -> helper.assertTrue(level.getBlockState(pos) == becomes,
						"and it becomes what was told at " + pos + ": " + becomes));
				seen[1] = Picture.of(scene);
			}, () -> {
				helper.assertTrue(rewinds.size() == known + 1, "the time abilities hear of the one write that stands: "
						+ (rewinds.size() - known));
				long point = rewinds.getLast().getRewindPoint();
				helper.assertTrue(point <= asked[0] && point > asked[0] - LONGEST_BEAT_TICKS && pictures.containsKey(point),
						"it lands on the moment before the asked one: " + point + " for " + asked[0]);
				helper.assertTrue(asked[1] == point, "and the plan had said so: " + asked[1] + " for " + point);
				expected(pictures.get(point), seen[0]).requireSame(helper, seen[1], "at the moment " + point);
				then.accept(write);
			});
		}

		private void failAtTheLastStep(AreaPlan plan, AreaLabel write) {
			// the file of the write cannot be made: a folder stands in its place
			Path record = scene.server.getWorldPath(WRITES).resolve(write.id() + ".done");
			Path inTheWay = record.resolve("in_the_way");
			io(() -> Files.createDirectories(inTheWay));
			AreaWritten broken = plan.write(write);
			io(() -> Files.delete(inTheWay));
			io(() -> Files.deleteIfExists(record));
			helper.assertTrue(broken.refusal() == AreaRefusal.FAILED, "the last step failed: " + broken.refusal());
		}

		/** The place as it was then and the rest as it is now; who has left it or come in since is where they are now. */
		private Picture expected(Picture then, Picture now) {
			Set<BlockPos> claimable = new HashSet<>();
			then.claimable().stream().filter(shape::contains).forEach(claimable::add);
			now.claimable().stream().filter(pos -> !shape.contains(pos)).forEach(claimable::add);
			Map<UUID, CompoundTag> entities = new HashMap<>(then.entities());
			entities.put(leaver, now.entities().get(leaver));
			entities.put(enterer, now.entities().get(enterer));
			return new Picture(inPlace(then.blocks(), now.blocks()), inPlace(then.data(), now.data()),
					inPlace(then.ticks(), now.ticks()), claimable, entities, then.players());
		}

		private <V> Map<BlockPos, V> inPlace(Map<BlockPos, V> then, Map<BlockPos, V> now) {
			Map<BlockPos, V> both = new HashMap<>();
			then.forEach((pos, value) -> {
				if (shape.contains(pos)) {
					both.put(pos, value);
				}
			});
			now.forEach((pos, value) -> {
				if (!shape.contains(pos)) {
					both.put(pos, value);
				}
			});
			return both;
		}

		// ---- after a crash

		/** The disk has the barrel as it was right before the write: the block itself never changed, what is in it did. */
		private void crash(AreaLabel write) {
			AABB area = Picture.area(scene);
			Set<UUID> beings = Set.copyOf(Picture.of(scene).entities().keySet());
			helper.assertTrue(holds(level, goldBarrel, Items.GOLD_INGOT, 9), "the gold is back in the barrel");
			container(level, goldBarrel).clearContent();
			AreaHistoryEdgeCaseGameTests.forgetStamps(scene, shape);
			startAgain(scene, () -> AreaHistory.planUndo(scene.server, write.id(), AreaRules.NONE), () -> {
				helper.assertTrue(holds(level, goldBarrel, Items.GOLD_INGOT, 9), "and after a crash it is put into it again");
				for (UUID being : beings) {
					helper.assertTrue(level.getEntities((Entity) null, area, entity -> entity.getUUID().equals(being)).size() == 1,
							"everybody is there once");
				}
				helper.succeed();
			});
		}
	}

	// ---- what there is only once

	// Five Stands change owners after the moment: a disc goes from the chest into the bag of somebody who stays outside, one
	// into the bag of somebody who goes back, one is destroyed; one pig's Stand is put on a disc that lies in the place, the
	// other's on one that is outside. Whoever goes back gives up what they have by now, whoever stays keeps it.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "once")
	public static void whatThereIsOnlyOnceGoesBackWithWhoeverHasIt(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> changeOwners(scene, shapeOf(scene)));
	}

	private static void changeOwners(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		StandHolders ledger = StandHolders.get(scene.server);
		List<String> earlier = ledger.discRecords();
		scene.afterTest(() -> ledger.discRecords().stream().filter(record -> !earlier.contains(record))
				.forEach(ledger::removeDiscRecord));
		scene.floor(2);
		BlockPos chest = scene.at(1, 2, 1);
		BlockPos barrel = scene.at(3, 2, 1);
		ServerPlayer inside = scene.player(2.5, 2.0, 2.5);
		ServerPlayer outside = scene.player(0.5, 2.0, 0.5);
		UUID insideId = inside.getUUID();
		ItemStack carriedOut = disc(scene, inside, "silver_chariot");
		ItemStack taken = disc(scene, inside, "star_platinum");
		ItemStack destroyed = disc(scene, inside, "the_world");
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		container(level, chest).setItem(0, carriedOut.copy());
		container(level, chest).setItem(1, taken.copy());
		container(level, chest).setItem(2, destroyed.copy());
		set(scene, barrel, Blocks.BARREL.defaultBlockState());
		UUID stays = pigWithStand(scene, scene.at(1, 2, 3), "magicians_red");
		UUID loses = pigWithStand(scene, scene.at(3, 2, 3), "hierophant_green");
		whenRemembered(scene, inside, () -> {
			outside.getInventory().setItem(3, container(level, chest).removeItemNoUpdate(0));
			inside.getInventory().setItem(3, container(level, chest).removeItemNoUpdate(1));
			ItemEntity falls = new ItemEntity(level, inside.getX(), inside.getY(), inside.getZ(),
					container(level, chest).removeItemNoUpdate(2));
			container(level, chest).setChanged();
			level.addFreshEntity(falls);
			falls.kill();
			ItemStack inPlace = discOf(scene, stays, "magicians_red");
			container(level, barrel).setItem(0, inPlace);
			outside.getInventory().setItem(4, discOf(scene, loses, "hierophant_green"));
			List<String> records = ledger.discRecords();
			helper.assertTrue(ledger.isOnRecord(id(inPlace)) && !ledger.isOnRecord(id(destroyed)),
					"Fixture: the record knows the pig's disc and no more the one that was destroyed");

			atSafePoint(scene, () -> {
				Picture before = Picture.of(scene);
				int ago = AreaHistory.rememberedTicks(level, shape);
				AreaLabel write = label();
				AreaWritten written = AreaHistory.planMoment(level, shape, ago, AreaRules.NONE).write(write);
				helper.assertTrue(written.written(), "the place goes back: " + written);
				helper.assertTrue(AreaHistory.takeBack(scene.server, write.id()) && ledger.discRecords().equals(records),
						"a write that is taken back leaves the record of discs as it was: " + ledger.discRecords());
				before.requireSame(helper, Picture.of(scene), "after the write was taken back");
				written = AreaHistory.planMoment(level, shape, ago, AreaRules.NONE).write(label());
				helper.assertTrue(written.written(), "and it can be written again: " + written);
			}, () -> {
				BaseContainerBlockEntity back = container(level, chest);
				helper.assertTrue(back.getItem(0).isEmpty() && id(taken).equals(id(back.getItem(1)))
						&& id(destroyed).equals(id(back.getItem(2))), "in the chest is what nobody else has: " + back.getItem(0)
						+ ", " + back.getItem(1) + ", " + back.getItem(2));
				helper.assertTrue(id(carriedOut).equals(id(outside.getInventory().getItem(3)))
						&& scene.online(insideId).getInventory().isEmpty(), "each disc is in one place");
				helper.assertTrue(container(level, barrel).isEmpty()
						&& JojoMod.resLoc("magicians_red").equals(AreaHistoryEdgeCaseGameTests.standOf(level, stays)),
						"the pig has its Stand again and the disc is gone");
				helper.assertTrue(AreaHistoryEdgeCaseGameTests.standOf(level, loses) == null
						&& !outside.getInventory().getItem(4).isEmpty() && countOf(level, Picture.area(scene), loses) == 1,
						"the other one's is on the disc outside: it has " + AreaHistoryEdgeCaseGameTests.standOf(level, loses)
						+ ", outside is " + outside.getInventory().getItem(4));
				helper.assertTrue(ledger.isOnRecord(id(carriedOut)) && ledger.isOnRecord(id(taken))
						&& ledger.isOnRecord(id(destroyed)) && ledger.isOnRecord(id(outside.getInventory().getItem(4)))
						&& !ledger.isOnRecord(id(inPlace)), "and the record says the same: " + ledger.discRecords());
				helper.succeed();
			});
		});
	}

	// What is proof against Stands stays, and the place goes back around it: the chest in which it has another slot now, a
	// barrel without a free one, the box in the bag that stands in the place now, and a creature that was not there yet. Each
	// is there once afterwards, and so is every ordinary stack; gold that nobody here has brought lies where the box was.
	@GameTest(template = "empty", timeoutTicks = 2 * WAIT_TICKS, batch = BATCH + "stand_proof")
	public static void aPlaceGoesBackAroundWhatIsProofAgainstStands(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		scene.afterTest(StandProofGameTests.bindTestTag(StandProofGameTests.partItem()));
		AreaHistoryGameTests.whenLoaded(scene, shapeOf(scene), () -> goBackAroundParts(scene, shapeOf(scene)));
	}

	private static void goBackAroundParts(WorldHistoryScene scene, AreaShape shape) {
		GameTestHelper helper = scene.helper;
		ServerLevel level = scene.level;
		scene.floor(2);
		BlockPos chest = scene.at(1, 2, 1);
		BlockPos barrel = scene.at(3, 2, 1);
		BlockPos placed = scene.at(3, 2, 3);
		BlockPos born = scene.at(1, 2, 3);
		ItemStack sword = new ItemStack(Items.IRON_SWORD);
		set(scene, chest, Blocks.CHEST.defaultBlockState());
		container(level, chest).setItem(0, sword.copy());
		container(level, chest).setItem(5, part("in the chest"));
		set(scene, barrel, Blocks.BARREL.defaultBlockState());
		Map<Integer, ItemStack> full = new HashMap<>();
		for (int slot = 0; slot < container(level, barrel).getContainerSize(); slot++) {
			ItemStack worn = new ItemStack(Items.WOODEN_SWORD);
			worn.setDamageValue(slot + 1);
			full.put(slot, worn);
			container(level, barrel).setItem(slot, worn.copy());
		}
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID id = player.getUUID();
		player.getInventory().setItem(2, StandProofGameTests.box(new ItemStack(Items.IRON_INGOT, 5), part("in the box")));
		whenRemembered(scene, player, () -> {
			Inventory bag = player.getInventory();
			bag.setItem(3, container(level, chest).removeItemNoUpdate(0));
			container(level, chest).setItem(0, container(level, chest).removeItemNoUpdate(5));
			bag.setItem(4, container(level, barrel).removeItemNoUpdate(4));
			container(level, barrel).setItem(4, part("in the barrel"));
			bag.setItem(2, ItemStack.EMPTY);
			level.setBlockAndUpdate(placed, Blocks.SHULKER_BOX.defaultBlockState());
			container(level, placed).setItem(0, new ItemStack(Items.IRON_INGOT, 2));
			container(level, placed).setItem(1, part("in the box"));
			container(level, placed).setItem(2, new ItemStack(Items.GOLD_INGOT, 3));
			StandProofGameTests.husk(level, born).setItemSlot(EquipmentSlot.MAINHAND, part("in its hand"));

			// it has all its attributes only once it has ticked
			helper.runAfterDelay(1, () -> atSafePoint(scene, () -> {
				Picture before = Picture.of(scene);
				int ago = AreaHistory.rememberedTicks(level, shape);
				AreaLabel write = label();
				AreaWritten written = AreaHistory.planMoment(level, shape, ago, AreaRules.NONE).write(write);
				helper.assertTrue(written.written() && AreaHistory.takeBack(scene.server, write.id()),
						"the place goes back, and that is taken back: " + written);
				before.requireSame(helper, Picture.of(scene), "after the write was taken back");
				written = AreaHistory.planMoment(level, shape, ago, AreaRules.NONE).write(label());
				helper.assertTrue(written.written(), "and it can be written again: " + written);
			}, () -> {
				assertHolds(helper, "chest", container(level, chest), Map.of(0, part("in the chest"), 5, sword));
				ItemStack noRoom = full.put(4, part("in the barrel"));
				assertHolds(helper, "barrel", container(level, barrel), full);
				assertLies(scene, barrel.getCenter(), noRoom);
				assertHolds(helper, "player", scene.online(id).getInventory(),
						Map.of(2, StandProofGameTests.box(new ItemStack(Items.IRON_INGOT, 5))));
				helper.assertTrue(level.getBlockState(placed).isAir(), "the box that was placed since is gone");
				assertLies(scene, placed.getBottomCenter(), part("in the box"), new ItemStack(Items.GOLD_INGOT, 3));
				helper.assertTrue(level.getEntitiesOfClass(Husk.class, Picture.area(scene)).isEmpty(),
						"the creature that came since is gone");
				assertLies(scene, born.getBottomCenter(), part("in its hand"));
				helper.assertTrue(scene.itemsAround() == 4, "there is more on the ground: " + scene.itemsAround());
				helper.succeed();
			}));
		});
	}

	private static ItemStack disc(WorldHistoryScene scene, LivingEntity takenFrom, String stand) {
		ResourceLocation id = JojoMod.resLoc(stand);
		requireFree(scene, id);
		ItemStack disc = StandDiscItem.withStand(new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(id)));
		StandDiscItem.markPutOut(takenFrom, disc);
		return disc;
	}

	private static UUID pigWithStand(WorldHistoryScene scene, BlockPos at, String stand) {
		ResourceLocation id = JojoMod.resLoc(stand);
		requireFree(scene, id);
		Pig pig = pig(scene.level, at.getBottomCenter());
		PowerClass.STAND.attachGet(pig).setStand(JojoRegistries.DEFAULT_STANDS_REG.get(id));
		return pig.getUUID();
	}

	private static void requireFree(WorldHistoryScene scene, ResourceLocation stand) {
		scene.helper.assertTrue(StandHolders.get(scene.server).getOnDisc(stand) == 0
				&& StandUniqueness.otherHolder(scene.server, stand, null) == null, "Fixture: nobody has " + stand);
	}

	/** Takes a pig's Stand out and puts it on a disc. */
	private static ItemStack discOf(WorldHistoryScene scene, UUID pig, String stand) {
		LivingEntity user = (LivingEntity) scene.level.getEntity(pig);
		ItemStack disc = StandDiscItem.withStand(StandPowerTransitions.extract(PowerClass.STAND.get(user),
				JojoMod.resLoc(stand)).previous().orElseThrow());
		StandDiscItem.markPutOut(user, disc);
		return disc;
	}

	@Nullable
	private static UUID id(ItemStack disc) {
		return StandDiscItem.discId(disc.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
	}
}
