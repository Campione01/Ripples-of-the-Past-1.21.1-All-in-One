package rotp.core.client.input.controlscheme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Predicate;

import rotp.core.client.input.controlscheme.ClientControlScheme.AbilityControlsEntry;
import rotp.core.client.input.controlscheme.ClientControlScheme.InputsByKeyModifier;
import rotp.core.client.ui.screen_jojomenu.ControlSchemeEditorInput;
import rotp.core.powersystem.ability.controls.ControlSchemeSettings;
import rotp.core.powersystem.ability.controls.InputMethod;

import net.neoforged.neoforge.client.settings.KeyModifier;

/**
 * The player's report: "几乎所有替身切换技能的时候都有一个空技能栏". While C was held the row drew a frame for every slot with
 * nothing to show, the wheel a sector, and the selection could rest on one (the first slot locked, the selected ability
 * gone with its nugget, or a slot only for container menus, which the old check counted as shown).
 */
public final class HotbarSelectionRulesSmokeTest {
	private static final AbilityControlsEntry BASE = new AbilityControlsEntry(null, "base");
	private static final AbilityControlsEntry VARIATION = new AbilityControlsEntry(null, "variation");
	private static final Predicate<AbilityControlsEntry> VARIATION_AVAILABLE = entry -> entry == VARIATION;
	private static final Predicate<AbilityControlsEntry> LOCKED = entry -> false;

	private HotbarSelectionRulesSmokeTest() {}

	public static void run() {
		verifySelectionKeepsToUsableSlots();
		verifyNumberKeysCountUsableSlots();
		verifyTenthNumberKey();
		verifyWheelStepsOneSelectableSlot();
		verifyLockedVariationOnASeparateKey();
		verifySavedLayoutOfAnOldSlot();
		verifySourceWiring();
	}

	/** A layout saved while the blink had its own slot still loads: the name is dropped, the slot's place is the base's. */
	private static void verifySavedLayoutOfAnOldSlot() {
		check(ControlSchemeSettings.mergeOrder(List.of("inhale", "time_stop"), List.of("time_stop", "time_stop_blink", "inhale"))
						.equals(List.of("time_stop", "inhale")),
				"a saved layout that names a slot the template no longer has must load without it");
	}

	private static void verifySelectionKeepsToUsableSlots() {
		boolean[] firstLocked = { false, true, true };
		checkEquals(1, HotbarSelectionRules.keepOnUsableSlot(0, -1, firstLocked), "a locked first slot must not hold the selection");
		checkEquals(2, HotbarSelectionRules.keepOnUsableSlot(2, -1, firstLocked), "a usable selection must stay");
		boolean[] selectedGone = { true, false, true };
		checkEquals(2, HotbarSelectionRules.keepOnUsableSlot(1, -1, selectedGone), "the selection moves on to the next usable slot");
		checkEquals(0, HotbarSelectionRules.keepOnUsableSlot(2, -1, new boolean[] { true, false, false }), "the next usable slot wraps around");
		checkEquals(1, HotbarSelectionRules.keepOnUsableSlot(2, 1, new boolean[] { true, true, true }),
				"the selection comes back to the player's pick once it can be used again");
		checkEquals(0, HotbarSelectionRules.keepOnUsableSlot(0, 1, selectedGone), "a pick that cannot be used must not take it back");
		checkEquals(1, HotbarSelectionRules.keepOnUsableSlot(1, -1, new boolean[] { false, false }), "nothing to select leaves the index");
		checkEquals(0, HotbarSelectionRules.keepOnUsableSlot(0, -1, new boolean[0]), "an empty bar leaves the index");
		checkEquals(0, HotbarSelectionRules.keepOnUsableSlot(-1, -1, new boolean[] { true }), "no selection takes the first usable slot");
		checkEquals(0, HotbarSelectionRules.keepOnUsableSlot(9, 9, new boolean[] { true }), "a stale index is taken back");
	}

	private static void verifyNumberKeysCountUsableSlots() {
		boolean[] gaps = { false, true, false, true, true };
		checkEquals(1, HotbarSelectionRules.slotOfNumberKey(0, gaps), "the first key picks the first usable slot");
		checkEquals(4, HotbarSelectionRules.slotOfNumberKey(2, gaps), "the third key picks the third usable slot");
		checkEquals(-1, HotbarSelectionRules.slotOfNumberKey(3, gaps), "a key past the usable slots picks nothing");
		checkEquals(-1, HotbarSelectionRules.numberKeyOfSlot(0, gaps), "a slot that cannot be selected has no key");
		checkEquals(1, HotbarSelectionRules.numberKeyOfSlot(3, gaps), "the digit under a slot is the key that picks it");
		for (int key = 0; key < 3; key++) {
			checkEquals(key, HotbarSelectionRules.numberKeyOfSlot(HotbarSelectionRules.slotOfNumberKey(key, gaps), gaps),
					"a digit and its key must agree");
		}
		checkEquals(-1, HotbarSelectionRules.numberKeyOfSlot(7, gaps), "a slot outside the bar has no key");
	}

