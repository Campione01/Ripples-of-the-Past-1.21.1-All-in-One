package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * AbilityInput.keyPressMob presses without a key, for a mob or for a player whose Stand moves by another's will. The id it
 * takes for the key was counted up from 1, and a player's keys are small numbers too: the second press since the server
 * started sat on the left mouse button of the player it was made for. An id of its own for every press also means that
 * nothing may be kept of one that is over: a mob that fights for hours would carry thousands.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ServerPressKeyGameTests {
	private static final short LEFT_BUTTON = InputKeyId.keyboardMouse(2, 0);

	private ServerPressKeyGameTests() {}

	@GameTest(template = "empty")
	public static void aPressTheServerMakesCostsItsUserNoClickOfTheirOwn(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			scene.client(InputEventType.PRESS_HOLD, 1);
			helper.assertTrue(scene.guards(), "Fixture: the user's own press did not raise the guard: " + scene.action());
			scene.client(InputEventType.RELEASE, 1);
			scene.idle();

			scene.server("punch", InputMethod.CLICK);
			helper.assertTrue(scene.action() != null && scene.action().ability == scene.power.getAbility("punch"),
					"Fixture: the server's press threw no punch: " + scene.action());
			scene.idle();
			helper.assertTrue(scene.pressesThatAreOver() == 1, "Fixture: a click is over with its action, but " + scene.pressesThatAreOver() + " are");
			AbilityInput.keyPressMob(scene.power.getAbility("punch"), scene.user, null, InputMethod.CLICK);
			helper.assertTrue(scene.pressesThatAreOver() == 0, "The server's next click left the one before it, long over, with its user");
			scene.idle();

			scene.client(InputEventType.PRESS_HOLD, 2);
			helper.assertTrue(scene.guards(), "The user's next press of their own left button was dropped after the server"
					+ " had pressed for them: " + scene.action());
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void aHoldTheServerMakesOutlastsItsUsersOwnClick(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			HeldInputEntry held = scene.server("guard", InputMethod.HOLD);
			helper.assertTrue(held != null && scene.guards(), "Fixture: the server's press raised no guard: " + scene.action());
			// the number the user's client gives its next press is the one the server has just used
			scene.client(InputEventType.PRESS_HOLD, held.generation);
			scene.client(InputEventType.RELEASE, held.generation);
			helper.assertTrue(scene.guards() && scene.held() == held,
					"The user's own click let go of the guard the server holds: " + scene.action());
			// no key has the server's id, but a changed client could name it
			scene.client(held.keyId, InputEventType.RELEASE, held.generation);
			scene.client(held.keyId, InputEventType.PRESS_HOLD, held.generation + 1);
			helper.assertTrue(scene.guards() && scene.held() == held,
					"A packet that named the server's own press reached the guard the server holds: " + scene.action());
			AbilityInput.keyRelease(held.keyId, scene.user);
			helper.assertTrue(!scene.guards() && scene.held() == null, "The server could not let go of its own hold: " + scene.action());
			helper.assertTrue(scene.user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(held.keyId) == 0L,
					"The server's press is over, and its user still remembers it");
		}
		helper.succeed();
	}

	private static final class Scene implements AutoCloseable {
		final FakePlayer user;
		final StandPower power;
		final LivingComponentAction standAction;
		private final AtomicInteger counter = counter();
		private final int countedBefore = counter.get();

		Scene(GameTestHelper helper) {
			user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ServerPress"));
			user.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2))));
			power = PowerClass.STAND.attachGet(user);
			try {
				helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the Stand's user");
				StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
				helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
						== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon Star Platinum");
				StandEntity stand = power.getSummonedStandEntity();
				stand.summonLockTicks = 0;
				stand.gradualSummonWeaknessTicks = 0;
				power.setStamina(power.getMaxStamina());
				standAction = LivingComponentAction.getComponent(stand);
			}
			catch (RuntimeException | AssertionError e) {
				GameTestPlayers.discardAfterFailedSetup(user);
				throw e;
			}
		}

		// the counted id would be the left button's, as it was for the second press after a server start
		HeldInputEntry server(String ability, InputMethod method) {
			counter.set(LEFT_BUTTON - 1);
			return AbilityInput.keyPressMob(power.getAbility(ability), user, null, method);
		}

		// what the user's client sends for its left button, the guard bound to it, in a tick of its own
		void client(InputEventType event, long generation) {
			client(LEFT_BUTTON, event, generation);
		}

		void client(short keyId, InputEventType event, long generation) {
			power.recomputeAvailableMoves();
			Ability guard = power.getAbility("guard");
			GameTestClientPackets.send(user, event == InputEventType.RELEASE
					? ClAbilityInputPacket.releaseHold(keyId, generation)
					: ClAbilityInputPacket.keyPress(keyId, generation, user, guard, event, 0), ClAbilityInputPacket.Handler::new);
		}

		void idle() {
			standAction.setAction(null, user, SyncType.NO_SYNC);
		}

		EntityActionInstance action() {
			return standAction.getAction();
		}

		boolean guards() {
			return action() != null && action().getPhase() == ActionPhase.PERFORM && action().ability == power.getAbility("guard");
		}

		HeldInputEntry held() {
			var keys = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys;
			return keys.isEmpty() ? null : keys.values().iterator().next();
		}

		long pressesThatAreOver() {
			return user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.values().stream()
					.filter(held -> held.action instanceof EntityActionInstance action && action.isOver()).count();
		}

		private static AtomicInteger counter() {
			try {
				Field field = AbilityInput.class.getDeclaredField("pseudoKey");
				field.setAccessible(true);
				return (AtomicInteger) field.get(null);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Fixture: AbilityInput.pseudoKey is not reachable", e);
			}
		}

		@Override
		public void close() {
			counter.set(countedBefore);
			user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).heldKeys.clear();
			GameTestPlayers.discardAfterFailedSetup(user);
		}
	}
}
