package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import rotp.core.JojoModConfig;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.hierophant.HierophantPuppetAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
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
		List<Packet<?>> told = new ArrayList<>();
		ServerEntity[] tracker = new ServerEntity[1];
		leaves(helper, 400, "The key", null, true, (scene, cow) -> {
			tracker[0] = new ServerEntity(scene.ground.level, cow, 1, false, told::add);
			tracker[0].sendChanges();
			told.clear();
			scene.pressPuppetKey(null);
		}, (scene, cow) -> {
			helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Let go, the cow was hurt to " + cow.getHealth());
			// its guide's client left out the steps told meanwhile and cannot count on from them
			tracker[0].sendChanges();
			helper.assertTrue(told.stream().anyMatch(ClientboundTeleportEntityPacket.class::isInstance),
					"Let go, the cow's whole place must be told and not its next step; told " + told);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 140)
	public static void withShiftItTearsItsWayOut(GameTestHelper helper) {
		leaves(helper, 401, "The key with Shift", null, true, (scene, cow) -> {
			// the client reports this key before the press that comes with it
			StandManualInput.setServerVariationKey(scene.user, true);
			scene.ground.onClose(() -> StandManualInput.clear(scene.user));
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
		leaves(helper, 406, "Another Stand's grip", "driven_out", false, (scene, cow) -> scene.pullItOutOf(cow),
				(scene, cow) -> helper.assertTrue(cow.getHealth() == cow.getMaxHealth() - TEAR_DAMAGE,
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
		CreatureScene.TestPlayer somebody = scene.ground.player("Somebody", scene.ground.at(-3, -2));
		SteeredPlayerClient.of(somebody);
		float stamina = scene.power.getStamina();
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(scene.hierophant().summonLockTicks <= 0, "Fixture: the summon goes on"))
				.thenExecute(() -> {
					scene.assertRefused(null, "puppet_nobody");
					scene.assertRefused(armour, "puppet_no_body");
					scene.assertRefused(ridden, "puppet_ridden");
					scene.assertRefused(boss, "puppet_strong_will");
					scene.assertRefused(pet, "puppet_not_yours");
					scene.assertRefused(far, "target_too_far");
					scene.assertRefused(somebody, "puppet_no_foe");
					scene.user.pvp = true;
					withPlayersLeftAlone(() -> scene.assertRefused(somebody, "puppet_no_players"));
					somebody.setGameMode(GameType.CREATIVE);
					scene.assertRefused(somebody, "puppet_no_body");
					somebody.setGameMode(GameType.SURVIVAL);
					scene.ground.team("friends", false, scene.user, somebody);
					scene.assertRefused(somebody, "puppet_no_foe");
					helper.assertTrue(scene.power.getStamina() >= stamina, "A refusal cost stamina");
				}).thenSucceed();
	}

	private static void withPlayersLeftAlone(Runnable test) {
		ModConfigSpec.ConfigValue<Boolean> onPlayers =
				JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "puppetOnPlayers"));
		boolean before = onPlayers.get();
		onPlayers.set(false);
		try {
			test.run();
		}
		finally {
			onPlayers.set(before);
		}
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
