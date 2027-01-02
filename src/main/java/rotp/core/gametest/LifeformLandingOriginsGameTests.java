package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import rotp.core.api.history.MadeOf;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.gametest.AreaOwnersGameTests.Maker;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformLandingOriginsGameTests {
	private static final String BATCH = "jojo_ripples_lifeform_landing_";
	private static final int CARGO = 5;
	private final WorldHistoryScene scene;
	private final Maker maker;
	private final AABB floor;
	private WholeWorldSession mark;

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "slab")
	public static void aFullChestThatCannotLandIsPaidBackAtZero(GameTestHelper helper) {
		new LifeformLandingOriginsGameTests(helper).slab();
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "boat_kept")
	public static void theBoatAndCargoComeBackOnlyWithRevert(GameTestHelper helper) {
		new LifeformLandingOriginsGameTests(helper).boat(false);
	}

	@GameTest(template = "empty", timeoutTicks = 200, batch = BATCH + "boat_reverted")
	public static void theMakerGetsBackTheBoatAndItsCargoAtZero(GameTestHelper helper) {
		new LifeformLandingOriginsGameTests(helper).boat(true);
	}

	private LifeformLandingOriginsGameTests(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(1);
		maker = new Maker(scene, 0.5, 0.5);
		helper.onEachTick(maker::tick);
	}

	private void slab() {
		BlockPos from = scene.at(1, 2, 2);
		BlockPos to = scene.at(3, 2, 2);
		scene.level.setBlockAndUpdate(to, Blocks.STONE_SLAB.defaultBlockState());
		scene.level.setBlockAndUpdate(from, Blocks.CHEST.defaultBlockState());
		Container chest = (Container) scene.level.getBlockEntity(from);
		for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.DIAMOND, 64));
		chest.setChanged();
		require(Items.CHEST, 27 * 64);
		UUID bird = maker.giveLife(new ActionTarget(from, Direction.UP), from);
		scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "a chicken from the chest", () -> {
			scene.helper.assertTrue(scene.level.isEmptyBlock(from), "the chest went into the chicken");
			require(Items.CHEST, 27 * 64);
			mark = WorldHistorySquareGameTests.open(scene, "chest_on_slab");
			scene.helper.runAfterDelay(2, () -> {
				scene.level.getEntity(bird).setPos(to.getCenter());
				revert(bird, () -> {
					requireLooseChest(to);
					zero(null, () -> {
						requireRefund(Items.CHEST, 27 * 64);
						scene.helper.assertTrue(scene.level.getBlockState(to).is(Blocks.STONE_SLAB), "the slab stays");
						scene.helper.succeed();
					});
				});
			});
		});
	}

	private void requireLooseChest(BlockPos to) {
		require(Items.CHEST, 27 * 64);
		scene.helper.assertTrue(scene.level.getBlockState(to).is(Blocks.STONE_SLAB)
				&& loose(Items.CHEST) == 1 && loose(Items.DIAMOND) == 27 * 64,
				"the slab stands and the chest and all its contents lie loose before pickup");
	}

	private void boat(boolean aliveAtMark) {
		BlockPos from = scene.at(2, 2, 2);
		ChestBoat boat = EntityType.CHEST_BOAT.create(scene.level);
		boat.setPos(from.getBottomCenter());
		boat.setItem(0, new ItemStack(Items.DIAMOND, CARGO));
		scene.helper.assertTrue(scene.level.addFreshEntity(boat), "set down the loaded boat");
		UUID id = boat.getUUID();
		requireBoat(id);
		if (!aliveAtMark) mark = WorldHistorySquareGameTests.open(scene, "loaded_boat");
		scene.helper.runAfterDelay(2, () -> {
			UUID bird = maker.giveLife(new ActionTarget(boat), from);
			scene.when(() -> scene.level.getEntity(bird) instanceof Chicken, 120, "a chicken from the boat", () -> {
				scene.helper.assertTrue(boats().isEmpty() && loose(Items.DIAMOND) == 0, "the cargo went with the boat");
				require(Items.OAK_CHEST_BOAT, CARGO);
				if (aliveAtMark) {
					mark = WorldHistorySquareGameTests.open(scene, "chicken_from_boat");
					scene.helper.runAfterDelay(2, () -> revert(bird, () -> {
						requireBoat(id);
						zero(null, () -> {
							requireRefund(Items.OAK_CHEST_BOAT, CARGO);
							scene.helper.succeed();
						});
					}));
				}
				else zero(bird, () -> breakBeforeRevert(bird, id));
			});
		});
	}

	private void breakBeforeRevert(UUID bird, UUID id) {
		int hulls = total(Items.OAK_CHEST_BOAT);
		int cargo = total(Items.DIAMOND);
		// A boat still using the original UUID would prevent Revert from adding another.
		for (ChestBoat boat : boats()) {
			boat.hurt(scene.level.damageSources().playerAttack(maker.player()), 10.0F);
			scene.helper.assertFalse(boat.isAlive(), "break any boat that came back at zero");
		}
		revert(bird, () -> {
			requireBoat(id);
			scene.helper.assertTrue(hulls == 1 && cargo == CARGO,
					"at zero there were " + hulls + " boats and " + cargo + " diamonds including the chicken's source");
			scene.helper.succeed();
		});
	}

	private void requireBoat(UUID id) {
		require(Items.OAK_CHEST_BOAT, CARGO);
		scene.helper.assertTrue(scene.level.getEntity(id) instanceof ChestBoat boat && boat.isAlive()
				&& boat.countItem(Items.DIAMOND) == CARGO, "the original boat must hold the cargo");
	}

	// The boat and loose drops go back. GiveBack pays their owner, whose bag has room.
	private void requireRefund(Item item, int cargo) {
		require(item, cargo);
		var bag = maker.player().getInventory();
		scene.helper.assertTrue(bag.countItem(item) == 1 && bag.countItem(Items.DIAMOND) == cargo,
				"the material and cargo belong to the maker");
	}

	private void revert(UUID bird, Runnable then) {
		maker.takeLifeBack(bird);
		scene.when(() -> scene.level.getEntity(bird) == null
				&& scene.level.getEntitiesOfClass(GETransformationEntity.class, floor).isEmpty(),
				50, "the shell turns back", () -> scene.helper.runAfterDelay(2, then));
	}

	private void zero(UUID bird, Runnable then) {
		RewindRequest request = RewindRequest.EVERYTHING.leaving(maker.player().getUUID()).withoutWhatOthersGot();
		scene.rewind(mark, bird == null ? request : request.leaving(bird));
		scene.helper.runAfterDelay(1, () -> {
			scene.rewound();
			scene.helper.assertTrue(bird == null || scene.level.getEntity(bird) instanceof Chicken,
					"the friendly chicken stays with the maker");
			then.run();
		});
	}

	private List<ChestBoat> boats() {
		return scene.level.getEntitiesOfClass(ChestBoat.class, floor, Entity::isAlive);
	}

	private int loose(Item item) {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, drop -> drop.isAlive() && drop.getItem().is(item))
				.stream().mapToInt(drop -> drop.getItem().getCount()).sum();
	}

	private void require(Item origin, int expected) {
		int originals = total(origin);
		int diamonds = total(Items.DIAMOND);
		scene.helper.assertTrue(originals == 1 && diamonds == expected,
				"found " + originals + " of " + origin + " and " + diamonds + " diamonds, expected 1 and " + expected);
	}

	private int total(Item item) {
		scene.helper.assertTrue(scene.level.getEntitiesOfClass(GETransformationEntity.class, floor).isEmpty(),
				"count only after the shell is gone");
		int total = maker.player().getInventory().countItem(item) + loose(item);
		for (ChestBoat boat : boats()) {
			if (boat.getDropItem() == item) total++;
			total += boat.countItem(item);
		}
		for (BlockPos pos : BlockPos.betweenClosed(scene.at(0, 2, 0), scene.at(4, 4, 4))) {
			if (scene.level.getBlockState(pos).getBlock().asItem() == item) total++;
			if (scene.level.getBlockEntity(pos) instanceof Container chest) total += chest.countItem(item);
		}
		for (var effect : maker.work()) {
			MadeOf source = effect.targetMadeOf();
			if (source == null) continue;
			if (source.entity() != null) {
				if (item == Items.OAK_CHEST_BOAT && EntityType.by(source.entity()).orElse(null) == EntityType.CHEST_BOAT) total++;
			}
			else if (source.item().is(item)) total += source.item().getCount();
			else if (source.block() != null && source.block().getBlock().asItem() == item) total++;
			var saved = source.entity() != null ? source.entity() : source.contents();
			if (saved != null) {
				int[] inside = {0};
				BlockCopies.forEachStack(saved, (tag, n) -> {
					if (ItemStack.parseOptional(scene.level.registryAccess(), tag).is(item)) inside[0] += n;
				});
				total += inside[0];
			}
		}
		return total;
	}
}
