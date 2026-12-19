package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A phase shorter than a tick that the previous phase's carried-over progress passes over still runs its one tick. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ActionPhaseSkipGameTests {
	private ActionPhaseSkipGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aSkippedPhaseMayStopOrMoveOnItsAction(GameTestHelper helper) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ActionPhaseSkip"));
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		try {
			user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "setup: could not add the user");
			PowerClass.STAND.attachGet(user);
			LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);

			List<String> events = new ArrayList<>();
			EntityActionInstance stopped = start(helper, user, slot, events, null);
			tickUntilOver(slot, stopped);
			helper.assertTrue(stopped.isOver() && events.equals(List.of("WINDUP 0", "WINDUP 1", "PERFORM 0")),
					"An action that stopped in its skipped perform did not end there: " + events);

			events.clear();
			EntityActionInstance movedOn = start(helper, user, slot, events, ActionPhase.RECOVERY);
			tickUntilOver(slot, movedOn);
			helper.assertTrue(movedOn.isOver() && events.equals(List.of("WINDUP 0", "WINDUP 1", "PERFORM 0",
					"RECOVERY 0", "RECOVERY 1")),
					"An action that went on to its recovery from its skipped perform passed over that recovery: " + events);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	// 1.16 StandEntityTask.getTicksLeft, which Crazy Diamond's leave-object and misshaping punches wait on to near 1
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void anActionCountsItsTicksLeftDownToItsLastTick(GameTestHelper helper) {
		FakePlayer user = user(helper, "ActionTicksLeft");
		try {
			LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);
			EntityActionInstance action = start(helper, user, slot, new ArrayList<>(), ActionPhase.PERFORM, 2, 1, 3);
			List<Float> ticksLeft = new ArrayList<>();
			for (int tick = 0; tick < 20 && !action.isOver(); tick++) {
				ticksLeft.add(action.getActionTicksLeft());
				slot.tick();
			}
			helper.assertTrue(ticksLeft.equals(List.of(6.0F, 5.0F, 4.0F, 3.0F, 2.0F, 1.0F)),
					"An action of 2, 1 and 3 ticks counted these ticks left before each of its ticks: " + ticksLeft);
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aWindupShorterThanATickIsNeverSkippedBackwards(GameTestHelper helper) {
		FakePlayer user = user(helper, "ShortWindupSkip");
		try {
			LivingComponentAction slot = LivingComponentAction.getComponent(user, PowerClass.STAND);
			EntityActionInstance action = start(helper, user, slot, new ArrayList<>(), ActionPhase.PERFORM, 0.5F, 1, 1);
			action.skipWindupTime(user, 3);
			helper.assertTrue(action.getPhaseTick() >= 0,
					"A press resolved late moved a half-tick windup back to " + action.getPhaseTick());
		}
		finally {
			user.discard();
		}
		helper.succeed();
	}

	private static FakePlayer user(GameTestHelper helper, String name) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
		Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		user.moveTo(origin.x, origin.y, origin.z, 0.0F, 0.0F);
		user.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(user), "setup: could not add the user");
		PowerClass.STAND.attachGet(user);
		return user;
	}

	// a windup of a tick and a half, which leaves half a tick of progress to a perform half a tick long
	private static EntityActionInstance start(GameTestHelper helper, FakePlayer user, LivingComponentAction slot,
			List<String> events, ActionPhase fromPerform) {
		return start(helper, user, slot, events, fromPerform, 1.5F, 0.5F, 2);
	}

	private static EntityActionInstance start(GameTestHelper helper, FakePlayer user, LivingComponentAction slot,
			List<String> events, ActionPhase fromPerform, float windup, float perform, float recovery) {
		SkipAbility ability = new SkipAbility(ModStandAbilities.PUNCH.get(),
				new AbilityId(PowerClass.STAND, JojoMod.resLoc("star_platinum"), "action_phase_skip_test"), events, fromPerform,
				windup, perform, recovery);
		EntityActionInstance action = ability.initActionOnAbilityUse(helper.getLevel(), user, user, null);
		slot.setAction(action, user, SyncType.NO_SYNC);
		helper.assertTrue(action.getPhase() == ActionPhase.WINDUP && slot.getAction() == action,
				"setup: the test action is not the user's, in its windup: " + action.getPhase());
		return action;
	}

	private static void tickUntilOver(LivingComponentAction slot, EntityActionInstance action) {
		for (int tick = 0; tick < 20 && !action.isOver(); tick++) {
			slot.tick();
		}
	}

	private static final class SkipAbility extends EntityActionAbility {
		private SkipAbility(AbilityType<?> abilityType, AbilityId abilityId, List<String> events, ActionPhase fromPerform,
				float windup, float perform, float recovery) {
			super(abilityType, abilityId, ability -> new SkipAction(ability, events, fromPerform));
			setDefaultPhaseLength(ActionPhase.WINDUP, windup);
			setDefaultPhaseLength(ActionPhase.PERFORM, perform);
			setDefaultPhaseLength(ActionPhase.RECOVERY, recovery);
		}
	}

	private static final class SkipAction extends EntityActionInstance {
		private final List<String> events;
		// where the perform's tick sends the action, null to stop it, or PERFORM to let it run its course
		private final ActionPhase fromPerform;

		private SkipAction(EntityActionType ability, List<String> events, ActionPhase fromPerform) {
			super(ability);
			this.events = events;
			this.fromPerform = fromPerform;
		}

		@Override
		public void actionTick() {
			events.add(getPhase() + " " + (int) getPhaseTick());
			if (getPhase() == ActionPhase.PERFORM && fromPerform != ActionPhase.PERFORM) {
				if (fromPerform == null) {
					forceStop();
				}
				else {
					setPhaseStart(fromPerform);
				}
			}
		}
	}
}