	/**
	 * Pass 4c row 61: Gold Experience Requiem's bar has 10 slots, the tenth is Disabler, and 0 left the selection where it
	 * was. The nine hotbar keys and the bar's own tenth key count the selectable slots alike.
	 */
	private static void verifyTenthNumberKey() {
		checkEquals(10, HotbarSelectionRules.NUMBER_KEYS, "the hotbar keys and the tenth key make ten number keys");
		checkEquals(3, HotbarSelectionRules.numberKeyOfInput(3, false), "a hotbar key is its own number key");
		checkEquals(3, HotbarSelectionRules.numberKeyOfInput(3, true), "a hotbar key stays itself when the tenth key shares it");
		checkEquals(9, HotbarSelectionRules.numberKeyOfInput(-1, true), "the tenth key is the tenth number key");
		checkEquals(-1, HotbarSelectionRules.numberKeyOfInput(-1, false), "any other key picks nothing");
		checkEquals(-1, HotbarSelectionRules.numberKeyOfInput(9, false), "there are only nine hotbar keys");

		boolean[] ten = new boolean[10];
		Arrays.fill(ten, true);
		int tenth = HotbarSelectionRules.numberKeyOfInput(-1, true);
		checkEquals(9, HotbarSelectionRules.slotOfNumberKey(tenth, ten), "the tenth key picks slot 10 of a full bar of ten");
		checkEquals(8, HotbarSelectionRules.slotOfNumberKey(HotbarSelectionRules.numberKeyOfInput(8, false), ten),
				"9 still picks slot 9");

		boolean[] elevenOneLocked = new boolean[11];
		Arrays.fill(elevenOneLocked, true);
		elevenOneLocked[2] = false;
		checkEquals(10, HotbarSelectionRules.slotOfNumberKey(tenth, elevenOneLocked),
				"with slot 3 locked the tenth key picks the tenth selectable slot, slot 11");
		checkEquals(9, HotbarSelectionRules.numberKeyOfSlot(10, elevenOneLocked), "and slot 11 shows the tenth key");

		boolean[] eleven = new boolean[11];
		Arrays.fill(eleven, true);
		checkEquals(9, HotbarSelectionRules.slotOfNumberKey(tenth, eleven), "the tenth key picks slot 10 of eleven");
		checkEquals(10, HotbarSelectionRules.numberKeyOfSlot(10, eleven), "slot 11 is the eleventh selectable slot");
		check(HotbarSelectionRules.numberKeyLabel(10, "0") == null, "an eleventh selectable slot has no key: the wheel reaches it");

		check("1".equals(HotbarSelectionRules.numberKeyLabel(0, "0")), "the first key is drawn as 1");
		check("9".equals(HotbarSelectionRules.numberKeyLabel(8, "0")), "the ninth key is drawn as 9");
		check("0".equals(HotbarSelectionRules.numberKeyLabel(9, "0")), "the tenth key is drawn as its binding");
		check("Numpad 0".equals(HotbarSelectionRules.numberKeyLabel(9, "Numpad 0")), "a rebound tenth key is drawn as the new binding");
		check(HotbarSelectionRules.numberKeyLabel(9, null) == null && HotbarSelectionRules.numberKeyLabel(9, "") == null,
				"an unbound tenth key draws nothing");
		check(HotbarSelectionRules.numberKeyLabel(-1, "0") == null, "a slot that cannot be selected draws nothing");
	}

	/** Each wheel event moves the selection one selectable slot in its direction, as on the vanilla hotbar. */
	private static void verifyWheelStepsOneSelectableSlot() {
		boolean[] ten = new boolean[10];
		Arrays.fill(ten, true);
		checkEquals(1, ControlSchemeEditorInput.cycleSlot(0, ten, false), "wheel down from slot 1 goes to slot 2");
		checkEquals(2, ControlSchemeEditorInput.cycleSlot(1, ten, false), "and the second wheel down to slot 3, not slot 7");
		checkEquals(5, ControlSchemeEditorInput.cycleSlot(6, ten, true), "wheel up from slot 7 goes to slot 6");
		checkEquals(0, ControlSchemeEditorInput.cycleSlot(9, ten, false), "wheel down from slot 10 wraps to slot 1");
		checkEquals(9, ControlSchemeEditorInput.cycleSlot(0, ten, true), "wheel up from slot 1 wraps to slot 10");

		boolean[] eleven = new boolean[11];
		Arrays.fill(eleven, true);
		eleven[1] = false;
		eleven[2] = false;
		checkEquals(3, ControlSchemeEditorInput.cycleSlot(0, eleven, false), "a step skips the slots that cannot be selected");
		checkEquals(10, ControlSchemeEditorInput.cycleSlot(9, eleven, false), "the wheel reaches slot 11");
		checkEquals(0, ControlSchemeEditorInput.cycleSlot(10, eleven, false), "and wraps from it");
	}

