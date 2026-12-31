package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.client.input.controlscheme.BarWheelRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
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
	public static void theWheelOnlyShowsTheBarAndTellsTheServerNothing(GameTestHelper helper) {
		helper.assertTrue(calls(CHOICES, "choose", call -> is(call, RULES, "hudAfterChoice")) && calls(CHOICES, "choose", call -> is(call, INPUT, "setStandHud")),
				"The choice does not reach the bars");
		helper.assertTrue(calls(WHEEL, "takeLit", call -> is(call, CHOICES, "choose")) && calls(WHEEL, "mouseClicked", call -> is(call, WHEEL, "takeLit")),
				"The entry taken is not chosen");
		for (String type : List.of(CHOICES, WHEEL, RULES)) {
			helper.assertTrue(!calls(type, null, call -> call.owner.endsWith("/PacketDistributor")), type + " sends the server a packet: the Stand would come or go");
		}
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
		try (InputStream in = BarSelectionWheelGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node.methods.stream()
					.filter(candidate -> method == null || candidate.name.equals(method))
					.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
					.anyMatch(insn -> insn instanceof MethodInsnNode call && wanted.test(call));
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}
}
