package rotp.core.client.input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import rotp.core.client.input.controlscheme.ExtraRowRules;

/**
 * R773 ADDENDUM-61 section 3, the client's contract for an add-on's row of the skill bar: one selection across the HUD's
 * own bar and the row (number keys go on counting, the scroll runs through both), the use key on the row picked last, a
 * summoned Stand keeping the mouse buttons, no key of its own, and the HUD drawing the row with or without a power HUD.
 */
public final class SkillBarExtraRowSmokeTest {
	private SkillBarExtraRowSmokeTest() {}

	public static void main(String[] args) {
		verifyFocus();
		verifyUseKey();
		verifyNumberKeys();
		verifyScroll();
		verifyInputWiring();
		verifyHudWiring();
		verifyApiStaysOffTheClient();
		WheelRingSmokeTest.run();
		System.out.println("Skill bar extra row smoke test passed");
	}

	private static void verifyFocus() {
		require(!ExtraRowRules.focused(false, true), "beside the HUD's bar, the use key stays on it until the row is picked");
		require(ExtraRowRules.focused(true, true), "a picked row takes the use key");
		require(ExtraRowRules.focused(false, false), "alone on the keys, the row has the use key");
		require(ExtraRowRules.keepSlot(1, 1) == 0 && ExtraRowRules.keepSlot(1, 2) == 1 && ExtraRowRules.keepSlot(-1, 2) == 0,
				"the selection stays on the row as it shrinks");
		verifySelectionFollowsItsSlot();
	}

	/** The row of a lent sword as its power is put into the blade, runs out, and as the sword comes back and is lent again. */
	private static void verifySelectionFollowsItsSlot() {
		List<String> lent = List.of("charge", "phasing", "take back");
		List<String> running = List.of("charge", "charged phasing", "charged draw", "take back");
		List<String> own = List.of("phasing", "lend");
		require(ExtraRowRules.followSlot(lent, 0, running) == 0 && ExtraRowRules.followSlot(lent, 2, running) == 3,
				"a slot that is still there keeps the selection, wherever it stands");
		require(ExtraRowRules.followSlot(lent, 1, running) == 1 && ExtraRowRules.followSlot(running, 1, lent) == 1,
				"a stroke that is exchanged for another one hands the selection on");
		require(ExtraRowRules.followSlot(running, 2, lent) == 1,
				"the stroke that goes leaves it on the other stroke, never on the sword's way back, which has moved to its place");
		for (List<String> back : List.of(own, List.of("phasing", "over into another sword"))) {
			for (int stroke = 0; stroke < 3; stroke++) {
				require(ExtraRowRules.followSlot(running, stroke, back) == 0,
						"the sword leaves the Stand with the power in it: slot " + stroke + " falls on the plain stroke, not on " + back.get(1));
			}
			require(ExtraRowRules.followSlot(lent, 0, back) == 0 && ExtraRowRules.followSlot(running, 3, back) == 1,
					"the power that goes falls on the stroke too, the way back on the last slot");
		}
		require(ExtraRowRules.followSlot(lent, 2, own) == 1 && ExtraRowRules.followSlot(own, 1, lent) == 2, "there and back is one slot's work");
		require(ExtraRowRules.followSlot(List.of("a", "b"), 1, List.of("a")) == 0 && ExtraRowRules.followSlot(List.of("a", "b"), 0, List.of("b")) == 0
				&& ExtraRowRules.followSlot(List.of("a", "a"), 1, List.of("a", "a")) == 1 && ExtraRowRules.followSlot(List.of("a", "b"), 1, List.of("c", "d")) == 1
				&& ExtraRowRules.followSlot(List.of(), 0, List.of("a")) == 0, "a row of two goes on as before");
	}

	private static void verifyUseKey() {
		require(ExtraRowRules.takesUseKey(true, false, true), "a keyboard use key is the row's");
		require(!ExtraRowRules.takesUseKey(true, true, true), "a mouse button a summoned Stand takes stays the Stand's");
		require(ExtraRowRules.takesUseKey(true, true, false), "a mouse button with no Stand out may be the row's");
		require(!ExtraRowRules.takesUseKey(false, false, false), "the row not picked leaves the use key to the HUD's bar");
	}

