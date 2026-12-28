package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.authlib.GameProfile;

import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.item.TommyGunItem;
import rotp.core.subsystems.entity_puppetcontrol.mob.MobCommand;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.UtilFunctions;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Whether a body may use a hand now, as a trigger with a packet of its own asks it (LivingHandUseBlockers.canUseHand). */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HandUseGameTests {
	private static final Set<Entity> FROZEN = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Map<Entity, InteractionHand> LOCKED = new WeakHashMap<>();
	private static final Map<Entity, InteractionHand> REFUSED = new WeakHashMap<>();

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_hand_use_freeze"),
				entity -> FROZEN.contains(entity) ? 0 : EntityTimeRates.NO_RATE);
		LivingHandUseBlockers.register(JojoMod.resLoc("gametest_locked_hand"),
				(entity, hand) -> LOCKED.get(entity) == hand);
		LivingHandUseBlockers.registerItemUse(JojoMod.resLoc("gametest_refused_item_use"),
				(entity, hand) -> REFUSED.get(entity) == hand);
	}

	private HandUseGameTests() {}

	// one tick: the stop ends in it, so no neighbour cell is held
	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aHandThatCannotActIsRefusedInOnePlace(GameTestHelper helper) {
		Player user = player(helper);
		List<String> wrong = new ArrayList<>();
		expect(wrong, user, "nothing holds the user", "MAIN_HAND OFF_HAND");

		user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
		expect(wrong, user, "stunned", "");
		user.removeEffect(ModStatusEffects.STUN);

		FROZEN.add(user);
		expect(wrong, user, "own clock standing", "");
		FROZEN.remove(user);

		Player stopper = player(helper);
		TimeStopState stops = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
		try {
			helper.assertTrue(stops.tryPutInstance(TimeStopState.Instance.of(stopper.getId(), 20, 20, user.chunkPosition(), 1,
					stopper, "gametest_hand_use")) && stops.shouldFreeze(user), "Fixture: the stop does not hold the user");
			expect(wrong, user, "stopped in time", "");
		}
		finally {
			stops.removeInstance(stopper.getId());
		}

		LOCKED.put(user, InteractionHand.MAIN_HAND);
		expect(wrong, user, "main hand locked", "OFF_HAND");
		LOCKED.remove(user);

		REFUSED.put(user, InteractionHand.OFF_HAND);
		expect(wrong, user, "item use of the off hand refused", "MAIN_HAND");
		REFUSED.remove(user);

		Boat boat = helper.spawn(EntityType.BOAT, new BlockPos(1, 2, 1));
		helper.assertTrue(user.startRiding(boat, true) && user.getControlledVehicle() == boat,
				"Fixture: the user does not steer the boat");
		expect(wrong, user, "sitting in a boat", "MAIN_HAND OFF_HAND");
		user.zza = -1.0F;
		expect(wrong, user, "rowing back", "");
		user.zza = 0.0F;
		user.xxa = 1.0F;
		expect(wrong, user, "turning the boat", "");
		user.stopRiding();
		boat.discard();
		expect(wrong, user, "walking", "MAIN_HAND OFF_HAND");
		helper.assertTrue(wrong.isEmpty(), "Hands that may be used: " + String.join("; ", wrong));
		helper.succeed();
	}

	/** Vanilla's use asks the right-click event, so its weapons and those of mods that use it need no question of their own. */
	@GameTest(template = "empty")
	public static void aStunnedPlayerRaisesNoVanillaWeapon(GameTestHelper helper) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HandUse"));
		user.setGameMode(GameType.SURVIVAL);
		user.moveTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		user.getInventory().setItem(9, new ItemStack(Items.ARROW, 8));
		for (ItemStack weapon : List.of(new ItemStack(Items.BOW), new ItemStack(Items.CROSSBOW), new ItemStack(Items.TRIDENT),
				new ItemStack(Items.SHIELD), TommyGunItem.fullAmmoStack())) {
			helper.assertTrue(use(user, weapon).consumesAction() && user.isUsingItem(), "Fixture: " + weapon + " was not raised");
			user.stopUsingItem();
			user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
			InteractionResult stunned = use(user, weapon);
			helper.assertTrue(stunned == InteractionResult.FAIL && !user.isUsingItem(),
					"A stunned player raised " + weapon + ": " + stunned);
			user.removeEffect(ModStatusEffects.STUN);
		}
		helper.succeed();
	}

	/** The bow and its like go on, as vanilla has them: only the core's own gun asks again as it fires. */
	@GameTest(template = "empty")
	public static void aStunEndsTheTommyGunsFire(GameTestHelper helper) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HandUse"));
		user.setGameMode(GameType.SURVIVAL);
		user.moveTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		user.setXRot(-90.0F);
		ItemStack gun = TommyGunItem.fullAmmoStack();
		try {
			helper.assertTrue(use(user, gun).consumesAction() && user.isUsingItem(), "Fixture: the gun was not raised");
			gun.onUseTick(user.level(), user, 100);
			helper.assertTrue(TommyGunItem.getAmmo(gun) == TommyGunItem.MAX_AMMO - 1 && user.isUsingItem(),
					"Fixture: the gun did not fire: " + TommyGunItem.getAmmo(gun));
			user.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 40));
			gun.onUseTick(user.level(), user, 98);
			helper.assertTrue(TommyGunItem.getAmmo(gun) == TommyGunItem.MAX_AMMO - 1 && !user.isUsingItem(),
					"A stunned player went on firing: rounds " + TommyGunItem.getAmmo(gun) + ", using " + user.isUsingItem());
			user.removeEffect(ModStatusEffects.STUN);
			use(user, gun);
			gun.onUseTick(user.level(), user, 100);
			helper.assertTrue(TommyGunItem.getAmmo(gun) == TommyGunItem.MAX_AMMO - 2, "The gun does not fire after the stun");
		}
		finally {
			user.stopUsingItem();
			user.level().getEntitiesOfClass(TommyGunBulletEntity.class, user.getBoundingBox().inflate(4.0D),
					bullet -> bullet.getOwner() == user).forEach(Entity::discard);
		}
		helper.succeed();
	}

	private static InteractionResult use(FakePlayer user, ItemStack weapon) {
		user.setItemInHand(InteractionHand.MAIN_HAND, weapon);
		return user.gameMode.useItem(user, user.level(), weapon, InteractionHand.MAIN_HAND);
	}

	/** A Stand that needs a hand, and Hamon that needs an empty one, ask whether it is free: a refused item use is not that. */
	@GameTest(template = "empty")
	public static void aRefusedItemUseLeavesTheHandFree(GameTestHelper helper) {
		Player user = player(helper);
		REFUSED.put(user, InteractionHand.MAIN_HAND);
		LOCKED.put(user, InteractionHand.OFF_HAND);
		helper.assertTrue(UtilFunctions.isHandFree(user, InteractionHand.MAIN_HAND)
				&& !LivingHandUseBlockers.isBlocked(user, InteractionHand.MAIN_HAND),
				"A refused item use took the empty hand itself");
		helper.assertTrue(!UtilFunctions.isHandFree(user, InteractionHand.OFF_HAND), "A locked hand counts as free");
		helper.succeed();
	}

	/** Its guide opens a gate, keeps the button down and looks away: the bucket is used in the creature's own tick. */
	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aSteeredZombiePoursTheBucketInItsHand(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 434);
		Mob zombie = scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(0, 3), true);
		// daylight burns nobody with a hat on
		zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
		zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WATER_BUCKET));
		BlockPos gate = scene.ground.blockAt(-1, 5);
		BlockPos hole = scene.ground.blockAt(0, 4).below();
		scene.steer(zombie).thenExecute(() -> {
			scene.ground.block(gate, Blocks.OAK_FENCE_GATE.defaultBlockState());
			scene.ground.block(hole, Blocks.AIR.defaultBlockState());
			scene.client.pressAt(MobCommand.PRESS_RIGHT, gate);
			helper.assertTrue(helper.getLevel().getBlockState(gate).getValue(FenceGateBlock.OPEN), "Fixture: the gate stayed shut");
			scene.client.lookAt(Vec3.atCenterOf(hole));
		}).thenWaitUntil(() -> {
			scene.client.tick();
			helper.assertTrue(helper.getLevel().getFluidState(hole).isSource() && zombie.getMainHandItem().is(Items.BUCKET),
					"The zombie must pour its water where it looks; there is " + helper.getLevel().getBlockState(hole)
							+ ", in its hand " + zombie.getMainHandItem());
		}).thenSucceed();
	}

	private static Player player(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		player.moveTo(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
		return player;
	}

	private static void expect(List<String> wrong, Player user, String when, String hands) {
		List<String> usable = new ArrayList<>();
		for (InteractionHand hand : InteractionHand.values()) {
			if (LivingHandUseBlockers.canUseHand(user, hand)) {
				usable.add(hand.name());
			}
		}
		String found = String.join(" ", usable);
		if (!found.equals(hands)) {
			wrong.add(when + ": [" + found + "], not [" + hands + "]");
		}
	}
}
