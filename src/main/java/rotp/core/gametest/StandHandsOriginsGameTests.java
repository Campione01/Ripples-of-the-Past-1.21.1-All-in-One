package rotp.core.gametest;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_useitem.ServerSideLivingClick;
import rotp.core.subsystems.history.image.LooseStacks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHandsOriginsGameTests {
	private static final String BATCH = "jojo_ripples_stand_hands_origins_";
	private final WorldHistoryScene scene;
	private final ServerPlayer user;
	private final StandEntity stand;
	private final BlockPos target;

	private StandHandsOriginsGameTests(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		target = scene.at(2, 2, 1);
		user = scene.player(2.5, 2, 4.5);
		user.setGameMode(GameType.SURVIVAL);
		StandPower power = PowerClass.STAND.attachGet(user);
		power.setStand(ModStands.STAR_PLATINUM.get());
		helper.assertTrue(power.getPowerType().summon(user, power), "the Stand must come out");
		stand = power.getSummonedStandEntity();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "stack")
	public static void aSteeredStandKeepsTheOnlyStack(GameTestHelper helper) {
		var test = new StandHandsOriginsGameTests(helper);
		Vec3 at = test.target.getBottomCenter();
		ItemEntity stack = new ItemEntity(test.scene.level, at.x, at.y, at.z, new ItemStack(Items.EMERALD, 5));
		stack.setDeltaMovement(Vec3.ZERO);
		stack.setNoPickUpDelay();
		helper.assertTrue(test.scene.level.addFreshEntity(stack), "could not lay down the emeralds");
		test.pickUp(stack, Items.EMERALD, 5);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "partial_bag")
	public static void aNearlyFullBagTakesOnlyTwentyFour(GameTestHelper helper) {
		new StandHandsOriginsGameTests(helper).fillLastSlot(false, 64);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "full_bag")
	public static void aWholeStackFillingTheLastSlotCountsOnce(GameTestHelper helper) {
		new StandHandsOriginsGameTests(helper).fillLastSlot(false, 24);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "partial_hands")
	public static void aStandWithOneBusyHandTakesOnlyTwentyFour(GameTestHelper helper) {
		new StandHandsOriginsGameTests(helper).fillLastSlot(true, 64);
	}

	private void fillLastSlot(boolean byStand, int offered) {
		if (byStand) {
			stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 40));
			stand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE));
		}
		else {
			for (int slot = 1; slot < user.getInventory().items.size(); slot++) {
				user.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
			}
			user.getInventory().setItem(0, new ItemStack(Items.EMERALD, 40));
		}
		Vec3 at = target.getBottomCenter();
		ItemEntity stack = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.EMERALD, offered));
		stack.setDeltaMovement(Vec3.ZERO);
		stack.setNoPickUpDelay();
		scene.helper.assertTrue(scene.level.addFreshEntity(stack), "could not lay down the stack");
		count("at the mark", Items.EMERALD, byStand ? 0 : 40, byStand ? 40 : 0, offered, 0);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(scene, "last_slot");
		scene.helper.runAfterDelay(2, () -> {
			if (byStand) {
				stand.setManuallyControlled(true);
				stand.setPos(at);
			}
			else {
				Vec3 start = user.position();
				user.moveTo(at);
				stack.playerTouch(user);
				user.moveTo(start);
			}
			scene.when(() -> stack.isRemoved() || stack.getItem().getCount() < offered, 8, "pickup", () -> {
				if (byStand) stand.setManuallyControlled(false);
				Runnable check = () -> count("after pickup", Items.EMERALD, byStand ? 0 : 64,
						byStand ? 64 : 0, offered - 24, 0);
				check.run();
				scene.rewind(mark, RewindRequest.EVERYTHING.leaving(user.getUUID()).withoutWhatOthersGot());
				scene.helper.runAfterDelay(1, () -> {
					scene.rewound();
					check.run();
				});
				scene.helper.runAfterDelay(3, () -> {
					check.run();
					scene.helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "arrow")
	public static void aSteeredStandKeepsTheOnlyArrow(GameTestHelper helper) {
		var test = new StandHandsOriginsGameTests(helper);
		Vec3 at = test.target.getCenter();
		Arrow arrow = new Arrow(test.scene.level, at.x, at.y, at.z, new ItemStack(Items.ARROW), null);
		arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		arrow.setDeltaMovement(0, -1, 0);
		helper.assertTrue(test.scene.level.addFreshEntity(arrow), "could not shoot the arrow");
		test.scene.when(() -> arrow.inGround && arrow.shakeTime == 0, 15, "the arrow settles in the floor",
				() -> test.pickUp(arrow, Items.ARROW, 1));
	}

	private void pickUp(Entity lying, Item item, int amount) {
		boolean arrow = lying instanceof AbstractArrow;
		count("at the mark", item, 0, 0, arrow ? 0 : amount, arrow ? 1 : 0);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(scene, arrow ? "stand_arrow" : "stand_stack");
		scene.helper.runAfterDelay(1, () -> {
			stand.setManuallyControlled(true);
			stand.setPos(target.getBottomCenter());
			scene.when(lying::isRemoved, 8, "the steered Stand picks up " + item, () -> {
				count("after pickup", item, 0, amount, 0, 0);
				// A second pickup on the next tick would hide where a duplicate appeared.
				stand.setManuallyControlled(false);
				rewind(mark, () -> count("after rewind", item, 0, amount, 0, 0));
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "place")
	public static void theBlockPlacedByTheStandStaysWithItsUser(GameTestHelper helper) {
		var test = new StandHandsOriginsGameTests(helper);
		test.use("stand_place", Items.BIRCH_PLANKS, test.target.below(), Blocks.AIR.defaultBlockState(),
				Blocks.BIRCH_PLANKS.defaultBlockState());
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "charge")
	public static void theUserGetsBackTheGlowstoneTheirStandSpent(GameTestHelper helper) {
		var test = new StandHandsOriginsGameTests(helper);
		BlockState empty = Blocks.RESPAWN_ANCHOR.defaultBlockState();
		test.scene.level.setBlockAndUpdate(test.target, empty);
		test.use("stand_charge", Items.GLOWSTONE, test.target, empty, empty.setValue(RespawnAnchorBlock.CHARGE, 1));
	}

	private void use(String name, Item item, BlockPos clicked, BlockState before, BlockState after) {
		stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		block(before);
		count("at the mark", item, 0, 1, 0, 0);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(scene, name);
		scene.helper.runAfterDelay(1, () -> {
			stand.setPos(scene.at(2, 2, 2).getBottomCenter());
			BlockHitResult hit = new BlockHitResult(clicked.getCenter().add(0, 0.5, 0), Direction.UP, clicked, false);
			scene.helper.assertTrue(ServerSideLivingClick.rightClick(stand, user, hit, InteractionHand.MAIN_HAND),
					"the Stand could not use " + item);
			block(after);
			count("after use", item, 0, 0, 0, 0);
			rewind(mark, () -> {
				// As with the user's own hands, a placement stays and a spent charge is refunded.
				boolean placed = before.isAir();
				block(placed ? after : before);
				count("after rewind", item, placed ? 0 : 1, 0, 0, 0);
			});
		});
	}

	private void rewind(WholeWorldSession mark, Runnable check) {
		scene.rewind(mark, RewindRequest.EVERYTHING.leaving(user.getUUID()).withoutWhatOthersGot());
		scene.helper.runAfterDelay(1, () -> {
			scene.rewound();
			check.run();
			scene.helper.succeed();
		});
	}

	private void block(BlockState expected) {
		BlockState actual = scene.level.getBlockState(target);
		scene.helper.assertTrue(actual == expected, "expected " + expected + " at " + target + ", found " + actual);
	}

	private void count(String when, Item item, int bag, int hands, int loose, int arrows) {
		scene.helper.assertTrue(scene.online(user.getUUID()) == user && StandPower.get(user).getSummonedStandEntity() == stand
				&& stand.isAlive(), "the user and Stand must stay " + when);
		int held = 0;
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = stand.getItemInHand(hand);
			if (stack.is(item)) held += stack.getCount();
		}
		int carried = user.getInventory().countItem(item);
		int other = user.getEnderChestInventory().countItem(item) + LooseStacks.of(user).stream()
				.filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum() - held;
		AABB box = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(2);
		int dropped = scene.level.getEntitiesOfClass(ItemEntity.class, box, Entity::isAlive).stream()
				.map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
		int stuck = scene.level.getEntitiesOfClass(AbstractArrow.class, box, Entity::isAlive).size();
		scene.helper.assertTrue(carried == bag && held == hands && other == 0 && dropped == loose && stuck == arrows,
				when + " for " + item + " in bag, hands, other slots, drops and arrows: expected "
						+ bag + ", " + hands + ", 0, " + loose + ", " + arrows + ", found "
						+ carried + ", " + held + ", " + other + ", " + dropped + ", " + stuck);
	}
}
