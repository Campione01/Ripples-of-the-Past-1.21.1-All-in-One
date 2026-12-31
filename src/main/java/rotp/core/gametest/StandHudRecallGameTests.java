package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.UUID;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModSpecialActions;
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
import net.neoforged.neoforge.common.util.FakePlayer;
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
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String KEYBINDS = "rotp/core/client/input/VanillaKeybinds";
	private static final String PROXY = "rotp/core/client/ClientProxy";
	private static final String SCHEME = "rotp/core/client/input/controlscheme/ClientControlScheme";
	private static final String STAND_TYPE = "rotp/core/powersystem/standpower/type/NoSummonStandType";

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

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCustomSelectReopensTheStandBarUntilRecall(GameTestHelper helper) {
		helper.assertTrue(calls(SCHEME, "selectByCustomKey", STAND_TYPE, "standHudAfterModeKey")
				&& calls(SCHEME, "selectByCustomKey", INPUT, "setStandHud"),
				"The custom Select key bypasses the Stand HUD transition that marks an open bar for recall");
		StandHud closed = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, true);
		StandHud selected = NoSummonStandType.standHudAfterModeKey(closed, true);
		helper.assertTrue(NoSummonStandType.standBarUp(selected, true), "Select did not reopen the Stand bar");
		helper.assertTrue(!NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterOwnRecall(selected), false),
				"Recall kept the bar reopened by Select");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aForcedUnsummonKeepsTheBarWhenItsUserBecomesSpectator(GameTestHelper helper) {
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SpectatorHud"));
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			player.moveTo(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
			helper.assertTrue(power.getPowerType().summon(player, power), "Could not summon Star Platinum");
			player.setGameMode(GameType.SPECTATOR);
			helper.assertTrue(power.isSummoned() && !power.canUsePower(),
					"Fixture: the spectator update must precede the forced unsummon");
			helper.assertTrue(calls(INPUT, "keepStandHudAfterForcedUnsummon", INPUT, "hasSummonedOwnStand")
					&& calls(INPUT, "tickOwnStandRecall", INPUT, "hasSummonedOwnStand")
					&& !calls(INPUT, "hasSummonedOwnStand", "rotp/core/powersystem/standpower/StandPower", "canUsePower"),
					"The spectator update hides the still-summoned Stand from forced HUD preservation");
			StandHud kept = NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, power.isSummoned());
			StandHud closedWhileOut = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, true);
			StandHud stillClosed = NoSummonStandType.standHudAfterForcedUnsummon(closedWhileOut, power.isSummoned());
			power.tick();
			player.setGameMode(GameType.SURVIVAL);
			helper.assertTrue(!power.isSummoned() && NoSummonStandType.standBarUp(kept, false),
					"The default Stand bar did not survive the spectator unsummon");
			helper.assertTrue(!NoSummonStandType.standBarUp(stillClosed, false), "The unsummon reopened a closed bar");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	// what the rule does with the packets: StandRecallHudGameTests
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aBarEndsWithThePowerItBelongsTo(GameTestHelper helper) {
		helper.assertTrue(calls("rotp/core/network/s2c/TrPowerStandInstancePacket$Handler", "handle", PROXY, "onStandChanged")
				&& calls(PROXY, "onStandChanged", INPUT, "onOwnStandChanged")
				&& calls(INPUT, "onOwnStandChanged", STAND_TYPE, "standHudAfterStandChange")
				&& calls(INPUT, "onOwnStandChanged", INPUT, "setStandHud"),
				"The client no longer ends the Stand bar when the server takes its player's Stand away");
		helper.assertTrue(calls("rotp/core/network/s2c/TrPowerTypePacket$Handler", "handle", PROXY, "onPlayerPowerLost")
				&& calls(PROXY, "onPlayerPowerLost", INPUT, "onOwnPlayerPowerLost")
				&& calls(INPUT, "onOwnPlayerPowerLost", STAND_TYPE, "standHudAfterPowerLost")
				&& calls(INPUT, "onOwnPlayerPowerLost", INPUT, "setStandHud"),
				"The client no longer ends the bar of a power that is not a Stand when the server takes it away");
		helper.assertTrue(calls(KEYBINDS, "onSummonKey", KEYBINDS, "hasPower") && calls(KEYBINDS, "cyclePlayerPowerHud", KEYBINDS, "hasPower"),
				"A HUD key opens the bar of a power its player does not have, which waits for the next one");
		helper.assertTrue(calls(INPUT, "onPlayerClone", STAND_TYPE, "standHudAfterClone")
				&& calls(STAND_TYPE, "standHudAfterClone", STAND_TYPE, "standHudAfterOwnRecall")
				&& calls(INPUT, "onPlayerClone", INPUT, "setStandHud"),
				"A respawn or another dimension leaves up a bar that was opened with the Stand out");

		StandHud hamon = new StandHud(PowerClass.PLAYER_POWER, false, false);
		helper.assertTrue(NoSummonStandType.standHudAfterPowerLost(PowerClass.STAND, hamon).toggle() == PowerClass.PLAYER_POWER,
				"The loss of the Stand closed the bar of the player's other power");
		helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterPowerLost(PowerClass.PLAYER_POWER, hamon), true),
				"The Stand that is out shows no bar once the power whose bar was open is lost");
		StandHud closedBefore = new StandHud(PowerClass.PLAYER_POWER, true, false);
		helper.assertTrue(!NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterPowerLost(PowerClass.PLAYER_POWER, closedBefore), true),
				"The loss of the other power opened a Stand bar the player had closed");
		StandHud chosen = new StandHud(PowerClass.STAND, false, false);
		helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterPowerLost(PowerClass.PLAYER_POWER, chosen), false),
				"The loss of the other power closed the open Stand bar");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aClickAfterTheRecallDoesNotBringTheStandBack(GameTestHelper helper) {
		// The dedicated server can verify the hook without loading Minecraft client classes.
		helper.assertTrue(calls(INPUT, "handleKeyBindingsPost", INPUT, "tickOwnStandRecall")
				&& calls(INPUT, "tickOwnStandRecall", "rotp/core/client/ClientGlobals", "isPlayerStandFullBodyUnsummoning")
				&& calls(INPUT, "tickOwnStandRecall", STAND_TYPE, "standHudAfterOwnRecall")
				&& calls(INPUT, "tickOwnStandRecall", INPUT, "setStandHud"),
				"The client tick no longer applies the full recall to the Stand HUD");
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
			StandHud closed = NoSummonStandType.standHudAfterModeKey(hud, true);
			StandHud reopened = NoSummonStandType.standHudAfterModeKey(closed, true);
			helper.assertTrue(reopened.toggle() == PowerClass.STAND && reopened.toggledWithStandOut(),
					"setup: the Stand HUD key did not explicitly reopen the bar while the Stand was out");
			var stand = power.getSummonedStandEntity();
			power.getPowerType().onUserSummonCommand(player, power);
			helper.assertTrue(stand.getCurStandAction() != null
					&& stand.getCurStandAction().ability == ModSpecialActions.STAND_UNSUMMON.get(),
					"setup: the summon key did not start full recall");
			StandHud recalled = NoSummonStandType.standHudAfterOwnRecall(reopened);
			var sequence = helper.startSequence();
			sequence.thenWaitUntil(() -> helper.assertTrue(stand.isRemoved(), "The Stand is still recalling"));
			sequence.thenExecute(() -> {
				try {
					if (NoSummonStandType.standBarUp(recalled, false)) {
						StandEntityAbility punch = (StandEntityAbility) power.getAbility("punch");
						FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
						try {
							punch.onKeyPress(helper.getLevel(), player, input, InputMethod.CLICK, 0.0F,
									BufferingState.clickOnly());
						}
						finally {
							input.release();
						}
					}
					helper.assertTrue(!power.isSummoned() && !NoSummonStandType.standBarUp(recalled, false),
							"A left click after full recall must leave the bar closed and Star Platinum away");
				}
				finally {
					GameTestPlayers.discardAfterFailedSetup(player);
				}
			}).thenSucceed();
		}
		catch (RuntimeException | Error failure) {
			GameTestPlayers.discardAfterFailedSetup(player);
			throw failure;
		}
	}

	private static boolean calls(String type, String method, String owner, String name) {
		try (InputStream in = StandHudRecallGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node.methods.stream()
					.filter(candidate -> candidate.name.equals(method))
					.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
					.anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name));
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}
}