	private static void verifyNumberKeys() {
		require(ExtraRowRules.slotOfNumberKey(3, 3, 2) == 0 && ExtraRowRules.slotOfNumberKey(4, 3, 2) == 1,
				"after three slots of the HUD's bar, keys 4 and 5 pick the row's");
		require(ExtraRowRules.slotOfNumberKey(2, 3, 2) == -1 && ExtraRowRules.slotOfNumberKey(5, 3, 2) == -1,
				"the HUD's own keys and keys past the row are not the row's");
		require(ExtraRowRules.slotOfNumberKey(0, 0, 2) == 0 && ExtraRowRules.slotOfNumberKey(1, 0, 2) == 1
				&& ExtraRowRules.slotOfNumberKey(-1, 0, 2) == -1, "alone, keys 1 and 2 pick the row's slots");
		require(ExtraRowRules.numberKeyOfSlot(0, 3) == 3 && ExtraRowRules.numberKeyOfSlot(1, 8) == 9,
				"the digit drawn under a row's slot is the key that picks it");
		require(ExtraRowRules.numberKeyOfSlot(1, 9) == -1 && ExtraRowRules.numberKeyOfSlot(-1, 0) == -1,
				"no digit past the bar's ten number keys");
	}

	private static void verifyScroll() {
		boolean[] power = { true, false, true };
		require(ExtraRowRules.cycle(0, power, 2, false) == 2, "the scroll skips the HUD's unselectable slot");
		require(ExtraRowRules.cycle(2, power, 2, false) == 3 && ExtraRowRules.cycle(3, power, 2, false) == 4,
				"past the HUD's last slot the scroll goes on into the row");
		require(ExtraRowRules.cycle(4, power, 2, false) == 0, "past the row it comes round to the HUD's first slot");
		require(ExtraRowRules.cycle(0, power, 2, true) == 4 && ExtraRowRules.cycle(3, power, 2, true) == 2,
				"backwards it runs the other way round");
		require(ExtraRowRules.cycle(0, new boolean[0], 2, false) == 1 && ExtraRowRules.cycle(1, new boolean[0], 2, false) == 0,
				"alone, the scroll goes round the row");
		require(ExtraRowRules.cycle(0, new boolean[] { false }, 0, false) == -1, "nothing to select, nowhere to go");
		require(ExtraRowRules.position(true, 1, 1, 3) == 4 && ExtraRowRules.position(false, 1, 1, 3) == 1,
				"the selection counts the HUD's slots, then the row's");
	}

	private static void verifyInputWiring() {
		String input = compact(source("client/input/InputHandler.java"));
		String press = between(input, "caseInputConstants.PRESS->{", "caseInputConstants.RELEASE->{");
		require(press.contains("ExtraRowControls.PressextraRowPress=ExtraRowControls.onPress(this,key,keyModifier);")
				&& press.contains("if(extraRowPress!=ExtraRowControls.Press.PASS){keysPressedWithAbility.add(key);returnextraRowPress==ExtraRowControls.Press.CANCEL;}"),
				"a press reaches the row first, and a press the row took goes no further");
		require(press.indexOf("ExtraRowControls.onPress(") < press.indexOf("getActiveControlSchemeForInput(key,heldModifiers)"),
				"the row sees a press before the HUD's own keys, so it works with no power HUD at all");
		require(between(input, "caseInputConstants.RELEASE->{", "checkStopHotbarSelection(key);").contains("ExtraRowControls.onRelease(key);"),
				"the row's own selection ends with its switch key");
		require(input.contains("if(!inputsDisabled&&ExtraRowControls.onScroll(this,scrollDelta,curWheel))returntrue;"),
				"the scroll runs on into the row, outside the wheel and inside it on the row's bar (H1-D19)");
		require(between(input, "publicbooleanisSelectingAnyHotbar(){", "publicbooleanisSelectingAbility(").contains(
				"returnExtraRowControls.isSelectingAlone(this);"), "the tenth number key works for the row alone too");
		require(input.contains("ExtraRowControls.clear();"), "logging out forgets the row's selection");
		require(compact(source("client/input/controlscheme/ClientControlScheme.java")).contains(
				"pickedSlot=index>=0&&index<slots.size()?slots.get(index):null;ExtraRowControls.onPowerSlotPicked(this);"),
				"the player's own pick of a slot of the HUD's bar takes the use key back to it");

		String controls = compact(source("client/input/ExtraRowControls.java"));
		require(controls.contains("ExtraRowRules.takesUseKey(isFocused(primary),InputHandler.isMouseButton(key),input.standTakesMouseButtons())"),
				"the use key is read through the Stand's mouse-button rule");
		require(controls.contains("newClientInputBind(input.vanillaKeybinds.useAbility).keyMatches(key,modifier)")
				&& controls.contains("newClientInputBind(input.vanillaKeybinds.switchSpecial).keyMatches(key,modifier)")
				&& controls.contains("hotbar.useAbilityKey.usesVanillaMapping(input.vanillaKeybinds.useAbility)"),
				"the row is used with the ability bar's own use and switch keys");
		require(controls.contains("if(SkillBarExtraRows.press(active,slot)){input.onResolvedKeyAsClick(key);returnPress.CANCEL;}"),
				"a press of the use key on the row runs the selected slot's callback");
		require(controls.contains("wheel.closeKeepingSelection();"), "a number key into the row closes the wheel without its hover");
		for (String file : List.of("client/input/ExtraRowControls.java", "client/input/controlscheme/ExtraRowRules.java",
				"api/skillbar/SkillBarExtraRows.java")) {
			String text = source(file);
			require(!text.contains("new KeyMapping") && !text.contains("new Jokerge") && !text.contains("event.register("),
					file + " adds no key of its own");
		}
	}

