package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A Stand sent before a target keeps 1.16's distance to it for a user of any size: its offset is scaled when placed. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandFrontOffsetScaleGameTests {
	private StandFrontOffsetScaleGameTests() {}

	@GameTest(template = "empty")
	public static void aBigUsersStandStopsAsFarBeforeItsTarget(GameTestHelper helper) {
		FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BigFrontOffset"));
		Pig pig = null;
		try {
			user.setPos(Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
			user.getAttribute(Attributes.SCALE).setBaseValue(2);
			user.refreshDimensions();
			helper.assertTrue(helper.getLevel().addFreshEntity(user), "Could not add the user");
			StandPower power = PowerClass.STAND.attachGet(user);
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon Star Platinum");
			StandEntity stand = power.getSummonedStandEntity();
			double scale = stand.offsetFromUser.horizontalScale(user);
			helper.assertTrue(scale > 1.2, "Fixture: the big user's Stand is not placed at a larger scale: " + scale);
			// not put on the Stand: no reaching attack of its own flies it out to the pig
			EntityActionInstance action = ((EntityActionType) power.getAbility("punch"))
					.initActionOnAbilityUse(helper.getLevel(), user, stand, null);

			BlockPos block = new BlockPos(1, 2, 5);
			helper.setBlock(block, Blocks.STONE);
			// 1.16: 1.5 blocks before the block's centre, which is 4 blocks ahead
			action.setStandFrontOffsetFromTarget(stand, new ActionTarget(helper.absolutePos(block), Direction.NORTH), 0, 10);
			double blockOffset = action.getSyncedStandOffset().z * scale;
			helper.assertTrue(Math.abs(blockOffset - 2.5) < 1.0E-3,
					"A big user's Stand stopped " + blockOffset + " blocks ahead of him before a block, not 2.5");

			pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(5, 2, 1));
			pig.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 2, 1))));
			double pigGap = 4 - (1.0 + pig.getBoundingBox().getXsize() / 2.0);
			action.setStandFrontOffsetFromTarget(stand, new ActionTarget(pig), 0, 10);
			double pigOffset = action.getSyncedStandOffset().z * scale;
			helper.assertTrue(Math.abs(pigOffset - pigGap) < 1.0E-3,
					"A big user's Stand stopped " + pigOffset + " blocks ahead of him before a mob, not " + pigGap);
		}
		finally {
			if (pig != null) {
				pig.discard();
			}
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}
}