	/** Shift + LMB on Hierophant Green: locked, the key stays on the base; the grab key does not ask this rule. */
	private static void verifyLockedVariationOnASeparateKey() {
		InputsByKeyModifier marked = new InputsByKeyModifier();
		bind(marked, KeyModifier.NONE, InputMethod.HOLD, BASE);
		bind(marked, VariationKey.DEFAULT_MODIFIER, InputMethod.HOLD, VARIATION);
		marked.markLockedShiftUsesBase(InputMethod.HOLD);
		check(marked.getAll(VariationKey.DEFAULT_MODIFIER, InputMethod.HOLD, VARIATION_AVAILABLE).equals(List.of(VARIATION)),
				"an unlocked variation takes the variation key + its key");
		check(marked.getAll(VariationKey.DEFAULT_MODIFIER, InputMethod.HOLD, LOCKED).equals(List.of(BASE)),
				"a locked variation leaves the variation key + its key on the base");
		check(marked.getAll(KeyModifier.NONE, InputMethod.HOLD, VARIATION_AVAILABLE).equals(List.of(BASE)),
				"the plain key stays the base");

		InputsByKeyModifier grabKey = new InputsByKeyModifier();
		bind(grabKey, KeyModifier.NONE, InputMethod.CLICK, BASE);
		bind(grabKey, VariationKey.DEFAULT_MODIFIER, InputMethod.CLICK, VARIATION);
		check(grabKey.getAll(VariationKey.DEFAULT_MODIFIER, InputMethod.CLICK, LOCKED).equals(List.of(VARIATION)),
				"a grabbing Stand's key must not turn into its heavy punch");
	}

	private static void verifySourceWiring() {
		Path root = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core/client");
		String hud = squash(read(root.resolve("ui/hud_power/PowerHudControlsElement.java")));
		check(!hud.contains(squash("if (hotbarUI.isSelectingAbility || !slotUI.abilities.isEmpty())"))
				&& hud.contains(squash("if (!slotUI.abilities.isEmpty()) {")),
				"the row must not draw a frame for a slot with nothing to show while selecting");
		check(hud.contains(squash("slotUI.numberKey = HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable);")),
				"the digits under the row must be the number keys");

		String scheme = read(root.resolve("input/controlscheme/ClientControlScheme.java"));
		String show = between(scheme, "public AbilityConditionCheck showAbility()", "public AbilityConditionCheck selectableAbility()");
		check(show.contains("PowerHud.isInContainerScreen() ? TriState.TRUE : TriState.FALSE")
						&& show.contains("showAbilityInHUD(ability, forContainerMenu)"),
				"a slot only for container menus must not count as shown outside one");
		String selectable = between(scheme, "public AbilityConditionCheck selectableAbility()", "private AbilityConditionCheck independentVariation(");
		// R775: the availability check is passed in, so that AbilityHotbarVisibilitySmokeTest can run the rule
		check(selectable.contains("AbilityControlsEntry::isAvailable") && selectable.contains("available.test(abilityEntry)"),
				"a locked slot drawn by the setting must not be selectable");

		String input = squash(read(root.resolve("input/InputHandler.java")));
		check(input.contains(squash("keepHotbarSelectionsOnUsableSlots();\n\t\tvanillaKeybinds.handleTick();")),
				"the selection must be kept on a usable slot every client tick");
		check(input.contains(squash("&& abilityHotbar.hasSelectableSlot()")), "C must not open a bar with nothing to select");
		check(input.contains(squash("ControlSchemeEditorInput.cycleSlot(hotbar.slotIndex, hotbar.selectableSlots(), backwards)")),
				"scrolling must only stop on what can be selected");
		check(input.contains(squash("HotbarSelectionRules.slotOfNumberKey(newIndex, hotbar.selectableSlots())")),
				"a number key must pick by what can be selected");

		String wheel = read(root.resolve("ui/AbilitySelectionWheel.java"));
		String shown = between(wheel, "private List<HotbarSlot> shownSlots()", "public void render(");
		check(shown.contains("slot.showAbility() != null"), "the wheel must give a sector only to a slot that draws something");
		check(wheel.contains("int n = sectors.size() + joined.size();") && !wheel.contains("int n = abilities.slots.size()")
						&& wheel.contains("return shownSlots().size() + joinedSlots().size();"),
				"the wheel must divide itself among those slots and the ones of a row that joined the bar");
		// the click goes through the wheel's own target rule with the bar's selectable slots, which refuses a locked sector
		String pick = squash(between(wheel, "protected boolean pickAbilityAt(int mouseX, int mouseY)", "public void commitHoveredSelection()"));
		check(pick.contains(squash("WheelPlacementRules.Target target = WheelPlacementRules.resolveTarget("))
						&& pick.contains(squash("abilities.selectableSlots(),"))
						&& pick.contains(squash("if (target.slotIndex() >= 0) { abilities.pickSlot(target.slotIndex());")),
				"a click on the wheel must pick through its target rule");
		boolean[] firstLocked = { false, true, true };
		check(WheelPlacementRules.resolveTarget(false, 1, firstLocked, 0, false, -1, -1, 0).slotIndex() == -1
						&& WheelPlacementRules.resolveTarget(false, 1, firstLocked, 0, false, -1, -1, 2).slotIndex() == 2,
				"a click on a locked sector must not select it");

		verifyTenthKeyWiring(root, hud, input, squash(wheel));
	}

