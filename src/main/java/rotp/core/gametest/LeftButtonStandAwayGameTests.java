package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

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
import rotp.core.powersystem.standpower.type.StandAwayMouseButtons;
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
 * The owner's D5 (「替身收回時，左鍵要不要也改成一般操作」 - 「yes,all」): with the Stand recalled the left mouse button is the
 * player's own as well - no auto-summon, no one-arm punch, no barrage. The same states as the right button's ruling
 * (RightButtonStandAwayGameTests) and the same client state (the own Stand summoned, its arms alone too, not on its way
 * back); Stands that never come out keep their bar's left button. Pass 4g saw a left click with the bar opened by Ctrl+R
 * summon King Crimson and punch. The client's routing is read from StandAwayMouseButtons, which InputHandler calls
 * (checked in its bytecode, as the dedicated server loads no client class); what the server does with a press the client
 * would still send is played on a real Stand user. The one exception, the arms' mode of R778, is in ArmsModeGameTests.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LeftButtonStandAwayGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String HUD = "rotp/core/client/ui/hud_power/PowerHudControlsElement";
	private static final String RULE = "rotp/core/powersystem/standpower/type/StandAwayMouseButtons";

	private LeftButtonStandAwayGameTests() {}

	private record State(String name, StandHud hud, boolean summoned, boolean recalling, boolean neverSummons) {
		State(String name, StandHud hud, boolean summoned, boolean recalling) {
			this(name, hud, summoned, recalling, false);
		}

		boolean standOutForControls() {
			return summoned && !recalling;
		}

		boolean buttonsAreTheStands() {
			return neverSummons || summoned && !recalling;
		}
	}

	// tap: punch; hold: barrage (or a held block's toss); Shift: the punch's Shift variation (a whip); the variation key
	private enum Press { TAP, HOLD, SHIFT, VARIATION }

	private enum Button { LEFT, RIGHT }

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
				// pass 4g: the bar open with King Crimson away, then a left click (the arms' mode is ArmsModeGameTests')
				new State("no-summon bar (opened by a skill's own key, Stand away)", chosenAway, false, false),
				new State("forced unsummon that keeps the bar", NoSummonStandType.standHudAfterForcedUnsummon(StandHud.NONE, true),
						false, false),
				new State("never summoned (its bar opened)", chosenAway, false, false, true));
	}

	/** Where the client sends a click: the Stand's move only with its bar up and the Stand out. */
	private static boolean clickGoesToStand(State state, Button button, Press press, boolean itemInHand) {
		boolean barUp = NoSummonStandType.standBarUp(state.hud(), state.standOutForControls());
		boolean out = StandAwayMouseButtons.standOut(true, state.neverSummons(), state.summoned(), state.recalling());
		// neither the press's kind nor the hand is asked: the rulings cover every click
		return barUp && !StandAwayMouseButtons.staysVanilla(
				StandAwayMouseButtons.isMouseButton(button == Button.LEFT, button == Button.RIGHT), true, out);
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theLeftButtonIsTheStandsOnlyWhileItIsOut(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (State state : states()) {
			boolean expected = state.buttonsAreTheStands()
					&& NoSummonStandType.standBarUp(state.hud(), state.standOutForControls());
			for (Button button : Button.values()) {
				for (Press press : Press.values()) {
					for (boolean item : new boolean[] { true, false }) {
						boolean stand = clickGoesToStand(state, button, press, item);
						if (stand != expected) {
							wrong.add(state.name() + " / " + button + " " + press + " / " + (item ? "item in hand" : "empty hand")
									+ ": " + (stand ? "the Stand's move" : "vanilla"));
						}
					}
				}
			}
		}
		helper.assertTrue(wrong.isEmpty(), "A click went the wrong way:\n  " + String.join("\n  ", wrong));
		StandHud openedAway = NoSummonStandType.standHudAfterModeKey(StandHud.NONE, false);
		helper.assertTrue(NoSummonStandType.standBarUp(openedAway, false),
				"Setup: the bar no longer opens with the Stand away, which pass 4g's left click went through");
		helper.assertTrue(StandAwayMouseButtons.isMouseButton(true, false) && StandAwayMouseButtons.isMouseButton(false, true)
				&& !StandAwayMouseButtons.isMouseButton(false, false),
				"The rulings no longer cover exactly the two mouse buttons");
		helper.assertTrue(!StandAwayMouseButtons.staysVanilla(true, false, false),
				"Another power's left-button move went with the Stand's ruling");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyLeftClickOfTheClientPassesTheRuling(GameTestHelper helper) {
		helper.assertTrue(reads(INPUT, "isMouseButton", INPUT, "LMB") && reads(INPUT, "isMouseButton", INPUT, "RMB")
				&& calls(INPUT, "isMouseButton", RULE, "isMouseButton"),
				"InputHandler.isMouseButton no longer gives the rule both mouse buttons");
		helper.assertTrue(calls(INPUT, "getActiveControlSchemeForInput", INPUT, "isMouseButton")
				&& calls(INPUT, "getActiveControlSchemeForInput", RULE, "staysVanilla")
				&& !reads(INPUT, "getActiveControlSchemeForInput", INPUT, "RMB"),
				"A press's control scheme (InputHandler.input, StandVanillaClickInput's replayed attack) passes the ruling for the"
						+ " right button only");
		helper.assertTrue(calls(INPUT, "input", INPUT, "getActiveControlSchemeForInput"),
				"A press finds its control scheme around the ruling");
		helper.assertTrue(calls(INPUT, "hasActiveBinding", INPUT, "isMouseButton")
				&& !reads(INPUT, "hasActiveBinding", INPUT, "RMB"),
				"A Stand key mapping put on the left button stays active with the Stand away and takes the player's click");
		helper.assertTrue(calls(HUD, "prepare", INPUT, "isMouseButton") && calls(HUD, "prepare", INPUT, "standTakesMouseButtons"),
				"The Stand HUD still shows left-button moves (punch, barrage) that a left click no longer does with the Stand away");
		helper.succeed();
	}

	// what pass 4g saw: the bar up, the Stand away, a left click -> punch -> the arm out; a held one -> barrage
	@GameTest(template = "empty", timeoutTicks = 60)
	public static void aLeftClickWithTheStandAwayBringsNothingOut(GameTestHelper helper) {
		Player control = placedPlayer(helper, new BlockPos(3, 2, 1));
		Player player = placedPlayer(helper, new BlockPos(1, 2, 1));
		StandPower controlPower = PowerClass.STAND.attachGet(control);
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			giveStarPlatinum(helper, controlPower);
			giveStarPlatinum(helper, power);
			// the hazard the ruling closes: the punch a left click would send brings the Stand out
			press(helper, control, controlPower, "punch", InputMethod.CLICK);
			helper.assertTrue(controlPower.isSummoned(),
					"Setup: Star Platinum's punch pressed with the Stand away no longer brings it out, so this test shows nothing");
			for (State state : states()) {
				if (state.buttonsAreTheStands()) {
					continue;
				}
				for (boolean item : new boolean[] { true, false }) {
					player.setItemInHand(InteractionHand.MAIN_HAND, item ? new ItemStack(Items.IRON_SWORD) : ItemStack.EMPTY);
					for (Press press : Press.values()) {
						if (clickGoesToStand(state, Button.LEFT, press, item)) {
							press(helper, player, power, press == Press.HOLD ? "barrage" : "punch",
									press == Press.HOLD ? InputMethod.HOLD : InputMethod.CLICK);
						}
					}
					helper.assertTrue(!power.isSummoned(), "A left click with the Stand " + state.name() + " ("
							+ (item ? "a sword in hand" : "empty hand") + ") brought Star Platinum out");
				}
			}
		}
		finally {
			for (StandPower each : List.of(controlPower, power)) {
				if (each.isSummoned()) {
					each.getPowerType().forceUnsummon(each.getUser(), each);
				}
			}
			GameTestPlayers.discardAfterFailedSetup(control);
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	private static Player placedPlayer(GameTestHelper helper, BlockPos pos) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(pos));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		return player;
	}

	private static void giveStarPlatinum(GameTestHelper helper, StandPower power) {
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
				== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
		power.setStamina(power.getMaxStamina());
	}

	// the press the client sends when it routes the click to the Stand (InputHandler.doClickInput)
	private static void press(GameTestHelper helper, Player player, StandPower power, String abilityName, InputMethod method) {
		Ability ability = power.getAbility(abilityName);
		helper.assertTrue(ability != null, "Setup: Star Platinum has no " + abilityName);
		FriendlyByteBuf input = new FriendlyByteBuf(Unpooled.buffer());
		try {
			ability.onKeyPress(helper.getLevel(), player, input, method, 0.0F, BufferingState.clickCanBuffer());
		}
		finally {
			input.release();
		}
	}

	private static boolean calls(String type, String method, String owner, String name) {
		return instructions(type, method).anyMatch(insn -> insn instanceof MethodInsnNode call
				&& call.owner.equals(owner) && call.name.equals(name));
	}

	private static boolean reads(String type, String method, String owner, String field) {
		return instructions(type, method).anyMatch(insn -> insn instanceof FieldInsnNode read
				&& read.owner.equals(owner) && read.name.equals(field));
	}

	private static java.util.stream.Stream<org.objectweb.asm.tree.AbstractInsnNode> instructions(String type, String method) {
		try (InputStream in = LeftButtonStandAwayGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			List<MethodNode> methods = node.methods.stream().filter(candidate -> candidate.name.equals(method)).toList();
			if (methods.isEmpty()) {
				throw new IllegalStateException(type + " has no method " + method);
			}
			return methods.stream().flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()));
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}
}
