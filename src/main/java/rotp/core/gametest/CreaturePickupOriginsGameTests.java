package rotp.core.gametest;

import java.util.List;

import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreaturePickupOriginsGameTests {
	private static final String BATCH = "jojo_ripples_creature_pickup_origins_";
	private final WorldHistoryScene scene;
	private final ServerPlayer holder;
	private final AABB floor;

	private CreaturePickupOriginsGameTests(GameTestHelper helper) {
		scene = new WorldHistoryScene(helper);
		scene.floor(2);
		holder = scene.player(0.5, 2, 2.5);
		holder.setGameMode(GameType.SURVIVAL);
		floor = AABB.encapsulatingFullBlocks(scene.at(-1, 0, -1), scene.at(5, 5, 5)).inflate(2);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "allay")
	public static void twoZerosDoNotRepayTheStackAnAllayCollected(GameTestHelper helper) {
		var test = new CreaturePickupOriginsGameTests(helper);
		Allay allay = helper.spawnWithNoFreeWill(EntityType.ALLAY, 3, 2, 2);
		test.holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 8));
		helper.assertTrue(test.holder.interactOn(allay, InteractionHand.MAIN_HAND).consumesAction(),
				"the allay must accept one diamond to match");
		test.expect(allay, new Diamonds(7, 0, 1, 0));
		WholeWorldSession mark = WorldHistorySquareGameTests.open(test.scene, "allay_pickup");
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(test.holder.drop(true), "the holder must throw the remaining stack");
			ItemEntity thrown = test.drops().getFirst();
			thrown.setDeltaMovement(Vec3.ZERO);
			thrown.setPos(allay.position());
			test.expect(allay, new Diamonds(0, 7, 1, 0));
			thrown.setNoPickUpDelay();
		});
		Diamonds collected = new Diamonds(0, 0, 1, 7);
		helper.runAfterDelay(5, () -> {
			test.expect(allay, collected);
			test.zero(mark, allay);
		});
		helper.runAfterDelay(6, () -> {
			test.scene.rewound();
			Diamonds first = test.count(allay);
			test.zero(mark, allay);
			helper.runAfterDelay(1, () -> {
				test.scene.rewound();
				Diamonds second = test.count(allay);
				helper.assertTrue(first.equals(collected) && second.equals(collected),
						"after the first zero " + first + ", after the second " + second + ", expected " + collected);
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "allay_throw")
	public static void theDiamondAnAllayThrewBackStaysOnTheGround(GameTestHelper helper) {
		var test = new CreaturePickupOriginsGameTests(helper);
		Allay allay = helper.spawnWithNoFreeWill(EntityType.ALLAY, 3, 2, 2);
		test.holder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
		helper.assertTrue(test.holder.interactOn(allay, InteractionHand.MAIN_HAND).consumesAction(),
				"the allay must accept one diamond to match");
		ItemEntity diamond = helper.spawnItem(Items.DIAMOND, 3.5F, 2, 2.5F);
		diamond.setPickUpDelay(40);
		Diamonds onGround = new Diamonds(0, 1, 1, 0);
		test.expect(allay, onGround);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(test.scene, "allay_throw");
		helper.runAfterDelay(2, diamond::setNoPickUpDelay);
		helper.runAfterDelay(5, () -> {
			test.expect(allay, new Diamonds(0, 0, 1, 1));
			BehaviorUtils.throwItem(allay, allay.getInventory().removeItem(0, 1), test.holder.position());
		});
		helper.runAfterDelay(7, () -> {
			test.expect(allay, onGround);
			test.zero(mark, allay);
		});
		helper.runAfterDelay(8, () -> {
			test.scene.rewound();
			test.expect(allay, onGround);
		});
		helper.runAfterDelay(10, () -> {
			test.expect(allay, onGround);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "fox")
	public static void theDiamondInTheFoxsMouthDoesNotReturnToTheGround(GameTestHelper helper) {
		var test = new CreaturePickupOriginsGameTests(helper);
		Fox fox = helper.spawnWithNoFreeWill(EntityType.FOX, 3, 2, 2);
		ItemEntity diamond = helper.spawnItem(Items.DIAMOND, 3.5F, 2, 2.5F);
		diamond.setPickUpDelay(40);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(test.scene, "fox_pickup");
		helper.runAfterDelay(2, () -> {
			test.expect(fox, new Diamonds(0, 1, 0, 0));
			diamond.setNoPickUpDelay();
		});
		Diamonds collected = new Diamonds(0, 0, 1, 0);
		helper.runAfterDelay(5, () -> {
			test.expect(fox, collected);
			test.zero(mark, fox);
		});
		helper.runAfterDelay(6, () -> {
			test.scene.rewound();
			test.expect(fox, collected);
			helper.succeed();
		});
	}

	private void zero(WholeWorldSession mark, Mob creature) {
		scene.rewind(mark, RewindRequest.EVERYTHING.leaving(holder.getUUID(), creature.getUUID()).withoutWhatOthersGot());
	}

	private record Diamonds(int holder, int ground, int mainHand, int cargo) {}

	private void expect(Mob creature, Diamonds expected) {
		Diamonds actual = count(creature);
		scene.helper.assertTrue(actual.equals(expected), "found " + actual + ", expected " + expected);
	}

	private Diamonds count(Mob creature) {
		scene.helper.assertTrue(scene.online(holder.getUUID()) == holder && scene.level.getEntity(creature.getUUID()) == creature,
				"the holder and the creature must stay");
		int player = holder.getInventory().countItem(Items.DIAMOND) + holder.getEnderChestInventory().countItem(Items.DIAMOND)
				+ holder.inventoryMenu.getCraftSlots().countItem(Items.DIAMOND) + diamonds(holder.containerMenu.getCarried());
		int ground = drops().stream().mapToInt(item -> diamonds(item.getItem())).sum();
		int equipped = 0;
		for (ItemStack stack : creature.getAllSlots()) equipped += diamonds(stack);
		int hand = diamonds(creature.getMainHandItem());
		scene.helper.assertTrue(equipped == hand, "another equipment slot holds " + (equipped - hand) + " diamonds");
		int cargo = creature instanceof Allay allay ? allay.getInventory().countItem(Items.DIAMOND) : 0;
		return new Diamonds(player, ground, hand, cargo);
	}

	private static int diamonds(ItemStack stack) {
		return stack.is(Items.DIAMOND) ? stack.getCount() : 0;
	}

	private List<ItemEntity> drops() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, floor, Entity::isAlive);
	}
}