	private static void verifyTenthKeyWiring(Path root, String hud, String input, String wheel) {
		String keybinds = squash(read(root.resolve("input/VanillaKeybinds.java")));
		check(keybinds.contains(squash("JojoMod.MOD_ID + \".key.hotbar_slot_10\", WHILE_SELECTING_A_HOTBAR, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_0, MAIN_CATEGORY)")),
				"the tenth key must be a key mapping of the core's category, 0 by default, active only while a bar is selecting");
		check(input.contains(squash("HotbarSelectionRules.numberKeyOfInput(vanillaSlot, tenthKey)"))
						&& input.contains(squash("new ClientInputBind(vanillaKeybinds.hotbarSlot10).keyMatches(key, getHeldModifiers())")),
				"a press of the tenth key must count as the tenth number key");
		check(input.contains(squash("int numberKey = hotbarNumberKey(digitKey);")), "picking a slot must know the tenth key");
		check(!input.contains("isVanillaHotbarSlotKey"), "no number key may be read from the vanilla keys alone");
		check(hud.contains(squash("String numberKeyLabel = modInput.hotbarNumberKeyLabel(slot.numberKey);"))
						&& !hud.contains(squash("HotbarSlot.numberKey(")),
				"the row must draw the tenth key's binding under the tenth selectable slot");
		check(wheel.contains(squash("renderClassicNumber(guiGraphics, HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable), i, n,"))
						&& wheel.contains(squash("renderSteelNumber(guiGraphics, HotbarSelectionRules.numberKeyOfSlot(slot.index, selectable), angle,"))
						&& between(wheel, squash("private void renderClassicNumber("), squash("private void renderSteelWheel("))
								.contains(squash("String digit = InputHandler.getInstance().hotbarNumberKeyLabel(numberKey);"))
						&& !wheel.contains(squash("HotbarSlot.numberKey(")),
				"the wheel must draw the tenth key's binding as well");
		String editor = between(read(root.resolve("ui/screen_jojomenu/ControlSchemeScreen.java")),
				"protected int hotbarNumKey(int keyCode, int scanCode)", "public boolean mouseClicked(");
		check(editor.contains("hotbarSlot10") && editor.contains("HotbarSelectionRules.NUMBER_KEYS - 1"),
				"the controls editor must move a slot to place 10 with the tenth key");

		Path lang = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/lang");
		for (String locale : List.of("en_us", "zh_cn", "zh_tw")) {
			String text = read(lang.resolve(locale + ".json"));
			check(text.contains("\"jojo_ripples.key.hotbar_slot_10\":"), locale + " must name the tenth key");
		}
	}

	private static void bind(InputsByKeyModifier binds, KeyModifier modifier, InputMethod inputMethod, AbilityControlsEntry entry) {
		binds.movesByModifier.computeIfAbsent(modifier, m -> new EnumMap<>(InputMethod.class)).put(inputMethod, List.of(entry));
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static String between(String source, String start, String end) {
		int from = source.indexOf(start);
		int to = source.indexOf(end, from + start.length());
		if (from < 0 || to < 0) {
			throw new AssertionError("failed to locate " + start + " .. " + end);
		}
		return source.substring(from, to);
	}

	private static String squash(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static void checkEquals(int expected, int actual, String message) {
		if (expected != actual) {
			throw new AssertionError(message + ": expected " + expected + ", got " + actual);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