	private static void verifyHudWiring() {
		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("shownExtraRow=ExtraRowControls.row();if(shownKeys(input).scheme()==null&&shownExtraRow==null)returnfalse;"),
				"the bar shows a row with no power HUD at all");
		require(hud.contains("if(controlScheme!=null)this.prepare(hud,controlScheme,font,input.getCurModifier(),standSkin);"
				+ "this.prepareExtraRow(shownExtraRow,input,font);"), "the row is laid out under the HUD's own rows");
		require(hud.contains("renderExtraRow(x,y,mc,guiGraphics,font,textColor,alpha,controlsEnabled);"), "the row is drawn");
		require(hud.contains("if(hotbar.keybind!=null&&!hotbar.yieldsUseKey){")
				&& hud.contains("ClassicHotbar.drawSelection(guiGraphics.pose(),green,x,y,yieldedSelectionTint(hotbar,green?alpha:selectionTint));")
				&& hud.contains("returnhotbar.yieldsUseKey?ARGB32.multiply(tint,OTHER_ROW_SELECTION_TINT):tint;")
				&& hud.contains("row.keybind=row.focused?useKey:null;"),
				"the use key is drawn beside the one row it acts on, the other row's selection dimmed");
		require(hud.contains("ClassicHotbar.drawRow(guiGraphics.pose(),x,y,slots.size(),null,alpha);")
				&& hud.contains("slot.usable()?alpha:ARGB32.multiply(alpha,unusableIconTint())")
				&& hud.contains("renderCooldownFill(guiGraphics,x,y,slot.cooldown());"),
				"the row's slots are the bar's own: its sprite, the dim of an unusable move, the cooldown fill");
		require(hud.contains("row.numberKeys[i]=ExtraRowRules.numberKeyOfSlot(i,powerSelectable);"),
				"the digits under the row go on from the HUD's bar");
		require(hud.contains("if(!hotbarUI.slots.isEmpty()&&shownExtraRow!=null&&ExtraRowControls.joins(modInput,hotbar)){"
				+ "addJoinedSlots(hotbarUI,hotbar,shownExtraRow.row());}CompactStandHotbarWindow.RangevisibleRange=")
				&& hud.contains("if(active==null||this.hotbars.stream().anyMatch(line->line.hasJoinedRow))return;")
				&& hud.contains("slotUI.numberKey=ExtraRowRules.numberKeyOfSlot(i,powerSelectable);line.slots.add(slotUI);"),
				"a row that joins the Stand's bar is its next slots, its number keys too, and has no line of its own");
		require(compact(source("client/input/ExtraRowControls.java")).contains("if(active==null||!active.row().joined()){returnfalse;}"
				+ "ClientControlSchemescheme=input.getActiveControlScheme();returnscheme!=null&&scheme.powerClassCosmetic==PowerClass.STAND;"),
				"it joins a Stand's bar only");
		require(hud.contains("TooltipParams.set(TooltipParams.paperStyle());break;"), "a slot's name shows in the paper tooltip");
		require(compact(source("client/ui/hud_power/PowerHud.java")).contains("if(hotbar.selected!=null&&!hotbar.yieldsUseKey){"),
				"a bar that gave the use key away has no selected ability");
		require(compact(source("client/ui/AbilitySelectionWheel.java")).contains(
				"publicvoidcloseKeepingSelection(){hoveredSlotIndex=-1;hoveredExtraSlot=-1;onClose();}"),
				"the wheel can close without its hover, on the ring or on the row's arc");
	}

	// the registry and the rows are loaded by the game test server too: nothing of the client's in them
	private static void verifyApiStaysOffTheClient() {
		for (String file : List.of("api/skillbar/SkillBarExtraRows.java", "api/skillbar/SkillBarExtraRow.java",
				"api/skillbar/SkillBarExtraRowProvider.java")) {
			String text = source(file);
			require(!text.contains("net.minecraft.client") && !text.contains("rotp.core.client") && !text.contains("@OnlyIn"),
					file + " stays loadable on a server");
		}
	}

	static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start >= 0 ? text.indexOf(to, start + from.length()) : -1;
		require(start >= 0 && end > start, "cannot find " + from + " .. " + to);
		return text.substring(start, end);
	}

	static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("SkillBarExtraRowSmokeTest: cannot read " + path, e);
		}
	}

	static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("SkillBarExtraRowSmokeTest: " + message);
		}
	}
}
