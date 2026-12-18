package rotp.core.gametest;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.HitResultUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A client's aim can name a block in any chunk: the server reads none in a chunk it has not loaded. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AimInAbsentChunkGameTests {
	private AimInAbsentChunkGameTests() {}

	// every rule that reads an aimed block, and a punch pressed at one, each at a far block of its own chunk
	@GameTest(template = "empty", timeoutTicks = 20, batch = "aim_in_absent_chunk")
	public static void anAimInAnAbsentChunkLoadsNoChunk(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerChunkCache chunks = level.getChunkSource();
		BlockPos feet = helper.absolutePos(new BlockPos(1, 2, 1));
		Player user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		user.setNoGravity(true);
		user.moveTo(feet.getX() + 0.5D, feet.getY(), feet.getZ() + 0.5D, 0, 0);
		helper.assertTrue(level.addFreshEntity(user), "Could not add the Stand user");
		StandPower power = PowerClass.STAND.attachGet(user);
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Could not grant Star Platinum");
		helper.assertTrue(type.summon(user, power), "Could not summon Star Platinum");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null && stand.getUser() == user, "Missing the Star Platinum entity");
		stand.setCanFollowUser(false);
		stand.setNoGravity(true);
		power.setStamina(power.getMaxStamina());
		try {
			BlockPos[] far = new BlockPos[6];
			for (int i = 0; i < far.length; i++) {
				far[i] = feet.offset(-20000, 0, 64 * i);
				helper.assertTrue(!loaded(chunks, far[i]), "Fixture: the far chunk at " + far[i] + " is loaded");
			}
			helper.assertTrue(!ActionTargetRange.isBlockWithinRange(stand, level, far[0],
					ActionTargetRange.DEFAULT_BLOCK_RANGE_SQ) && !loaded(chunks, far[0]),
					"The block range rule loaded the chunk of an aimed block");
			helper.assertTrue(!StandEntityAbility.isBlockWithoutCollision(level, new ActionTarget(far[1], Direction.UP))
					&& !loaded(chunks, far[1]), "The pressed-block rule loaded the chunk of an aimed block");
			ActionTarget pressed = new ActionTarget(far[2], Direction.UP);
			helper.assertTrue(StandEntityAbility.pastBlockWithoutCollision(user, pressed, true) == pressed
					&& !loaded(chunks, far[2]), "The pressed-block ray loaded the chunk of an aimed block");
			ActionTarget aimed = new ActionTarget(far[3], Direction.UP);
			helper.assertTrue(aimed.isEmpty(level) && !loaded(chunks, far[3]),
					"An aimed block's emptiness loaded its chunk");
			helper.assertTrue(aimed.getBoundingBox(level).isEmpty() && !loaded(chunks, far[3]),
					"An aimed block's bounds loaded its chunk");
			ActionTarget ranged = new ActionTarget(far[4], Direction.UP);
			helper.assertTrue(!ActionTargetRange.isTargetWithinRange(stand, ranged, level)
					&& !HitResultUtil.isTargetWithinRange(ranged, user, level, 10.0D, 8.0D) && !loaded(chunks, far[4]),
					"The target range rules loaded the chunk of an aimed block");

			// a punch pressed where a client's aim, stored for the user and the Stand, names the far block
			ActionTarget aim = new ActionTarget(far[5], Direction.NORTH);
			LivingComponentAction.getComponent(user).entityAim.setTarget(aim);
			LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
			Ability punch = power.getAbility("punch");
			helper.assertTrue(punch instanceof EntityActionType, "Fixture: Star Platinum has no punch action");
			EntityActionInstance action = ((EntityActionType) punch).initActionOnAbilityUse(level, user, stand, null);
			helper.assertTrue(action != null, "Fixture: the punch made no action");
			LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
			helper.assertTrue(LivingComponentAction.getCurEntityAction(stand) == action, "Fixture: the punch did not start");
			action.getTaskTarget(level);
			helper.assertTrue(!loaded(chunks, far[5]), "A punch pressed at an aimed block loaded its chunk");
		}
		finally {
			LivingComponentAction.getComponent(stand).setAction(null, user, SyncType.NO_SYNC);
			LivingComponentAction.getComponent(user).entityAim.setTarget(ActionTarget.EMPTY);
			LivingComponentAction.getComponent(stand).entityAim.setTarget(ActionTarget.EMPTY);
			if (power.isSummoned()) {
				type.forceUnsummon(user, power);
			}
			stand.discard();
			user.discard();
		}
		helper.succeed();
	}

	private static boolean loaded(ServerChunkCache chunks, BlockPos pos) {
		return chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}
}
