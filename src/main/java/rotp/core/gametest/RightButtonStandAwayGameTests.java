package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The owner's ruling (R773 pass 4f, 「替身收回後不應該再因為右鍵防禦自動召喚；長按右鍵防禦只在替身召喚時為替身防禦，替身收回時
 * 右鍵為正常操作」): the right mouse button drives the Stand's guard, heavy punch and grab only while the Stand is out, its
 * arms alone too. Recalled with R, taken away by a skill that leaves its bar (a forced unsummon), or with the bar opened
 * while it is away (the Stand HUD key, "No summon"), a right click is vanilla whatever the hand holds and whatever modifier
 * is down, and nothing brings the Stand out. Pass 4e saw King Crimson, recalled, come out in a guard when the right button
 * was held. The left button keeps the bar's moves (not part of the ruling). The client's routing is read from
 * NoSummonStandType's decisions, which InputHandler calls (checked in its bytecode, as the dedicated server loads no client
 * class); what the server does with a press the client would still send is played on a real Stand user.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RightButtonStandAwayGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String HUD = "rotp/core/client/ui/hud_power/PowerHudControlsElement";
	private static final String STAND_TYPE = "rotp/core/powersystem/standpower/type/NoSummonStandType";

	private RightButtonStandAwayGameTests() {}

	private record State(String name, StandHud hud, boolean summoned, boolean recalling, boolean neverSummons) {
		State(String name, StandHud hud, boolean summoned, boolean recalling) {
			this(name, hud, summoned, recalling, false);
		}

		boolean standOutForControls() {
			return summoned && !recalling;
		}

		boolean rightButtonIsTheStands() {
			return neverSummons || summoned && !recalling;
		}
	}

	// tap: heavy punch; hold: guard; Shift: grab or charged heavy (the grab key); the variation key: the bar's variation
	private enum Press { TAP, HOLD, SHIFT, VARIATION }

	private static List<State> states() {
		StandHud barOpenedWithStandOut = NoSummonStandType.standHudAfterModeKey(
				NoSummonStandType.standHudAfterModeKey(StandHud.NONE, true), true);
		StandHud chosenAway = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false);
		return List.of(
				new State("summoned", StandHud.NONE, true, false),
				new State("arms only", StandHud.NONE, true, false),
				new State("summoned, bar chosen with the Stand out", barOpenedWithStandOut, true, false),
				new State("its recall under way", barOpenedWithStandOut, true, true),
				new State("recalled with R", NoSummonStandType.standHudAfterOwnRecall(barOpenedWithStandOut), false, false),
				new State("recalled with R, bar opened while away", NoSummonStandType.standHudAfterOwnRecall(chosenAway), false, false),
				new State("no-summon bar (Stand HUD key, Stand away)", chosenAway, false, false),
				new State("forced unsummon that keeps the bar", NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true),
						false, false),
				// Mr. President and the add-ons' Stands that never come out: their bar is their only controls
				new State("never summoned (its bar opened)", chosenAway, false, false, true));
	}

	/** Where the client sends a right click: the Stand's move only with its bar up and the Stand out. */
	private static boolean rightClickGoesToStand(State state, Press press, boolean itemInHand) {
		boolean barUp = NoSummonStandType.standBarUp(state.hud(), state.standOutForControls());
		boolean out = NoSummonStandType.standOutForRightButton(true, state.neverSummons(), state.summoned(), state.recalling());
		// neither the press's kind nor the hand is asked: the ruling covers every right click
		return barUp && !NoSummonStandType.rightButtonStaysVanilla(true, true, out);
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theRightButtonIsTheStandsOnlyWhileItIsOut(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (State state : states()) {
			boolean expected = state.rightButtonIsTheStands()
					&& NoSummonStandType.standBarUp(state.hud(), state.standOutForControls());
			for (Press press : Press.values()) {
				for (boolean item : new boolean[] { true, false }) {
					boolean stand = rightClickGoesToStand(state, press, item);
					if (stand != expected) {
						wrong.add(state.name() + " / " + press + " / " + (item ? "item in hand" : "empty hand") + ": "
								+ (stand ? "the Stand's move" : "vanilla"));
					}
				}
			}
			// the left button is not part of the ruling: the bar's moves keep it in every state
			boolean barUp = NoSummonStandType.standBarUp(state.hud(), state.standOutForControls());
			helper.assertTrue(!NoSummonStandType.rightButtonStaysVanilla(false, true,
					NoSummonStandType.standOutForRightButton(true, state.neverSummons(), state.summoned(), state.recalling())) || !barUp,
					"The left button changed with the Stand " + state.name());
		}
		helper.assertTrue(wrong.isEmpty(), "A right click went the wrong way:\n  " + String.join("\n  ", wrong));
		helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false), false)
				&& NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true), false),
				"Setup: the no-summon bar and a forced unsummon no longer leave the bar up, which the ruling is about");
		helper.assertTrue(!NoSummonStandType.rightButtonStaysVanilla(true, false, false),
				"Another power's right-button move went with the Stand's ruling");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyRightClickOfTheClientPassesTheRuling(GameTestHelper helper) {
		helper.assertTrue(calls(INPUT, "getActiveControlSchemeForInput", INPUT, "findControlSchemeForInput")
				&& calls(INPUT, "getActiveControlSchemeForInput", STAND_TYPE, "rightButtonStaysVanilla")
				&& calls(INPUT, "isOwnStandOutForRightButton", STAND_TYPE, "standOutForRightButton")
				&& calls(INPUT, "isOwnStandOutForRightButton", "rotp/core/client/ClientGlobals", "isPlayerStandFullBodyUnsummoning"),
				"A press's control scheme (InputHandler.input, StandVanillaClickInput) no longer passes the right-button ruling");
		helper.assertTrue(calls(INPUT, "input", INPUT, "getActiveControlSchemeForInput")
				&& !calls(INPUT, "input", INPUT, "findControlSchemeForInput"),
				"A press finds its control scheme around the right-button ruling");
		helper.assertTrue(calls(INPUT, "hasActiveBinding", STAND_TYPE, "rightButtonStaysVanilla"),
				"A Stand key on the right button (grab, charged heavy) stays active with the Stand away and takes Shift+right click");
		helper.assertTrue(calls(HUD, "prepare", INPUT, "standTakesRightButton"),
				"The Stand HUD still shows right-button moves that a right click no longer does with the Stand away");
		helper.succeed();
	}

	// what pass 4e saw: the bar up, the Stand away, the right button held -> guard -> the arms out
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aHeldRightButtonWithTheStandAwayBringsNothingOut(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
			power.setStamina(power.getMaxStamina());
			for (State state : states()) {
				if (state.rightButtonIsTheStands()) {
					continue;
				}
				for (boolean item : new boolean[] { true, false }) {
					player.setItemInHand(InteractionHand.OFF_HAND, item ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
					pressIfRouted(helper, player, power, state, Press.HOLD, "guard", InputMethod.HOLD, item);
					pressIfRouted(helper, player, power, state, Press.TAP, "heavy_punch", InputMethod.CLICK, item);
					helper.assertTrue(!power.isSummoned(), "A right click with the Stand " + state.name() + " ("
							+ (item ? "shield in the off hand" : "empty hands") + ") brought Star Platinum out");
				}
			}
		}
		finally {
			if (power.isSummoned()) {
				power.getPowerType().forceUnsummon(player, power);
			}
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	// the press the client sends when it routes the right click to the Stand (InputHandler.doClickInput)
	private static void pressIfRouted(GameTestHelper helper, Player player, StandPower power, State state, Press press,
			String abilityName, InputMethod method, boolean item) {
		if (!rightClickGoesToStand(state, press, item)) {
			return;
		}
		Ability ability = power.getAbility(abilityName);
		helper.assertTrue(ability != null, "Setup: Star Platinum has no " + abilityName);
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			ability.onKeyPress(helper.getLevel(), player, input, method, 0.0F,
					BufferingState.clickCanBuffer());
		}
		finally {
			input.release();
		}
	}

	private static boolean calls(String type, String method, String owner, String name) {
		try (InputStream in = RightButtonStandAwayGameTests.class.getResourceAsStream("/" + type + ".class")) {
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
