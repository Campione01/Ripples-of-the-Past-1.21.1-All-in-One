package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.creature.CreatureAim;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.impl.stands.crazydiamond.CrazyDBloodCutterEntity;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClStandManualMovementPacket;
import rotp.core.subsystems.entity_useitem.ClStandClickPacket;
import rotp.core.subsystems.entity_useitem.HitResultSync;
import rotp.core.subsystems.target.ActionTarget;

/**
 * The owner, 2026-12-31: while a Stand is steered from afar its user's body stands level and still, and the Stand looks by its
 * player alone. The user looks south below, the steered Stand west, some way above: what goes by the wrong look goes south.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteeredStandLookGameTests {
	private static final float STAND_YAW = 90.0F;
	private static final float USER_YAW = 0.0F;
	/** Every scene plays within one tick, one after the other: they all reach past their cells. */
	private static final int STAND_ABOVE_USER_BLOCKS = 10;
	private static final int PUPPET_LANE = 470;
	private static final short KEY = 24;

	private SteeredStandLookGameTests() {}

	@GameTest(template = "empty")
	public static void theBodyStandsLevelAndStillWhileItsStandIsSteered(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "star_platinum")) {
			ServerPlayer user = scene.user;
			StandEntityManualControlToggle.on(scene.level, scene.stand);
			assertSinksIntoTheLevelLook(helper, user, "with the Stand taken over");

			scene.turnStand(130.0F, 35.0F);
			scene.stand.tick();
			user.hurt(user.damageSources().generic(), 1.0F);
			ticks(user, 5);
			assertLevel(helper, user, "While the Stand turned and the body was struck");
			helper.assertTrue(near(scene.stand.getYRot(), 130.0F) && near(scene.stand.getXRot(), 35.0F), "The Stand left its player's look: " + of(scene.stand));

			user.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(40.0F, -90.0F, user.onGround()));
			ticks(user, 4);
			assertLevel(helper, user, "After a late packet with the old look");

			Boat boat = new Boat(scene.level, user.getX(), user.getY(), user.getZ());
			boat.setNoGravity(true);
			helper.assertTrue(scene.level.addFreshEntity(boat) && user.startRiding(boat, true), "Fixture: the user does not sit in the boat");
			user.setXRot(50.0F);
			user.setYBodyRot(user.getYRot() - 30.0F);
			ticks(user, 4);
			helper.assertTrue(near(user.getXRot(), 0.0F) && near(user.yBodyRot, user.getYRot() - 30.0F),
					"In a vehicle the pitch alone is ours: " + of(user));
			user.stopRiding();

			StandEntityManualControlToggle.off(scene.level, scene.stand, false);
			assertFree(helper, user, "its player came back from the Stand");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void theBodyStandsLevelWhileItsPlayerSteersAPuppet(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, PUPPET_LANE);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 4), true);
		scene.goInto(cow).thenExecute(() -> {
			assertSinksIntoTheLevelLook(helper, scene.user, "with a puppet in hand");
			// out of the cow the player has Hierophant Green in hand again, and lets go of it too
			scene.pressPuppetKey(null);
		}).thenWaitUntil(() -> helper.assertTrue(!scene.isSteered(cow), "Fixture: the cow is still steered")).thenExecute(() -> {
			scene.pressManualControl();
			assertFree(helper, scene.user, "the puppet and the Stand were let go");
		}).thenSucceed();
	}

	/**
	 * The player's own client goes by the puppet's reins alone: Hierophant Green, which the server has as steered all the while,
	 * is not what that client steers.
	 */
	@GameTest(template = "empty")
	public static void theReinsOfAPuppetAloneHoldTheBodyLevel(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "star_platinum")) {
			Cow cow = scene.cow(scene.user.position().add(0, 0, 3));
			helper.assertTrue(EntityComponentController.tryControl(scene.user, cow, EntityComponentController.TYPE_MOB)
					&& !scene.stand.isManuallyControlled(), "Fixture: the cow is not steered");
			assertSinksIntoTheLevelLook(helper, scene.user, "with a puppet's reins in hand");
			EntityComponentController.setControlTarget(scene.user, null, null);
			assertFree(helper, scene.user, "the reins were let go");
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theBodyStandsLevelWhileItsConsciousnessIsSplitOff(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "star_platinum")) {
			ServerPlayer user = scene.user;
			helper.assertTrue(user.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 100)), "Fixture: no split consciousness");
			assertSinksIntoTheLevelLook(helper, user, "with the consciousness split off");
			user.removeEffect(ModStatusEffects.SENSORY_OVERLOAD);
			assertFree(helper, user, "the consciousness came back");
		}
		helper.succeed();
	}

	private static void assertSinksIntoTheLevelLook(GameTestHelper helper, ServerPlayer user, String when) {
		look(user, 40.0F, -90.0F);
		user.setYBodyRot(0.0F);
		user.doTick();
		helper.assertTrue(user.getXRot() > -90.0F && user.getXRot() < 0.0F,
				"The body must sink into the level look, not jump, " + when + ": " + of(user));
		ticks(user, 3);
		assertLevel(helper, user, "After four ticks " + when);
	}

	private static void assertFree(GameTestHelper helper, ServerPlayer user, String after) {
		look(user, 40.0F, -30.0F);
		user.setYBodyRot(20.0F);
		ticks(user, 2);
		helper.assertTrue(near(user.getXRot(), -30.0F) && near(user.yBodyRot, 20.0F), "The body is still held after " + after + ": " + of(user));
	}

	@GameTest(template = "empty")
	public static void aSteeredStandPlacesABlockWhereItLooks(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "star_platinum")) {
			scene.steerWest();
			BlockPos wall = BlockPos.containing(scene.stand.getEyePosition()).west(4);
			BlockPos before = wall.east();
			var oldWall = scene.level.getBlockState(wall);
			var oldBefore = scene.level.getBlockState(before);
			try {
				scene.level.setBlockAndUpdate(before, Blocks.AIR.defaultBlockState());
				scene.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
				scene.stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COBBLESTONE, 2));
				// what the client's pick meets with the Stand as its camera
				HitResult aimed = scene.stand.pick(scene.user.blockInteractionRange(), 1.0F, false);
				ClStandClickPacket click = new ClStandClickPacket(new HitResultSync(aimed), 1L, InteractionHand.MAIN_HAND, InteractionHand.OFF_HAND);
				new ClStandClickPacket.Handler(click.type().id()).handle(click, scene.context());
				helper.assertTrue(scene.level.getBlockState(before).is(Blocks.COBBLESTONE) && scene.stand.getMainHandItem().getCount() == 1,
						"The steered Stand did not place its block at " + before + ", where it looks: " + scene.level.getBlockState(before));
			}
			finally {
				scene.level.setBlockAndUpdate(before, oldBefore);
				scene.level.setBlockAndUpdate(wall, oldWall);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void theWorldThrowsItsKnivesWhereItLooks(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "the_world")) {
			scene.steerWest();
			scene.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.KNIFE.get(), 16));
			scene.user.getMainHandItem().use(scene.level, scene.user, InteractionHand.MAIN_HAND);
			List<KnifeEntity> thrown = scene.entities.made(KnifeEntity.class).stream()
					.filter(knife -> knife.distanceToSqr(scene.stand.getEyePosition()) < 1.0D).toList();
			helper.assertTrue(!thrown.isEmpty(), "Fixture: The World threw no knife along");
			for (KnifeEntity knife : thrown) {
				assertFliesWest(helper, knife);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void crazyDiamondShootsAndHomesWhereItLooks(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "crazy_diamond")) {
			scene.steerWest();
			Cow west = scene.cow(scene.stand.getEyePosition().add(-6, 0, 0));
			Cow south = scene.cow(scene.user.getEyePosition().add(0, 0, 6));
			for (Cow cow : List.of(south, west)) {
				StandEffectInstance drops = ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get().create(scene.level).withTarget(cow);
				scene.power.userStandEffects.addEffect(drops);
			}
			Entity homedAt = UserStandEffects.getEffectLookedAt(scene.power, ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get(), 64, scene.user)
					.map(StandEffectInstance::getTarget).orElse(null);
			helper.assertTrue(homedAt == west, "Block Bullet homes at " + homedAt + " and not at the cow the Stand looks at");

			EntityActionInstance shot = ((EntityActionAbility) scene.power.getAbility("blood_cutter"))
					.initActionOnAbilityUse(scene.level, scene.user, scene.stand, null);
			LivingComponentAction component = LivingComponentAction.getComponent(scene.stand);
			component.setAction(shot, scene.user, SyncType.NO_SYNC);
			for (int tick = 0; tick < 20 && shot.getPhase() != ActionPhase.RECOVERY && !shot.isOver(); tick++) {
				component.tick();
			}
			List<CrazyDBloodCutterEntity> cutters = scene.entities.made(CrazyDBloodCutterEntity.class);
			helper.assertTrue(cutters.size() == 1, "Fixture: one blood cutter, not " + cutters);
			assertFliesWest(helper, cutters.get(0));
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void crazyDiamondsFinisherTakesThePartItLooksAt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "crazy_diamond")) {
			scene.steerWest();
			// the level line of the Stand's eyes meets the head; the user, far below, looks level under the cow's feet
			Cow west = scene.cow(scene.stand.getEyePosition().add(-2, -1.3, 0));
			LivingComponentAction.getComponent(scene.stand).entityAim.setTarget(new ActionTarget(west));
			EntityActionInstance finisher = scene.press("finisher");
			Vec3 turnsTo = finisher.getStandLookTargetPosition(scene.stand, new ActionTarget(west));
			helper.assertTrue(turnsTo != null && turnsTo.distanceTo(new Vec3(west.getX(), west.getY(1.0D), west.getZ())) < 1.0E-6D,
					"The finisher took the part at " + turnsTo + " and not the head the steered Stand looks at, the cow stands at " + west.position());
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aMoveThatLocksTheSteeredStandsPlaceLeavesItItsLook(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "silver_chariot")) {
			scene.steerWest();
			scene.press("dash_attack");
			helper.assertTrue(!scene.stand.canMoveManually(), "Fixture: the dash does not lock the movement of the Stand");
			Vec3 at = scene.stand.position();
			scene.send(new ClStandManualMovementPacket(at.x + 0.5, at.y, at.z, 20.0F, 130.0F, true));
			helper.assertTrue(near(scene.stand.getYRot(), 130.0F) && near(scene.stand.getXRot(), 20.0F) && scene.stand.position().equals(at),
					"While it dashes the Stand must turn with its player's look and not go by their keys: " + of(scene.stand)
							+ ", from " + at + " to " + scene.stand.position());
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void anOrderGoesToWhatTheSteeredStandLooksAt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper, "gold_experience")) {
			scene.steerWest();
			Cow west = scene.cow(scene.stand.getEyePosition().add(-6, -0.7, 0));
			scene.cow(scene.user.getEyePosition().add(0, -0.7, 6));
			HitResult aimed = CreatureAim.aim(scene.user);
			helper.assertTrue(aimed instanceof EntityHitResult hit && hit.getEntity() == west, "The order is aimed at " + aimed.getLocation()
					+ " and not at the cow before the Stand");
			FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
			try {
				CreatureAim.writeAim(wire, aimed);
				helper.assertTrue(CreatureAim.readAim(wire, scene.user) instanceof EntityHitResult read && read.getEntity() == west
						&& CreatureAim.isPanelTarget(scene.user, west), "The server does not take the cow before the Stand");
			}
			finally {
				wire.release();
			}
		}
		helper.succeed();
	}

	private static void look(ServerPlayer user, float yRot, float xRot) {
		user.setYRot(yRot);
		user.setYHeadRot(yRot);
		user.setXRot(xRot);
	}

	// a server player is ticked by its connection, which these have not
	private static void ticks(ServerPlayer user, int ticks) {
		for (int tick = 0; tick < ticks; tick++) {
			user.doTick();
		}
	}

	private static void assertLevel(GameTestHelper helper, ServerPlayer user, String when) {
		helper.assertTrue(near(user.getXRot(), 0.0F) && near(user.getYRot(), 40.0F) && near(user.getYHeadRot(), 40.0F)
				&& near(user.yBodyRot, 40.0F), when + " the body must look straight ahead at yaw 40: " + of(user));
	}

	private static boolean near(float degrees, float expected) {
		return Math.abs(Mth.wrapDegrees(degrees - expected)) < 0.01F;
	}

	private static String of(net.minecraft.world.entity.LivingEntity entity) {
		return "pitch " + entity.getXRot() + ", yaw " + entity.getYRot() + ", head " + entity.getYHeadRot() + ", body " + entity.yBodyRot;
	}

	private static void assertFliesWest(GameTestHelper helper, Entity thrown) {
		Vec3 way = thrown.getDeltaMovement().normalize();
		helper.assertTrue(way.x < -0.5D && Math.abs(way.z) < 0.7D, thrown + " flies " + way + " and not west, where the Stand looks");
	}

	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final SceneEntities entities;
		final ServerPlayer user;
		final StandPower power;
		final StandEntity stand;

		Scene(GameTestHelper helper, String standName) {
			this.helper = helper;
			level = helper.getLevel();
			entities = new SceneEntities(level);
			Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
			user = GameTestPlayers.addServerPlayer(helper, "SteersAfar", at, packet -> {});
			try {
				user.setNoGravity(true);
				look(user, USER_YAW, 0.0F);
				StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(standName));
				power = PowerClass.STAND.attachGet(user);
				helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Fixture: could not summon " + standName);
				stand = power.getSummonedStandEntity();
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
				power.setStamina(power.getMaxStamina());
			}
			catch (RuntimeException | Error e) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw e;
			}
		}

		void steerWest() {
			StandEntityManualControlToggle.on(level, stand);
			stand.setPos(user.position().add(0, STAND_ABOVE_USER_BLOCKS, 0));
			turnStand(STAND_YAW, 0.0F);
			helper.assertTrue(stand.isManuallyControlled() && near(stand.getYRot(), STAND_YAW), "Fixture: the Stand is not steered west: " + of(stand));
		}

		/** As the mouse of its player turns it, through the packet of their client. */
		void turnStand(float yRot, float xRot) {
			send(new ClStandManualMovementPacket(stand.getX(), stand.getY(), stand.getZ(), xRot, yRot, true));
			// as the Stand's own next tick puts it, which would also bring it back within its range
			stand.setYHeadRot(stand.getYRot());
		}

		void send(ClStandManualMovementPacket move) {
			new ClStandManualMovementPacket.Handler(move.type().id()).handle(move, context());
		}

		EntityActionInstance press(String abilityName) {
			power.setResolveLevel(4);
			power.getCurTypeData()._lockedAbilities.remove(abilityName);
			Ability ability = power.getAbility(abilityName);
			AbilityInput.keyPress(KEY, ability, user, null, InputMethod.CLICK, 0, BufferingState.clickCanBuffer(), ability.getAbilityId());
			AbilityInput.keyRelease(KEY, user);
			EntityActionInstance action = LivingComponentAction.getComponent(stand).getAction();
			helper.assertTrue(action != null && action.ability == ability, "Fixture: " + abilityName + " did not start, but " + action);
			return action;
		}

		IPayloadContext context() {
			return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
					new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
						if (method.getName().equals("player")) {
							return user;
						}
						throw new UnsupportedOperationException("Fixture: the handler asked the context for " + method.getName());
					});
		}

		Cow cow(Vec3 at) {
			Cow cow = EntityType.COW.create(level);
			helper.assertTrue(cow != null, "Fixture: could not create a cow");
			cow.setNoAi(true);
			cow.setNoGravity(true);
			cow.moveTo(at.x, at.y, at.z, 0, 0);
			helper.assertTrue(level.addFreshEntity(cow), "Fixture: could not add a cow");
			return cow;
		}

		@Override
		public void close() {
			if (stand.isManuallyControlled()) {
				StandEntityManualControlToggle.off(level, stand, false);
			}
			stand.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			GameTestPlayers.discardAfterFailedSetup(user);
			entities.discard();
		}
	}
}
