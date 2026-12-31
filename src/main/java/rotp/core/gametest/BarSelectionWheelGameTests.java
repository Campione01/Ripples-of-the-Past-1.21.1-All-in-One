package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.input.clickhold.TapOrHold;
import rotp.core.client.input.clickhold.TapOrHold.Result;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.BarWheelRules.Choice;
import rotp.core.client.input.controlscheme.HiddenBar;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.ControlSchemeTemplate;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.NoSummonStandType.StandHud;
import rotp.core.powersystem.standpower.type.StandAwayMouseButtons;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The wheel that chooses which bar of skills is shown (owner 12-31, 「替身技能欄與替身召喚解耦」): a choice shows a bar and
 * leaves the Stand where it is, out or away; none is none; the pointer takes the entry it is drawn over.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BarSelectionWheelGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String CHOICES = "rotp/core/client/input/SkillBarChoices";
	private static final String WHEEL = "rotp/core/client/ui/BarSelectionWheel";
	private static final String RULES = "rotp/core/client/input/controlscheme/BarWheelRules";
	private static final String KEYBINDS = "rotp/core/client/input/VanillaKeybinds";
	private static final String SCHEME = "rotp/core/client/input/controlscheme/ClientControlScheme";
	private static final String HIDING = "rotp/core/client/input/SkillBarHiding";

	private BarSelectionWheelGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 200)
	public static void aChosenBarLeavesTheStandWhereItIs(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");

			StandHud away = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.STAND, power.isSummoned());
			helper.assertTrue(BarWheelRules.shownBar(away, power.isSummoned()) == PowerClass.STAND && !power.isSummoned(),
					"The Stand's bar chosen with the Stand away is not shown: " + away);
			helper.assertTrue(StandAwayMouseButtons.staysVanilla(true, true,
					StandAwayMouseButtons.standOut(true, false, power.isSummoned(), false)),
					"Its bar takes the mouse buttons from the player while the Stand is away");
			helper.assertTrue(NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterOwnRecall(away), false),
					"A recall closes the bar that was chosen while the Stand was away");

			StandHud out = NoSummonStandType.standHudAfterSummonKey(power, StandHud.NONE);
			power.getPowerType().onUserSummonCommand(player, power);
			helper.assertTrue(power.isSummoned() && BarWheelRules.shownBar(out, true) == PowerClass.STAND,
					"setup: the summon key did not bring Star Platinum out with its bar");
			helper.assertTrue(BarWheelRules.hudAfterChoice(out, PowerClass.STAND, true) == out, "The bar that is up already was opened anew");

			StandHud other = BarWheelRules.hudAfterChoice(out, PowerClass.PLAYER_POWER, power.isSummoned());
			helper.assertTrue(BarWheelRules.shownBar(other, power.isSummoned()) == PowerClass.PLAYER_POWER,
					"The other power's bar is not shown while the Stand is out: " + other);
			StandHud back = BarWheelRules.hudAfterChoice(other, PowerClass.STAND, power.isSummoned());
			helper.assertTrue(BarWheelRules.shownBar(back, power.isSummoned()) == PowerClass.STAND
					&& !NoSummonStandType.standBarUp(NoSummonStandType.standHudAfterOwnRecall(back), false),
					"The Stand's bar does not come back, or stays after the recall of the Stand it was opened with: " + back);

			StandHud none = BarWheelRules.hudAfterChoice(back, null, power.isSummoned());
			helper.assertTrue(BarWheelRules.shownBar(none, power.isSummoned()) == null
					&& BarWheelRules.hudAfterChoice(none, null, power.isSummoned()) == none,
					"With no bar chosen the Stand that is out shows its own: " + none);
			helper.assertTrue(BarWheelRules.shownBar(BarWheelRules.hudAfterChoice(other, null, true), true) == null,
					"No bar chosen from the other power's falls back to the Stand's");
			helper.assertTrue(power.isSummoned(), "A choice took the Stand back");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	/** The dedicated server reads the client's classes without loading them. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theWheelSendsNothingOfItsOwnAndChoosesThePower(GameTestHelper helper) {
		helper.assertTrue(calls(CHOICES, "choose", call -> is(call, RULES, "hudAfterChoice")) && calls(CHOICES, "choose", call -> is(call, INPUT, "setStandHud")),
				"The choice does not reach the bars");
		helper.assertTrue(calls(CHOICES, "choose", call -> call.name.equals("choosePower")) && calls(CHOICES, "all", call -> is(call, RULES, "choices"))
				&& calls(CHOICES, "shown", call -> is(call, RULES, "shown")), "The wheel does not go by what the player holds");
		helper.assertTrue(calls(WHEEL, "takeLit", call -> is(call, CHOICES, "choose")) && calls(WHEEL, "mouseClicked", call -> is(call, WHEEL, "takeLit")),
				"The entry taken is not chosen");
		for (String type : List.of(CHOICES, WHEEL, RULES)) {
			helper.assertTrue(!calls(type, null, call -> call.owner.endsWith("/PacketDistributor")), type + " sends the server a packet: the Stand would come or go");
		}
		helper.succeed();
	}

	/** Every power held has its bar, in the order they were got; the one chosen last is the one the key opens. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void everyPowerHeldHasItsBar(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player");
		StandPower stand = PowerClass.STAND.attachGet(player);
		PlayerPower others = PowerClass.PLAYER_POWER.attachGet(player);
		try {
			helper.assertTrue(BarWheelRules.choices(null, null).equals(List.of(BarWheelRules.NONE))
					&& BarWheelRules.choices(stand, others).equals(List.of(BarWheelRules.NONE)), "Nothing held and yet a bar to choose");
			helper.assertTrue(StandPowerTransitions.insert(stand, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
			others.setPowerType(ModPlayerPowers.HAMON.get());
			others.setPowerType(ModPlayerPowers.VAMPIRISM.get());
			others.givePower(ModPlayerPowers.PILLAR_MAN.get());
			Choice standBar = new Choice(PowerClass.STAND, ModStands.STAR_PLATINUM.get().getId());
			Choice hamon = new Choice(PowerClass.PLAYER_POWER, ModPlayerPowers.HAMON.get().getId());
			Choice vampire = new Choice(PowerClass.PLAYER_POWER, ModPlayerPowers.VAMPIRISM.get().getId());
			Choice pillarMan = new Choice(PowerClass.PLAYER_POWER, ModPlayerPowers.PILLAR_MAN.get().getId());
			List<Choice> all = List.of(standBar, hamon, vampire, pillarMan, BarWheelRules.NONE);
			helper.assertTrue(BarWheelRules.choices(stand, others).equals(all), "The wheel lists " + BarWheelRules.choices(stand, others));
			for (Choice choice : all.subList(0, 4)) {
				Power<?> power = BarWheelRules.power(choice, stand, others);
				helper.assertTrue(power != null && power.getPowerClass() == choice.powerClass() && power.getPowerType().getId().equals(choice.powerType()),
						"The entry of " + choice.powerType() + " has the name and picture of " + (power != null ? power.getPowerType() : null));
			}
			helper.assertTrue(BarWheelRules.power(BarWheelRules.NONE, stand, others) == null, "None is a power");

			StandHud open = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.PLAYER_POWER, false);
			helper.assertTrue(BarWheelRules.shown(open, false, stand, others).equals(vampire), "The bar open is not that of the power got last");
			PlayerPower chosen = (PlayerPower) BarWheelRules.power(hamon, stand, others);
			helper.assertTrue(chosen.choosePower(chosen.getPowerType()) && BarWheelRules.shown(open, false, stand, others).equals(hamon)
					&& BarWheelRules.choices(stand, others).equals(all), "The power chosen has not its bar open, or has moved on the wheel");
			StandHud standOpen = BarWheelRules.hudAfterChoice(open, PowerClass.STAND, false);
			helper.assertTrue(BarWheelRules.shown(standOpen, false, stand, others).equals(standBar)
					&& BarWheelRules.shown(BarWheelRules.hudAfterChoice(standOpen, null, true), true, stand, others).equals(BarWheelRules.NONE)
					&& BarWheelRules.shown(BarWheelRules.hudAfterChoice(standOpen, PowerClass.PLAYER_POWER, false), false, stand, others).equals(hamon),
					"The key does not come back to the power chosen last");

			others.takePower(ModPlayerPowers.VAMPIRISM.get());
			helper.assertTrue(BarWheelRules.shown(open, false, stand, others).equals(hamon) && BarWheelRules.power(vampire, stand, others) == null
					&& BarWheelRules.choices(stand, others).equals(List.of(standBar, hamon, pillarMan, BarWheelRules.NONE)),
					"Another power lost changes the open bar, or keeps its entry");
			others.takePower(ModPlayerPowers.HAMON.get());
			helper.assertTrue(BarWheelRules.shown(open, false, stand, others).equals(pillarMan), "The power lost is still the one chosen last");
			others.setPowerType(null);
			helper.assertTrue(BarWheelRules.shown(open, false, stand, others).equals(BarWheelRules.NONE), "A bar is shown with no power left");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	/** Owner 12-31: the summon key alone shows the Stand's bar where none is open, and leaves another power's where it is. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theSummonKeyTakesNoOtherBarAway(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		StandPower power = PowerClass.STAND.attachGet(player);
		try {
			helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.STAR_PLATINUM.get())).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give Star Platinum");
			StandHud other = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.PLAYER_POWER, false);
			StandHud called = NoSummonStandType.standHudAfterSummonKey(power, other);
			helper.assertTrue(BarWheelRules.shownBar(called, true) == PowerClass.PLAYER_POWER, "The Stand called took the other power's bar away: " + called);
			helper.assertTrue(BarWheelRules.shownBar(NoSummonStandType.standHudAfterOwnRecall(called), false) == PowerClass.PLAYER_POWER,
					"The Stand recalled took the other power's bar away");
			helper.assertTrue(BarWheelRules.shownBar(NoSummonStandType.standHudAfterSummonKey(power, StandHud.NONE), true) == PowerClass.STAND,
					"The Stand called with no bar open does not show its own");
			StandHud none = BarWheelRules.hudAfterChoice(StandHud.NONE, PowerClass.STAND, false);
			helper.assertTrue(BarWheelRules.shownBar(NoSummonStandType.standHudAfterSummonKey(power, none), true) == PowerClass.STAND,
					"The Stand's bar is gone once the Stand is called");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	/** The key's groups of a Pillar Man: his flow's, not the two others', which he has nothing in. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aGroupWithNothingLearnedIsPassedOver(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
		try {
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			PillarmanData data = power.getCurTypeData(ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, player);
			List<String> common = List.of("combat", "body", "utility");
			for (PillarmanMode mode : PillarmanMode.values()) {
				data.setMode(mode, player);
				List<String> expected = new ArrayList<>(common);
				if (mode != PillarmanMode.NONE) {
					expected.add(mode.name().toLowerCase(Locale.ROOT));
				}
				List<String> learned = power.getPowerType().makeDefaultControlSchemeTemplate().groups.values().stream()
						.filter(group -> moves(group).anyMatch(move -> power.getMoveset().getAbility(move).isAbilityUnlocked(power)))
						.map(group -> group.name.replace("moveset_group.pillarman.", "")).toList();
				helper.assertTrue(learned.equals(expected), "In the flow " + mode + " he has something in " + learned + ", not in " + expected);
			}
			helper.assertTrue(calls(SCHEME, "selectNextGroup", call -> is(call, SCHEME + "$MoveGroup", "hasLearnedMove"))
					&& calls(SCHEME + "$AbilityControlsEntry", "isLearned", call -> call.name.equals("isAbilityUnlocked")),
					"The key does not ask whether he has learned anything of the next group");
		}
		finally {
			GameTestPlayers.discardAfterFailedSetup(player);
		}
		helper.succeed();
	}

	private static Stream<String> moves(ControlSchemeTemplate.GroupTemplate group) {
		return Stream.concat(Stream.concat(group.separateBinds.keySet().stream(), group.additionalSeparateBinds.stream().map(bind -> bind.ability())),
				group.hotbars.stream().flatMap(hotbar -> hotbar.slots.stream()).flatMap(slot -> slot.values().stream())
						.flatMap(byMethod -> byMethod.values().stream()));
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void theKeyTellsATapFromAHold(GameTestHelper helper) {
		TapOrHold<String> key = new TapOrHold<>(4);
		helper.assertTrue(key.press("G", true) == Result.NOTHING && key.pass(3.9F) == Result.NOTHING && key.release() == Result.TAP
				&& key.release() == Result.NOTHING, "A key let go early is no tap, or one twice");
		helper.assertTrue(key.press("G", true) == Result.NOTHING && key.pass(2) == Result.NOTHING && key.pass(2) == Result.HOLD
				&& key.pass(2) == Result.NOTHING && key.isDown("G") && !key.isDown("R") && key.release() == Result.LET_GO && !key.isDown("G"),
				"A key held four ticks does not open the wheel once and take the choice as it is let go");
		helper.assertTrue(key.press("G", false) == Result.TAP && key.isDown("G") && key.pass(10) == Result.NOTHING && key.release() == Result.NOTHING,
				"With nothing to choose the press is not the tap, or something else follows it");
		key.press("G", true);
		helper.assertTrue(key.giveUp() == Result.NOTHING && key.pass(10) == Result.NOTHING, "A press lost with the window's focus still acts");
		key.press("G", true);
		key.pass(4);
		helper.assertTrue(key.giveUp() == Result.GIVEN_UP && key.release() == Result.NOTHING, "The wheel takes a choice as the window loses the focus");
		helper.succeed();
	}

	/** Out of sight is neither no bar nor the hotkeys switched off: nothing that takes a press asks about it. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aHiddenBarIsHiddenForTheEyeAlone(GameTestHelper helper) {
		HiddenBar<String> bar = new HiddenBar<>();
		helper.assertTrue(!bar.isHidden("hamon"), "A bar is hidden before anybody hid it");
		bar.toggle("hamon");
		helper.assertTrue(bar.isHidden("hamon") && bar.any(), "The bar is not hidden");
		helper.assertTrue(!bar.isHidden("stand") && !bar.isHidden("hamon"), "Another bar is hidden with it, or it is still hidden when it comes back");
		bar.toggle("stand");
		bar.toggle("stand");
		helper.assertTrue(!bar.isHidden("stand"), "The second press does not show it again");
		bar.toggle("stand");
		bar.show();
		helper.assertTrue(!bar.isHidden("stand"), "The bar chosen on the wheel stays hidden");
		bar.toggle("stand");
		bar.toggle("hamon");
		helper.assertTrue(bar.isHidden("hamon"), "The first press after a change shows what is shown already");

		for (String drawing : List.of("renderElement", "checkTooltip")) {
			helper.assertTrue(calls("rotp/core/client/ui/hud_power/PowerHudControlsElement", drawing, call -> is(call, HIDING, "isHidden")),
					"The skill bar or what its slots say under the pointer is drawn while it is hidden: " + drawing);
		}
		for (String type : List.of(INPUT, KEYBINDS, SCHEME, "rotp/core/client/input/ExtraRowControls", "rotp/core/client/input/LeapChoice",
				"rotp/core/client/input/StandVanillaClickInput")) {
			helper.assertTrue(!calls(type, null, call -> is(call, HIDING, "isHidden")), type + " acts otherwise while the bar is hidden");
		}
		helper.assertTrue(!calls(HIDING, null, call -> is(call, INPUT, "setStandHud") || call.owner.endsWith("/PacketDistributor"))
				&& instructions(HIDING, null).noneMatch(insn -> insn instanceof FieldInsnNode field && field.owner.equals(INPUT)
						&& (field.getOpcode() == Opcodes.PUTFIELD || field.getOpcode() == Opcodes.PUTSTATIC)),
				"Hiding the bar changes which bar is open or what the keys do");
		helper.assertTrue(calls(CHOICES, "choose", call -> is(call, HIDING, "show")), "A choice on the wheel leaves the bar hidden");
		helper.assertTrue(calls(KEYBINDS, "onSummonKey", call -> is(call, HIDING, "show")), "The arms' mode leaves the bar hidden");
		helper.assertTrue(calls(KEYBINDS, "handleTick", call -> is(call, HIDING, "toggle")), "The key of its own does not hide the bar");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void thePointerTakesTheEntryItIsDrawnOver(GameTestHelper helper) {
		for (int entries = 2; entries <= 9; entries++) {
			for (WheelRingRules.Band band : List.of(WheelRingRules.R775, WheelRingRules.CLASSIC)) {
				for (int i = 0; i < entries; i++) {
					WheelRingRules.Sector sector = WheelRingRules.abilitySector(i, entries);
					for (double share : new double[] {0.01, 0.5, 0.99}) {
						double angle = sector.start() + share * sector.width();
						for (double distance : new double[] {band.hub() + 1, 74, 300}) {
							int entry = BarWheelRules.entryAt(Math.sin(angle) * distance, -Math.cos(angle) * distance, entries, band.hub());
							helper.assertTrue(entry == i, "Of " + entries + " the entry " + i + " at " + share + " of its sector is taken for " + entry);
						}
					}
				}
			}
			helper.assertTrue(BarWheelRules.entryAt(0, 0, entries, 0) == -1 && BarWheelRules.entryAt(10, -10, entries, WheelRingRules.R775.hub()) == -1,
					"The middle of the wheel takes an entry");
			helper.assertTrue(BarWheelRules.step(entries - 1, entries, false) == 0 && BarWheelRules.step(0, entries, true) == entries - 1
					&& BarWheelRules.step(0, entries, false) == 1, "The scroll does not go round " + entries + " entries");
		}
		helper.succeed();
	}

	private static boolean is(MethodInsnNode call, String owner, String name) {
		return call.owner.equals(owner) && call.name.equals(name);
	}

	/** @param method null for any of the class */
	private static boolean calls(String type, String method, Predicate<MethodInsnNode> wanted) {
		return instructions(type, method).anyMatch(insn -> insn instanceof MethodInsnNode call && wanted.test(call));
	}

	private static Stream<AbstractInsnNode> instructions(String type, String method) {
		try (InputStream in = BarSelectionWheelGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node.methods.stream()
					.filter(candidate -> method == null || candidate.name.equals(method))
					.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()));
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}
}
