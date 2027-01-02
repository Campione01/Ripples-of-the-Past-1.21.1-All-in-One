package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A square goes back, as Return to Zero asks for it, behind a zombie that has turned into a drowned since. There is one
 * sword in each scene, and exactly one after it, whoever had it on the way.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TurnedCreatureItemsGameTests {
	private static final String BATCH = "jojo_ripples_turned_creature_items_";
	private static final Item SWORD = Items.DIAMOND_SWORD;
	private static final ChunkPos BELOW = new ChunkPos(97, 97);
	private static final double AROUND_BLOCKS = 12.0;
	private static final String PLAYER = "the player";
	private static final String GROUND = "the ground";
	private static final String SQUARE = " in the square";
	private static final String OUTSIDE = " outside";
	private static final String NETHER = " in the Nether";

	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	private final ServerLevel nether;
	private final Vec3 outside;
	private final Vec3 below = BELOW.getBlockAt(8, 200, 8).getBottomCenter();
	/** Stays as they are at every zero. */
	private final ServerPlayer holder;
	private final Zombie zombie;
	private WholeWorldSession mark;
	private Mob drowned;

	private TurnedCreatureItemsGameTests(GameTestHelper helper) {
		this.helper = helper;
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Difficulty before = scene.level.getDifficulty();
		scene.server.setDifficulty(Difficulty.HARD, true);
		scene.afterTest(() -> scene.server.setDifficulty(before, true));
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		outside = WorldHistorySquareGameTests.in(scene, far, 8, 8).getBottomCenter();
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far));
		nether = scene.server.getLevel(Level.NETHER);
		new GameTestChunkTickets(helper, nether).holdChunk(BELOW);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(nether, BELOW));
		holder = scene.player(0.5, 2, 2.5);
		holder.setGameMode(GameType.SURVIVAL);
		zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 2);
		// goes on with the turn, unlike its missing free will
		zombie.setNoAi(true);
		zombie.setPersistenceRequired();
	}

	// ---- picked up after the turn

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "outside")
	public static void whatItPickedUpAndCarriedOutOfTheSquareIsGivenBack(GameTestHelper helper) {
		new TurnedCreatureItemsGameTests(helper).picksUpAndLeaves(false);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "portal")
	public static void whatItPickedUpAndCarriedThroughAPortalIsGivenBack(GameTestHelper helper) {
		new TurnedCreatureItemsGameTests(helper).picksUpAndLeaves(true);
	}

	private void picksUpAndLeaves(boolean byPortal) {
		holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SWORD));
		zombie.setCanPickUpLoot(true);
		mark();
		helper.runAfterDelay(2, () -> {
			turn();
			handOver(drowned);
		});
		helper.runAfterDelay(5, () -> {
			requireSwords("Fixture: before it leaves", "drowned" + SQUARE);
			leave(byPortal);
		});
		helper.runAfterDelay(7, () -> {
			requireSwords("Fixture: before the zero", "drowned" + (byPortal ? NETHER : OUTSIDE));
			zero();
		});
		helper.runAfterDelay(9, () -> {
			requireSwordsAfterZero(PLAYER);
			requireBack();
			zero();
		});
		helper.runAfterDelay(11, () -> {
			requireSwordsAfterZero(PLAYER);
			requireBack();
			helper.succeed();
		});
	}

	// ---- its own at the mark, and parted with since

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "down_inside")
	public static void whatItThrewDownInTheSquareIsOnlyWithItAgain(GameTestHelper helper) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.arm();
		test.mark();
		helper.runAfterDelay(2, test::turn);
		helper.runAfterDelay(3, test::throwDown);
		helper.runAfterDelay(5, () -> test.leave(false));
		helper.runAfterDelay(7, () -> {
			test.requireSwords("Fixture: before the zero", GROUND + SQUARE);
			test.zero();
		});
		helper.runAfterDelay(9, () -> {
			test.requireSwordsAfterZero("zombie" + SQUARE);
			test.requireBack();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "down_outside")
	public static void whatItThrewDownOutsideDoesNotComeBackWithItToo(GameTestHelper helper) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.arm();
		test.mark();
		helper.runAfterDelay(2, test::turn);
		helper.runAfterDelay(3, () -> test.leave(false));
		helper.runAfterDelay(4, test::throwDown);
		helper.runAfterDelay(6, () -> {
			test.requireSwords("Fixture: before the zero", GROUND + OUTSIDE);
			test.zero();
		});
		helper.runAfterDelay(8, () -> {
			test.requireSwordsAfterZero(GROUND + OUTSIDE);
			test.requireBack();
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "taken")
	public static void whatSomebodyWhoStaysGotFromItDoesNotComeBackWithItToo(GameTestHelper helper) {
		partsWithItsSword(helper, 0);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "taken_worn")
	public static void whatWasWornSinceTheTurnIsTheSameSwordStill(GameTestHelper helper) {
		partsWithItsSword(helper, 7);
	}

	/** @param wear how much of the sword is used up as a drowned */
	private static void partsWithItsSword(GameTestHelper helper, int wear) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.arm();
		test.mark();
		helper.runAfterDelay(2, test::turn);
		helper.runAfterDelay(3, () -> {
			test.drowned.getMainHandItem().setDamageValue(wear);
			test.throwDown();
		});
		helper.runAfterDelay(5, test::take);
		helper.runAfterDelay(7, () -> {
			test.requireSwords("Fixture: before the zero", PLAYER);
			test.zero();
		});
		helper.runAfterDelay(9, () -> {
			test.requireSwordsAfterZero(PLAYER);
			test.requireBack();
			helper.succeed();
		});
	}

	// ---- what it was does not come back

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stays")
	public static void whoStaysTurnedKeepsWhatItPickedUp(GameTestHelper helper) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SWORD));
		test.zombie.setCanPickUpLoot(true);
		test.mark();
		helper.runAfterDelay(2, () -> {
			test.turn();
			CreatureTurningGameTests.makeProof(test.drowned);
			test.handOver(test.drowned);
		});
		helper.runAfterDelay(5, () -> test.leave(false));
		helper.runAfterDelay(7, () -> {
			test.requireSwords("Fixture: before the zero", "drowned" + OUTSIDE);
			test.zero();
		});
		helper.runAfterDelay(9, () -> {
			test.requireSwordsAfterZero("drowned" + OUTSIDE);
			helper.assertTrue(test.drowned.isAlive() && test.back() == null, "the drowned stays, and the zombie is not there: " + test.back());
			helper.succeed();
		});
	}

	// Whoever keeps the loot of a creature leaves it dead.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "killed")
	public static void whoseGearIsKeptAfterItsDeathDoesNotComeBackWithIt(GameTestHelper helper) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.arm();
		test.mark();
		helper.runAfterDelay(2, test::turn);
		test.killedAndLooted(3, () -> helper.assertTrue(test.back() == null, "whose gear is kept stays dead: " + test.back()));
	}

	// The player has nothing but their own again, so the creature comes back.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "killed_picked_up")
	public static void whatItHadPickedUpBeforeTheTurnIsNotGivenBackTwice(GameTestHelper helper) {
		TurnedCreatureItemsGameTests test = new TurnedCreatureItemsGameTests(helper);
		test.holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SWORD));
		test.zombie.setCanPickUpLoot(true);
		test.mark();
		helper.runAfterDelay(2, () -> test.handOver(test.zombie));
		helper.runAfterDelay(5, () -> {
			test.requireSwords("Fixture: before the turn", "zombie" + SQUARE);
			test.turn();
		});
		test.killedAndLooted(6, test::requireBack);
	}

	private void killedAndLooted(int atTick, Runnable whoIsBack) {
		helper.runAfterDelay(atTick, () -> {
			drowned.setHealth(1.0F);
			drowned.hurt(scene.level.damageSources().playerAttack(holder), 3.0F);
			helper.assertTrue(drowned.isDeadOrDying(), "Fixture: the drowned is dead");
		});
		helper.runAfterDelay(atTick + 2, () -> {
			take();
			// the dead lie there for twenty ticks
			scene.when(drowned::isRemoved, 30, "the dead drowned is gone", () -> {
				requireSwords("Fixture: before the zero", PLAYER);
				zero();
				helper.runAfterDelay(2, () -> {
					requireSwordsAfterZero(PLAYER);
					whoIsBack.run();
					helper.succeed();
				});
			});
		});
	}

	// ---- the scene

	/** The sword is its own, and falls when it dies. */
	private void arm() {
		zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(SWORD));
		zombie.setGuaranteedDrop(EquipmentSlot.MAINHAND);
	}

	private void mark() {
		mark = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_turned_items"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1)).surviveRewinds());
	}

	private void turn() {
		drowned = zombie.convertTo(EntityType.DROWNED, true);
		EventHooks.onLivingConvert(zombie, drowned);
	}

	/** The player drops the sword before a creature that picks things up. */
	private void handOver(Mob taker) {
		helper.assertTrue(holder.drop(true), "Fixture: the player drops the sword");
		ItemEntity thrown = lying(holder.position());
		thrown.setPos(taker.position());
		thrown.setNoPickUpDelay();
	}

	private void throwDown() {
		ItemStack sword = drowned.getMainHandItem().copy();
		helper.assertTrue(sword.is(SWORD), "Fixture: the drowned has the zombie's sword: " + sword);
		drowned.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		BehaviorUtils.throwItem(drowned, sword, drowned.position());
		lying(drowned.position());
	}

	/** The sword that has just fallen there, and stays where it is. */
	private ItemEntity lying(Vec3 near) {
		List<ItemEntity> found = scene.level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(near, 6.0, 6.0, 6.0),
				item -> item.isAlive() && item.getItem().is(SWORD));
		helper.assertTrue(found.size() == 1, "Fixture: one sword lies there: " + found);
		ItemEntity sword = found.getFirst();
		sword.setDeltaMovement(Vec3.ZERO);
		sword.setNoGravity(true);
		return sword;
	}

	private void take() {
		ItemEntity sword = lying(zombie.position());
		sword.setNoPickUpDelay();
		sword.playerTouch(holder);
	}

	private void leave(boolean byPortal) {
		if (byPortal) {
			drowned = (Mob) drowned.changeDimension(new DimensionTransition(nether, below, Vec3.ZERO, 0.0F, 0.0F,
					DimensionTransition.DO_NOTHING));
		}
		else {
			drowned.moveTo(outside);
		}
	}

	private void zero() {
		scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID()).respectingTimeImmunities().withoutWhatOthersGot());
	}

	private Entity back() {
		return scene.level.getEntity(zombie.getUUID());
	}

	private void requireBack() {
		helper.assertTrue(back() != null && drowned.isRemoved(), "the zombie is back: " + back() + ", and the drowned gone: "
				+ drowned.isRemoved());
	}

	private void requireSwordsAfterZero(String... with) {
		scene.rewound();
		requireSwords("after the zero", with);
	}

	private void requireSwords(String when, String... with) {
		List<String> found = new ArrayList<>();
		for (int count = holder.getInventory().countItem(SWORD); count > 0; count--) found.add(PLAYER);
		find(scene.level, scene.at(2, 2, 2).getCenter(), SQUARE, found);
		find(scene.level, outside, OUTSIDE, found);
		find(nether, below, NETHER, found);
		helper.assertTrue(found.equals(List.of(with)), when + " the sword is with " + found + ", not with " + List.of(with));
	}

	private static void find(ServerLevel level, Vec3 around, String where, List<String> found) {
		for (Entity entity : level.getEntitiesOfClass(Entity.class, new AABB(around, around).inflate(AROUND_BLOCKS), Entity::isAlive)) {
			if (entity instanceof ItemEntity item && item.getItem().is(SWORD)) {
				found.add(GROUND + where);
			}
			else if (entity instanceof Mob mob) {
				for (ItemStack stack : mob.getAllSlots()) {
					if (stack.is(SWORD)) found.add(EntityType.getKey(mob.getType()).getPath() + where);
				}
			}
		}
	}
}
