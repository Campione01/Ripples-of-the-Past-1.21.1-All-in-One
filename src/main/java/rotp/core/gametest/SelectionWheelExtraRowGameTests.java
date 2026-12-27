package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.client.input.controlscheme.ExtraRowRules;
import rotp.core.client.input.controlscheme.HotbarSelectionRules;
import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * R773 H1-D19: with the selection wheel on (the default) an add-on's row of the skill bar could not be picked. TWOH's ten
 * slots take every number key, the wheel showed TWOH's own ring only, and a scroll inside the wheel stayed on that ring, so
 * the form row ("Form: Warden", 2 slots) was out of reach. The wheel now shows the row as an arc under its ring, picked by the
 * pointer's direction further out, and its scroll runs from slot 10 on into the row and round to slot 1. Without the wheel
 * the bar works as before. The client's wiring is read from the class files, as the dedicated server loads no client class.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SelectionWheelExtraRowGameTests {
	private static final String INPUT = "rotp/core/client/input/InputHandler";
	private static final String CONTROLS = "rotp/core/client/input/ExtraRowControls";
	private static final String WHEEL = "rotp/core/client/ui/AbilitySelectionWheel";
	private static final String HUD = "rotp/core/client/ui/hud_power/PowerHudControlsElement";
	private static final String RULES = "rotp/core/client/input/controlscheme/ExtraRowRules";
	private static final String WHEEL_RULES = "rotp/core/client/input/controlscheme/WheelExtraRowRules";
	private static final String SELECTION_RULES = "rotp/core/client/input/controlscheme/HotbarSelectionRules";
	/** The ring's icons sit 75 from the centre, its digits 90 (AbilitySelectionWheel.render). */
	private static final double RING_DIGITS = 90;

	private SelectionWheelExtraRowGameTests() {}

	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void thePointerPicksTheRowsSlotsOnTheArc(GameTestHelper helper) {
		List<String> wrong = new ArrayList<>();
		for (int slots = 1; slots <= SkillBarExtraRow.MAX_SLOTS; slots++) {
			for (int slot = 0; slot < slots; slot++) {
				for (double distance : new double[] { WheelExtraRowRules.REACH_RADIUS + 1, WheelExtraRowRules.ICON_RADIUS,
						WheelExtraRowRules.OUTER_RADIUS + 40 }) {
					double[] at = WheelExtraRowRules.slotPoint(slot, slots, distance);
					int picked = WheelExtraRowRules.slotAt(at[0], at[1], slots);
					if (picked != slot) {
						wrong.add(slots + " slots, slot " + slot + " at " + distance + ": picked " + picked);
					}
				}
				double[] ring = WheelExtraRowRules.slotPoint(slot, slots, 60);
				if (WheelExtraRowRules.slotAt(ring[0], ring[1], slots) != -1) {
					wrong.add(slots + " slots: the pointer on the ring in the arc's direction left the ring");
				}
			}
			double edge = slots * WheelExtraRowRules.SLOT_SPAN / 2 + 0.01;
			for (double angle : new double[] { WheelExtraRowRules.CENTRE_ANGLE - edge, WheelExtraRowRules.CENTRE_ANGLE + edge, 0,
					Math.PI / 2, 3 * Math.PI / 2 }) {
				double x = Math.sin(angle) * WheelExtraRowRules.ICON_RADIUS;
				double y = -Math.cos(angle) * WheelExtraRowRules.ICON_RADIUS;
				if (WheelExtraRowRules.slotAt(x, y, slots) != -1) {
					wrong.add(slots + " slots: the arc took a pointer outside it at angle " + angle);
				}
			}
		}
		helper.assertTrue(wrong.isEmpty(), "The wheel picked the row's slots wrongly:\n  " + String.join("\n  ", wrong));
		double[] left = WheelExtraRowRules.slotPoint(0, 2, WheelExtraRowRules.ICON_RADIUS);
		double[] right = WheelExtraRowRules.slotPoint(1, 2, WheelExtraRowRules.ICON_RADIUS);
		helper.assertTrue(left[0] < 0 && right[0] > 0 && left[1] > 0 && right[1] > 0,
				"The row's arc is not under the ring with its first slot on the left, as on the HUD");
		helper.assertTrue(WheelExtraRowRules.slotAt(0, 0, 2) == -1 && WheelExtraRowRules.slotAt(1, 1, 0) == -1,
				"The centre or a row with no slot picked a slot");
		helper.assertTrue(RING_DIGITS < WheelExtraRowRules.REACH_RADIUS
				&& WheelExtraRowRules.REACH_RADIUS < WheelExtraRowRules.INNER_RADIUS
				&& WheelExtraRowRules.INNER_RADIUS < WheelExtraRowRules.ICON_RADIUS
				&& WheelExtraRowRules.ICON_RADIUS < WheelExtraRowRules.OUTER_RADIUS,
				"The arc runs into the ring's digits, or the pointer reaches it before its band");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void aScrollInTheWheelRunsFromSlotTenIntoTheRow(GameTestHelper helper) {
		helper.assertTrue(ExtraRowRules.scrollReachesRow(true, true),
				"With the wheel open on its bar, the scroll stays on the ring and never reaches the row (H1-D19)");
		helper.assertTrue(ExtraRowRules.scrollReachesRow(false, false) && ExtraRowRules.scrollReachesRow(false, true),
				"Without the wheel the scroll no longer runs on into the row");
		helper.assertTrue(!ExtraRowRules.scrollReachesRow(true, false),
				"A wheel open on another bar than the row's took the row into its scroll");
		boolean[] twoh = new boolean[10];
		Arrays.fill(twoh, true);
		int afterTen = ExtraRowRules.cycle(9, twoh, 2, false);
		int afterRow = ExtraRowRules.cycle(afterTen + 1, twoh, 2, false);
		helper.assertTrue(afterTen == 10 && ExtraRowRules.cycle(10, twoh, 2, false) == 11 && afterRow == 0,
				"From slot 10 the scroll does not go into the form row and round to slot 1: " + afterTen + ", " + afterRow);
		helper.assertTrue(ExtraRowRules.cycle(0, twoh, 2, true) == 11, "Backwards from slot 1 the scroll does not reach the row");
		helper.assertTrue(ExtraRowRules.slotOfNumberKey(9, 10, 2) == -1,
				"Setup: TWOH's ten slots no longer take every number key, which is why the wheel has to show the row");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void theWheelShowsAndPicksTheRow(GameTestHelper helper) {
		helper.assertTrue(callsWith(INPUT, "hotbarScroll", CONTROLS, "onScroll", "Lrotp/core/client/ui/AbilitySelectionWheel;")
				&& calls(CONTROLS, "onScroll", RULES, "scrollReachesRow"),
				"The scroll inside the wheel does not go through the row's scroll (InputHandler.hotbarScroll)");
		helper.assertTrue(rowScrollTakesTheOpenWheel(),
				"InputHandler.hotbarScroll asks the row's scroll only without the wheel, or does not hand it the open wheel");
		helper.assertTrue(calls(WHEEL, "render", CONTROLS, "rowBeside") && calls(WHEEL, "render", WHEEL, "renderExtraRow")
				&& calls(WHEEL, "renderExtraRow", WHEEL_RULES, "slotStartAngle"),
				"The wheel does not draw the row beside its bar");
		helper.assertTrue(calls(WHEEL, "extraSlotAt", WHEEL_RULES, "slotAt") && calls(WHEEL, "render", WHEEL, "extraSlotAt")
				&& calls(WHEEL, "pickAbilityAt", WHEEL, "extraSlotAt"),
				"The wheel's pointer and click do not reach the row's arc");
		helper.assertTrue(calls(WHEEL, "render", CONTROLS, "pickFromWheel") && calls(WHEEL, "commitHoveredSelection", CONTROLS, "pickFromWheel")
				&& calls(WHEEL, "pickAbilityAt", CONTROLS, "pickFromWheel"),
				"A slot of the row under the pointer, clicked or held when the switch key is let go is not picked");
		helper.assertTrue(calls(CONTROLS, "onScroll", WHEEL, "pointAtExtraSlot"),
				"A scroll step into the row leaves the wheel's pointer on the ring");
		helper.succeed();
	}

	/** Six skills of a Stand and the four slots of a sword it was lent: one count, one ring; the row that has not joined keeps its arc. */
	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void aJoinedRowGoesOnInTheStandsRing(GameTestHelper helper) {
		boolean[] stand = new boolean[6];
		Arrays.fill(stand, true);
		for (int slot = 0; slot < 4; slot++) {
			helper.assertTrue(ExtraRowRules.numberKeyOfSlot(slot, 6) == 6 + slot && ExtraRowRules.slotOfNumberKey(6 + slot, 6, 4) == slot
					&& ExtraRowRules.cycle(5 + slot, stand, 4, false) == 6 + slot, "the count does not go on from the Stand's skills at slot " + slot);
		}
		helper.assertTrue(ExtraRowRules.cycle(9, stand, 4, false) == 0, "past the last slot the scroll does not come round");
		helper.assertTrue(calls(WHEEL, "joinedSlots", CONTROLS, "joins") && calls(WHEEL, "ringSectors", WHEEL, "joinedSlots")
				&& calls(WHEEL, "sectorAt", WHEEL, "ringSectors") && calls(WHEEL, "extraSlotAt", WHEEL, "sectorAt")
				&& calls(WHEEL, "pointAtExtraSlot", WHEEL, "ringSectors"), "the pointer does not find a joined slot in the abilities' ring");
		helper.assertTrue(calls(WHEEL, "arcRow", CONTROLS, "joins") && calls(WHEEL, "extraRowBoxes", WHEEL, "arcRow")
				&& calls(WHEEL, "extraNumberWidths", WHEEL, "arcRow"), "a joined row still takes room for an arc");
		helper.assertTrue(calls(HUD, "prepare", CONTROLS, "joins") && calls(HUD, "prepare", HUD, "addJoinedSlots"),
				"the bar does not take a joined row's slots into its line");
		helper.succeed();
	}

	// the first stills showed the hovered slot's icon gone: the lifted sector hid it through the depth test
	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void theRowsIconsStayAboveTheHoveredSector(GameTestHelper helper) {
		helper.assertTrue(WheelExtraRowRules.iconDepth() > WheelExtraRowRules.highlightDepth(),
				"The arc's icons are not drawn above its hovered sector, which then hides the hovered slot's icon");
		helper.assertTrue(calls(WHEEL, "renderExtraRow", WHEEL_RULES, "highlightDepth")
				&& calls(WHEEL, "renderExtraRow", WHEEL_RULES, "iconDepth"),
				"The wheel does not lift the arc's icons above its hovered sector (AbilitySelectionWheel.renderExtraRow)");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "selection_wheel_extra_row", timeoutTicks = 20)
	public static void theBarsHintSaysWhatTheSwitchKeyDoesInEachMode(GameTestHelper helper) {
		String wheel = HotbarSelectionRules.switchHintKey(true, true);
		String scroll = HotbarSelectionRules.switchHintKey(false, true);
		String keys = HotbarSelectionRules.switchHintKey(false, false);
		helper.assertTrue(wheel.equals(HotbarSelectionRules.switchHintKey(true, false)) && !wheel.equals(scroll)
				&& !scroll.equals(keys) && !wheel.equals(keys), "The bar's hint does not follow the wheel and scroll settings");
		helper.assertTrue(calls(HUD, "prepare", SELECTION_RULES, "switchHintKey"), "The HUD's bar hint is not chosen by the mode");
		for (String language : new String[] { "en_us", "zh_cn", "zh_tw" }) {
			JsonObject texts = lang(language);
			for (String key : new String[] { wheel, scroll, keys }) {
				helper.assertTrue(texts.has(key) && texts.get(key).getAsString().contains("%s"),
						language + " has no " + key + " naming the bound key");
			}
		}
		helper.assertTrue(lang("zh_tw").get(wheel).getAsString().contains("按住"), "zh_tw: the wheel's hint does not say to hold the key");
		helper.succeed();
	}

	private static JsonObject lang(String language) {
		String path = "/assets/jojo_ripples/lang/" + language + ".json";
		try (InputStream in = SelectionWheelExtraRowGameTests.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("Missing " + path);
			}
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + path, e);
		}
	}

	private static ClassNode read(String type) {
		try (InputStream in = SelectionWheelExtraRowGameTests.class.getResourceAsStream("/" + type + ".class")) {
			if (in == null) {
				throw new IllegalStateException("Missing class file " + type);
			}
			ClassNode node = new ClassNode();
			new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			return node;
		}
		catch (IOException e) {
			throw new IllegalStateException("Could not read " + type, e);
		}
	}

	/**
	 * hotbarScroll hands the wheel it found to the row's scroll (its last argument is a local, not null) and tests no
	 * reference for null between its last early return and that call: the old wiring asked the row only when no wheel was open.
	 */
	private static boolean rowScrollTakesTheOpenWheel() {
		for (MethodNode method : read(INPUT).methods) {
			if (!method.name.equals("hotbarScroll")) {
				continue;
			}
			AbstractInsnNode[] code = method.instructions.toArray();
			for (int i = 0; i < code.length; i++) {
				if (code[i] instanceof MethodInsnNode call && call.owner.equals(CONTROLS) && call.name.equals("onScroll")) {
					int argument = i - 1;
					while (argument >= 0 && code[argument].getOpcode() < 0) {
						argument--;
					}
					if (argument < 0 || code[argument].getOpcode() != Opcodes.ALOAD) {
						return false;
					}
					for (int j = argument - 1; j >= 0 && code[j].getOpcode() != Opcodes.IRETURN; j--) {
						if (code[j].getOpcode() == Opcodes.IFNULL || code[j].getOpcode() == Opcodes.IFNONNULL) {
							return false;
						}
					}
					return true;
				}
			}
		}
		return false;
	}

	private static boolean calls(String type, String method, String owner, String name) {
		return callsWith(type, method, owner, name, "");
	}

	private static boolean callsWith(String type, String method, String owner, String name, String inDescriptor) {
		return read(type).methods.stream()
				.filter(candidate -> candidate.name.equals(method))
				.flatMap(candidate -> Arrays.stream(candidate.instructions.toArray()))
				.anyMatch(insn -> insn instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)
						&& call.desc.contains(inDescriptor));
	}
}
