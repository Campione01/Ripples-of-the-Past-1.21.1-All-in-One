package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.core.JojoMod;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A puppet fights with what its kind has, against nobody its guide may not fight, and loses nothing a player made. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HierophantPuppetAttackGameTests {
	private static final int LOOKS_FIRST_TICKS = 3;
	private static final int BOW_DRAWN_TICKS = 22;
	private static final int PICK_UP_DELAY_TICKS = 42;

	private HierophantPuppetAttackGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 240)
	public static void aSkeletonShootsItsBowWhereItsGuideLooks(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 420);
		Mob skeleton = shaded(scene.ground.mob(EntityType.SKELETON, scene.ground.at(0, 3), true));
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(2, 11), false);
		scene.steer(skeleton).thenExecuteFor(LOOKS_FIRST_TICKS, () -> lookAt(scene, cow))
				.thenExecute(() -> scene.client.press(MobCommand.PRESS_RIGHT, null))
				.thenExecuteFor(BOW_DRAWN_TICKS, () -> lookAt(scene, cow))
				.thenExecute(() -> scene.client.command(MobCommand.RELEASE_RIGHT))
				.thenWaitUntil(() -> helper.assertTrue(cow.getHealth() < cow.getMaxHealth(), "The arrow did not hit the cow"))
				.thenExecute(() -> helper.assertTrue(cow.getLastHurtByMob() == skeleton,
						"Whoever is hit blames the skeleton; the cow blames " + cow.getLastHurtByMob()))
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aZombieThrowsTheSnowballInItsHand(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 421);
		Mob zombie = shaded(scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(0, 3), true));
		zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SNOWBALL, 16));
		zombie.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		List<Projectile> flies = shotsOf(scene, zombie);
		scene.steer(zombie).thenExecuteFor(LOOKS_FIRST_TICKS, () -> scene.client.tick()).thenExecute(() -> {
			scene.client.press(MobCommand.PRESS_RIGHT, null);
			scene.client.command(MobCommand.RELEASE_RIGHT);
			helper.assertTrue(flies.size() == 1 && flies.get(0) instanceof Snowball
					&& zombie.getMainHandItem().is(Items.SNOWBALL) && zombie.getMainHandItem().getCount() == 15
					&& zombie.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
					"The zombie must throw one of its snowballs and keep the rest; flying " + flies + ", in its hand "
							+ zombie.getMainHandItem() + ", on its chest " + zombie.getItemBySlot(EquipmentSlot.CHEST));
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 300)
	public static void aBlazeShootsItsFireAtWhomItsGuideLooksAt(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 422);
		Mob blaze = scene.ground.mob(EntityType.BLAZE, scene.ground.at(0, 3), true);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 10), false);
		List<Projectile> flies = shotsOf(scene, blaze);
		scene.steer(blaze).thenExecuteFor(LOOKS_FIRST_TICKS, () -> lookAt(scene, cow))
				.thenExecute(() -> scene.client.press(MobCommand.PRESS_RIGHT, null))
				.thenWaitUntil(() -> {
					lookAt(scene, cow);
					helper.assertTrue(flies.stream().anyMatch(SmallFireball.class::isInstance), "The blaze shot nothing");
				}).thenExecute(() -> scene.client.command(MobCommand.RELEASE_RIGHT))
				.thenExecuteAfter(2, () -> helper.assertTrue(blaze.getTarget() == null && !blaze.isOnFire(),
						"Let go, the blaze must fight on by itself no longer; it fights " + blaze.getTarget()))
				.thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 300)
	public static void withoutPvpAPuppetSparesOtherPlayers(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 423);
		Mob skeleton = shaded(scene.ground.mob(EntityType.SKELETON, scene.ground.at(0, 3), true));
		skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		CreatureScene.TestPlayer other = scene.ground.player("Bystander", scene.ground.at(0, 5));
		// until it is steered the skeleton would shoot at them by itself
		other.getAbilities().invulnerable = true;
		scene.user.pvp = false;
		scene.steer(skeleton).thenExecute(() -> other.getAbilities().invulnerable = false)
				.thenExecuteFor(LOOKS_FIRST_TICKS, () -> lookAt(scene, other))
				.thenExecute(() -> scene.client.press(MobCommand.PRESS_LEFT, other))
				.thenExecute(() -> scene.client.command(MobCommand.RELEASE_LEFT))
				.thenExecute(() -> scene.client.press(MobCommand.PRESS_RIGHT, other))
				.thenExecuteFor(BOW_DRAWN_TICKS, () -> lookAt(scene, other))
				.thenExecute(() -> scene.client.command(MobCommand.RELEASE_RIGHT))
				.thenExecuteAfter(10, () -> {
					helper.assertTrue(other.getHealth() == other.getMaxHealth(),
							"Where its user may not fight them, neither blow nor arrow may hurt a player; they have " + other.getHealth());
					scene.user.pvp = true;
					scene.client.press(MobCommand.PRESS_LEFT, other);
					helper.assertTrue(other.getHealth() < other.getMaxHealth() && other.getLastHurtByMob() == skeleton,
							"Where they may be fought the same blow must hit; they have " + other.getHealth());
				}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 300)
	public static void aPlayersSwordComesThroughEveryHandWhole(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 424);
		Mob zombie = shaded(scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(0, 3), true));
		ItemStack sword = named(Items.DIAMOND_SWORD);
		sword.setDamageValue(7);
		ItemStack helmet = named(Items.DIAMOND_HELMET);
		zombie.setItemSlot(EquipmentSlot.MAINHAND, sword.copy());
		zombie.setGuaranteedDrop(EquipmentSlot.MAINHAND);
		scene.steer(zombie).thenExecute(() -> {
			scene.client.look(0.0F, 30.0F);
			scene.client.tick();
			scene.client.command(MobCommand.TOSS_STACK);
			helper.assertTrue(zombie.getMainHandItem().isEmpty() && ItemStack.matches(onTheGround(scene, zombie), sword),
					"Tossed, the sword must lie there as it was; in the hand " + zombie.getMainHandItem() + ", on the ground "
							+ onTheGround(scene, zombie));
		}).thenExecuteFor(PICK_UP_DELAY_TICKS, () -> {
			items(scene, zombie).forEach(item -> scene.client.lookAt(item.position()));
			scene.client.tick();
		}).thenExecute(() -> {
			scene.client.press(MobCommand.PRESS_RIGHT, null);
			scene.client.command(MobCommand.RELEASE_RIGHT);
			helper.assertTrue(ItemStack.matches(zombie.getMainHandItem(), sword) && items(scene, zombie).isEmpty(),
					"An empty hand must take it up again; in the hand " + zombie.getMainHandItem() + ", on the ground "
							+ onTheGround(scene, zombie));
			scene.client.command(MobCommand.SWAP_HANDS);
			helper.assertTrue(zombie.getMainHandItem().isEmpty() && ItemStack.matches(zombie.getOffhandItem(), sword),
					"The other hand must hold it now; it holds " + zombie.getOffhandItem());
			zombie.setItemSlot(EquipmentSlot.MAINHAND, helmet.copy());
			zombie.setGuaranteedDrop(EquipmentSlot.MAINHAND);
			scene.client.press(MobCommand.PRESS_RIGHT, null);
			scene.client.command(MobCommand.RELEASE_RIGHT);
			helper.assertTrue(ItemStack.matches(zombie.getItemBySlot(EquipmentSlot.HEAD), helmet),
					"The zombie must put the helmet on; it wears " + zombie.getItemBySlot(EquipmentSlot.HEAD));
			scene.pressPuppetKey(null);
		}).thenExecuteAfter(3, () -> {
			helper.assertTrue(ItemStack.matches(zombie.getOffhandItem(), sword),
					"Left alone, the zombie must still have it; it holds " + zombie.getOffhandItem());
			zombie.kill();
			List<ItemStack> fell = items(scene, zombie).stream().map(ItemEntity::getItem).toList();
			for (ItemStack made : List.of(sword, helmet)) {
				helper.assertTrue(fell.stream().anyMatch(item -> ItemStack.matches(item, made)),
						"Dead, it must leave " + made + "; on the ground " + fell);
			}
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aZombieOpensAGateButNoChest(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 432);
		Mob zombie = shaded(scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(0, 3), true));
		BlockPos gate = scene.ground.blockAt(-1, 5);
		BlockPos chest = scene.ground.blockAt(1, 5);
		scene.steer(zombie).thenExecute(() -> {
			scene.ground.block(gate, Blocks.OAK_FENCE_GATE.defaultBlockState());
			scene.ground.block(chest, Blocks.CHEST.defaultBlockState());
		}).thenExecuteFor(LOOKS_FIRST_TICKS, () -> scene.client.tick()).thenExecute(() -> {
			for (BlockPos aimed : List.of(chest, gate)) {
				scene.client.pressAt(MobCommand.PRESS_RIGHT, aimed);
				scene.client.command(MobCommand.RELEASE_RIGHT);
			}
			helper.assertTrue(scene.ground.level.getBlockState(gate).getValue(FenceGateBlock.OPEN)
					&& scene.user.containerMenu == scene.user.inventoryMenu,
					"The zombie must open the gate and leave the chest shut; the gate is " + scene.ground.level.getBlockState(gate)
							+ ", its guide has " + scene.user.containerMenu + " open");
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void theMilkAHandDrawsIsNotLost(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 425);
		Mob zombie = shaded(scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(0, 3), true));
		zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BUCKET, 2));
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 5), false);
		scene.steer(zombie).thenExecuteFor(LOOKS_FIRST_TICKS, () -> lookAt(scene, cow)).thenExecute(() -> {
			scene.client.press(MobCommand.PRESS_RIGHT, cow);
			scene.client.command(MobCommand.RELEASE_RIGHT);
			helper.assertTrue(zombie.getMainHandItem().is(Items.BUCKET) && zombie.getMainHandItem().getCount() == 1
					&& onTheGround(scene, zombie).is(Items.MILK_BUCKET),
					"One bucket must stay in the hand and the full one lie at its feet; in the hand "
							+ zombie.getMainHandItem() + ", on the ground " + onTheGround(scene, zombie));
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aWitchKeepsWhatWasHersBesideHerPotions(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 426);
		Mob witch = scene.ground.mob(EntityType.WITCH, scene.ground.at(0, 3), true);
		ItemStack gift = named(Items.EMERALD);
		scene.steer(witch).thenExecute(() -> {
			witch.setItemSlot(EquipmentSlot.MAINHAND, gift.copy());
			scene.client.pickPotion(0);
			helper.assertTrue(witch.getMainHandItem().is(Items.SPLASH_POTION) && ItemStack.matches(witch.getOffhandItem(), gift),
					"Her own thing must make room for the potion; she holds " + witch.getMainHandItem() + " and "
							+ witch.getOffhandItem());
			scene.pressPuppetKey(null);
		}).thenExecuteAfter(3, () -> helper.assertTrue(!witch.isHolding(Items.SPLASH_POTION)
				&& ItemStack.matches(witch.getOffhandItem(), gift) && items(scene, witch).isEmpty(),
				"Left alone, the witch must have her own thing and no potion of the bar; she holds " + witch.getMainHandItem()
						+ " and " + witch.getOffhandItem() + ", on the ground " + onTheGround(scene, witch))).thenSucceed();
	}

	// ----

	/** Daylight burns nobody with a hat on. */
	private static <T extends Mob> T shaded(T undead) {
		undead.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
		return undead;
	}

	private static ItemStack named(Item item) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Made by a player"));
		return stack;
	}

	private static void lookAt(PuppetScene scene, LivingEntity being) {
		scene.client.lookAt(being.getBoundingBox().getCenter());
		scene.client.tick();
	}

	/** Everything this creature lets fly from now on. */
	private static List<Projectile> shotsOf(PuppetScene scene, Mob shooter) {
		List<Projectile> shots = new ArrayList<>();
		scene.ground.listen(EntityJoinLevelEvent.class, event -> {
			if (event.getEntity() instanceof Projectile shot && shot.getOwner() == shooter) {
				shots.add(shot);
				scene.ground.onClose(shot::discard);
			}
		});
		return shots;
	}

	private static List<ItemEntity> items(PuppetScene scene, Mob around) {
		return scene.ground.level.getEntitiesOfClass(ItemEntity.class, around.getBoundingBox().inflate(6.0D), ItemEntity::isAlive);
	}

	/** The one stack that lies around the creature, or an empty one for none and for several. */
	private static ItemStack onTheGround(PuppetScene scene, Mob around) {
		List<ItemEntity> items = items(scene, around);
		return items.size() == 1 ? items.get(0).getItem() : ItemStack.EMPTY;
	}
}
