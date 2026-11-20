package rotp.core.gametest;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R773 player report 「替身經常出現收齊後自動被召喚」: the Stand bar stayed up after a recall when the Stand HUD key had been
 * pressed with the Stand out, so the next click punched and brought the Stand out again. 1.16: the Stand HUD key closed a
 * Stand mode that was up (ActionsOverlayGui.switchMode), the Stand's own recall ended the mode it was shown in
 * (StandEntityUnsummon.onTaskSet), and a forced unsummon left the mode as it was.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandHudRecallGameTests {
	private StandHudRecallGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theStandHudKeyTheRecallAndAForcedUnsummonAsIn116(GameTestHelper helper) {
		StandHud out = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, true);
		helper.assertTrue(!NoSummonStandType.standBarUp(out, true), "The Stand HUD key with the bar up did not close it: " + out);
		StandHud reopened = NoSummonStandType.standHudAfterModeKey(out, true);
		helper.assertTrue(NoSummonStandType.standBarUp(reopened, true), "The Stand HUD key did not open the bar again: " + reopened);
		StandHud recalled = NoSummonStandType.standHudAfterOwnRecall(reopened);
		helper.assertTrue(!NoSummonStandType.standBarUp(recalled, false),
				"The recall kept up a Stand bar opened with the Stand out: " + recalled);

		StandHud chosenAway = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false);
		helper.assertTrue(NoSummonStandType.standBarUp(chosenAway, false), "The Stand HUD key with the Stand away did not open the bar");
		helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterOwnRecall(chosenAway), false),
				"The retraction of a Stand a press brought out closed the Stand mode the player chose with it away");

		StandHud forced = NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true);
		helper.assertTrue(NoSummonStandType.standBarUp(forced, false), "A forced unsummon did not keep the Stand bar, as 1.16 did");
		helper.assertTrue(!NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterForcedUnsummon(out, true), false),
				"A forced unsummon opened a Stand bar the player had closed");
		helper.succeed();
	}

	// the player's steps on the client's state, then a left click the bar would send as the Stand's punch
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aClickAfterTheRecallDoesNotBringTheStandBack(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
			StandHud hud = NoSummonStandType.standHudAfterSummonKey(power, StandHud.NONE);
			power.getPowerType().onUserSummonCommand(player, power);
			helper.assertTrue(power.isSummoned(), "setup: the summon key did not bring Star Platinum out");
			hud = NoSummonStandType.standHudAfterModeKey(hud, true);
			hud = NoSummonStandType.standHudAfterSummonKey(power, hud);
			hud = NoSummonStandType.standHudAfterOwnRecall(hud);
			// the recall's end, at once
			power.getPowerType().forceUnsummon(player, power);
			helper.assertTrue(!power.isSummoned(), "setup: the Stand is still out");
			if (NoSummonStandType.standBarUp(hud, false)) {
				StandEntityAbility punch = (StandEntityAbility) power.getAbility("punch");
				punch.onKeyPress(helper.getLevel(), player, new FriendlyByteBuf(Unpooled.buffer()), InputMethod.CLICK, 0.0F,
						BufferingState.clickOnly());
			}
			helper.assertTrue(!power.isSummoned(), "A left click after summon, Stand HUD key and recall brought Star Platinum out again");
		}
		finally {
			if (power.isSummoned() && power.getPowerType() != null) {
				power.getPowerType().forceUnsummon(player, power);
			}
			player.discard();
		}
		helper.succeed();
	}
}
