package rotp.core.gametest;

import java.util.UUID;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.timestop.TimeStopState;
import com.mojang.authlib.GameProfile;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R778: a grabbed player is let go after LivingComponentGrab.PLAYER_GRAB_LIMIT_TICKS of their own time, a creature never. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerGrabLimitGameTests {
	private static final int LIMIT = LivingComponentGrab.PLAYER_GRAB_LIMIT_TICKS;

	private PlayerGrabLimitGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 160, batch = "player_grab_limit")
	public static void aGrabbedPlayerIsLetGoAndACreatureIsNot(GameTestHelper helper) {
		Grabber onPlayer = new Grabber(helper, new BlockPos(1, 2, 1));
		Grabber onCow = new Grabber(helper, new BlockPos(6, 2, 1));
		LivingEntity player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Cow cow = EntityType.COW.create(helper.getLevel());
		onPlayer.grabByTheMove(player);
		onCow.grabByTheMove(cow);
		helper.runAfterDelay(LIMIT - 10, () -> {
			helper.assertTrue(onPlayer.holds(player), "The player was let go before the limit: " + player + ", " + onPlayer.stand);
			helper.assertTrue(onCow.holds(cow), "The cow was let go: " + cow + ", " + onCow.stand);
		});
		helper.runAfterDelay(LIMIT + 10, () -> {
			boolean free = !onPlayer.holds(player) && LivingComponentGrab.getEntityGrabbing(player) == null;
			boolean held = onCow.holds(cow);
			onPlayer.close(player);
			onCow.close(cow);
			helper.assertTrue(free, "The player was still held after the limit");
			helper.assertTrue(held, "The cow was let go like a player");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 80, batch = GameTestBatches.TIME_STOP)
	public static void stoppedTimeDoesNotCountForTheGrabbedPlayer(GameTestHelper helper) {
		Grabber grabber = new Grabber(helper, new BlockPos(2, 2, 2));
		LivingEntity player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		TimeStopState state = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
		int stop = -grabber.stand.getId() * 4;
		try {
			grabber.place(player);
			grabber.grab().setGrabTarget(player);
			var life = player.getData(ModDataAttachmentTypes.DATA_EVENT_HELPER.get());
			for (int tick = 0; tick < LIMIT / 2; tick++) life.onTick();
			helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(stop, 200, 200, new ChunkPos(player.blockPosition()), 2,
					grabber.user.getId(), "player_grab_test", grabber.user.getId(), 0)) && state.shouldFreeze(player),
					"Setup: the grabbed player is not frozen");
			for (int tick = 0; tick < 2 * LIMIT; tick++) life.onTick();
			helper.assertTrue(grabber.holds(player), "The ticks in stopped time were counted");
			state.removeInstance(stop);
			helper.assertTrue(grabber.holds(player), "The end of the stop let the player go");
			for (int tick = 1; tick < LIMIT - LIMIT / 2; tick++) life.onTick();
			helper.assertTrue(grabber.holds(player), "The time before the stop was counted twice");
			life.onTick();
			helper.assertTrue(!grabber.holds(player), "After the stop the limit no longer held");
		}
		finally {
			state.removeInstance(stop);
			grabber.close(player);
		}
		helper.succeed();
	}

	/** A Star Platinum user whose Stand is out. */
	private static final class Grabber {
		private final GameTestHelper helper;
		private final FakePlayer user;
		private final StandPower power;
		private final StandEntity stand;
		private final Vec3 origin;

		private Grabber(GameTestHelper helper, BlockPos at) {
			this.helper = helper;
			origin = Vec3.atCenterOf(helper.absolutePos(at));
			user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "PlayerGrabber"));
			user.moveTo(origin.x, origin.y, origin.z, 0, 0);
			user.getAbilities().instabuild = true;
			user.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Setup: could not add the Stand user");
			power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED && ModStands.STAR_PLATINUM.get().summon(user, power),
					"Setup: could not summon Star Platinum");
			stand = power.getSummonedStandEntity();
			stand.moveTo(origin.x, origin.y, origin.z, 0, 0);
		}

		private LivingComponentGrab grab() {
			return stand.getData(ModDataAttachmentTypes.LIVING_GRAB.get());
		}

		private boolean holds(LivingEntity target) {
			return LivingComponentGrab.getEntityGrabbedBy(stand) == target;
		}

		private void place(LivingEntity target) {
			target.moveTo(origin.x, origin.y, origin.z + 1.5, 0, 0);
			helper.assertTrue(helper.getLevel().addFreshEntity(target), "Setup: could not add the target");
		}

		private void grabByTheMove(LivingEntity target) {
			place(target);
			stand.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
			stand.setYHeadRot(stand.getYRot());
			stand.setYBodyRot(stand.getYRot());
			Ability ability = power.getAbility("grab");
			EntityActionInstance action = ((EntityActionType) ability).initActionOnAbilityUse(helper.getLevel(), user, stand, null);
			LivingComponentAction slot = LivingComponentAction.getComponent(stand);
			slot.setAction(action, user, SyncType.NO_SYNC);
			action.actionPerformStart();
			helper.assertTrue(holds(target), "Setup: the grab did not take " + target.getType());
			slot.setAction(null, user, SyncType.NO_SYNC);
		}

		private void close(LivingEntity target) {
			grab().setGrabTarget(null);
			target.discard();
			if (power.isSummoned()) power.getPowerType().forceUnsummon(user, power);
			user.discard();
		}
	}
}
