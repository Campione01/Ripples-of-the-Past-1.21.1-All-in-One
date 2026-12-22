package rotp.core.gametest;

import java.util.function.BiConsumer;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.HierophantPuppetAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** How Hierophant Green gets into a body, and that nothing of it is left behind whichever way it comes out again. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HierophantPuppetStateGameTests {
	private static final String TOLD = "jojo.message.hierophant_puppet.";
	private static final float TEAR_DAMAGE = 6.0F;

	private HierophantPuppetStateGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void theKeyLetsAPuppetGoUnharmed(GameTestHelper helper) {
		leaves(helper, 400, "The key", null, true, (scene, cow) -> scene.pressPuppetKey(null), (scene, cow) ->
				helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Let go, the cow was hurt to " + cow.getHealth()));
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void withShiftItTearsItsWayOut(GameTestHelper helper) {
		leaves(helper, 401, "The key with Shift", null, true, (scene, cow) -> {
			scene.user.setShiftKeyDown(true);
			scene.pressPuppetKey(null);
		}, (scene, cow) -> helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - TEAR_DAMAGE,
				"Torn from inside, the cow must lose " + TEAR_DAMAGE + " and has " + cow.getHealth()));
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aUserWhoWalksTooFarAwayLosesIt(GameTestHelper helper) {
		leaves(helper, 402, "Too far away", "too_far", false, (scene, cow) -> {
			double away = scene.hierophant().getMaxRangeForMovement(scene.user) + 5.0D;
			scene.user.moveTo(scene.user.getX(), scene.user.getY() + away, scene.user.getZ());
		}, null);
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aDeadBodyIsLeft(GameTestHelper helper) {
		leaves(helper, 403, "The body's death", null, true, (scene, cow) -> cow.kill(), null);
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aBodyThatIsNoLongerThereIsLeft(GameTestHelper helper) {
		leaves(helper, 404, "An unloaded body", "body_gone", false,
				(scene, cow) -> cow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK), null);
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aRecalledStandLeavesItsPuppet(GameTestHelper helper) {
		leaves(helper, 405, "The recalled Stand", null, false,
				(scene, cow) -> scene.power.getPowerType().forceUnsummon(scene.user, scene.power), null);
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void anotherStandsGripPullsItOutByTheMouth(GameTestHelper helper) {
		leaves(helper, 406, "Another Stand's grip", "driven_out", false, (scene, cow) -> {
			CreatureScene.TestPlayer rescuer = scene.ground.player("Rescuer", cow.position().add(3.0D, 0.0D, 0.0D));
			StandPower power = scene.ground.stand(rescuer, JojoMod.resLoc("star_platinum"), true);
			StandEntity stand = power.getSummonedStandEntity();
			StandEntity hierophant = scene.hierophant();
			stand.moveTo(cow.getX(), cow.getY(), cow.getZ() - 1.5D);
			stand.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
			stand.setYHeadRot(stand.getYRot());
			EntityActionInstance grab = ((EntityActionType) power.getAbility("grab"))
					.initActionOnAbilityUse(helper.getLevel(), rescuer, stand, null);
			LivingComponentAction.getComponent(stand).setAction(grab, rescuer, SyncType.NO_SYNC);
			grab.actionPerformStart();
			LivingEntity held = LivingComponentGrab.getEntityGrabbedBy(stand);
			scene.ground.onClose(() -> stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null));
			helper.assertTrue(held == hierophant && hierophant.isAlive(),
					"Star Platinum must hold Hierophant Green, not the cow; it holds " + held);
		}, (scene, cow) -> helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - TEAR_DAMAGE,
				"Pulled out by force, Hierophant Green tears the cow for " + TEAR_DAMAGE + "; it has " + cow.getHealth()));
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aBlowCallsTheUserBackAndTheSameKeyTakesOverAgain(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 407);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 4), true);
		Mob zombie = scene.ground.mob(EntityType.ZOMBIE, scene.ground.at(-6, 0), false);
		scene.goInto(cow).thenExecute(() -> {
			scene.user.hurt(scene.ground.mobAttack(zombie), 1.0F);
			helper.assertTrue(!scene.isSteered(cow) && SteeredMob.of(cow) == null
					&& HierophantPuppetAbility.hasPuppetUnderControl(scene.power),
					"Struck, the user must have their own eyes back while Hierophant Green stays inside");
			scene.pressManualControl();
			helper.assertTrue(scene.isInside(cow), "The manual control key must take the body over again");
		}).thenSucceed();
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void aRefusalSaysWhyAndChangesNothing(GameTestHelper helper) {
		PuppetScene scene = new PuppetScene(helper, 408);
		scene.user.pvp = false;
		Pig ridden = scene.ground.mob(EntityType.PIG, scene.ground.at(3, 3), true);
		// a fake player never rides
		Player rider = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		rider.moveTo(ridden.position());
		scene.ground.onClose(rider::discard);
		CreatureScene.TestPlayer owner = scene.ground.player("Owner", scene.ground.at(-9, 0));
		helper.assertTrue(helper.getLevel().addFreshEntity(rider) && rider.startRiding(ridden, true), "Fixture: nobody rides the pig");
		Mob boss = scene.ground.mob(EntityType.WARDEN, scene.ground.at(-3, 4), true);
		Mob pet = scene.ground.tamed(EntityType.WOLF, owner, scene.ground.at(0, 5), true);
		Mob far = scene.ground.mob(EntityType.COW, scene.ground.at(0, 13), true);
		LivingEntity armour = scene.ground.entity(EntityType.ARMOR_STAND, scene.ground.at(2, -3));
		float stamina = scene.power.getStamina();
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(scene.hierophant().summonLockTicks <= 0, "Fixture: the summon goes on"))
				.thenExecute(() -> {
					refused(scene, null, "puppet_nobody");
					refused(scene, armour, "puppet_no_body");
					refused(scene, ridden, "puppet_ridden");
					refused(scene, boss, "puppet_strong_will");
					refused(scene, pet, "puppet_not_yours");
					refused(scene, far, "target_too_far");
					helper.assertTrue(scene.power.getStamina() >= stamina, "A refusal cost stamina");
				}).thenSucceed();
	}

	private static void refused(PuppetScene scene, LivingEntity aimed, String textKey) {
		scene.user.actionBar.clear();
		scene.pressPuppetKey(aimed);
		scene.helper.assertTrue(scene.user.lastToldKey("jojo.message.action_condition." + textKey)
				&& LivingComponentAction.getComponent(scene.hierophant()).getAction() == null
				&& !HierophantPuppetAbility.hasPuppetUnderControl(scene.power),
				"The press at " + aimed + " must be refused with " + textKey + "; told " + scene.user.actionBar + ", action "
						+ LivingComponentAction.getComponent(scene.hierophant()).getAction());
	}

	private static void leaves(GameTestHelper helper, int lane, String way, String told, boolean staysInHand,
			BiConsumer<PuppetScene, Mob> leave, BiConsumer<PuppetScene, Mob> after) {
		PuppetScene scene = new PuppetScene(helper, lane);
		Mob cow = scene.ground.mob(EntityType.COW, scene.ground.at(0, 4), true);
		StandEntity[] hierophant = new StandEntity[1];
		scene.goInto(cow).thenExecute(() -> {
			hierophant[0] = scene.hierophant();
			scene.user.actionBar.clear();
			leave.accept(scene, cow);
		}).thenExecuteAfter(3, () -> {
			scene.assertReleased(cow, hierophant[0], staysInHand ? hierophant[0] : null, way);
			helper.assertTrue(scene.user.getHealth() == scene.user.getMaxHealth(), way + " hurt the user");
			helper.assertTrue(told != null ? scene.user.lastToldKey(TOLD + told) : scene.user.actionBar.isEmpty(),
					way + " must tell the user " + told + "; they were told " + scene.user.actionBar);
			if (after != null) {
				after.accept(scene, cow);
			}
		}).thenSucceed();
	}
}
