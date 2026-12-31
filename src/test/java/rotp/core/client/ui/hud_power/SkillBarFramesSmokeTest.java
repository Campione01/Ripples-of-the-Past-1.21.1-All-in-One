package rotp.core.client.ui.hud_power;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import rotp.core.api.client.hud.SkillFramesSmokeTest;
import rotp.core.api.skillbar.SkillBarExtraRow;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.CoolingIcon;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The HUD's skill bar in its two looks (owner 12-15). The R775 look, the default (12-22): the official row with its inside
 * untouched, a rim by what a slot does, the icon alone showing its cooldown, the gold frame of the chosen slot, sunk with its key, the arrows of the compact bar, no instruction line. The classic look: the official port's hotbar pieces
 * (ClassicHotbarSmokeTest), the gold recalled fill and the switch hint. Checks the rules, the layout of each look and that
 * the bar draws each look. Run by WheelFramesSmokeTest.
 */
public final class SkillBarFramesSmokeTest {
	private static int checks;

	private SkillBarFramesSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Skill bar frames smoke test passed (" + checks + " checks)");
	}

	/** The red button and the black outline of the mouse are told from the Stand's colour, whatever it is; others keep theirs. */
	private static void verifyArmsModeMouse() {
		for (int color : new int[] { 0x000000, 0x200810, 0x101840, 0xFF0000, 0xC01020, 0xFF5010, 0x600000, 0x8E45FF, 0x40A060, 0xFFFFFF }) {
			int tint = ArmsModeMouse.tint(color);
			int red = tint >> 16 & 0xFF;
			int green = tint >> 8 & 0xFF;
			int blue = tint & 0xFF;
			String shown = Integer.toHexString(color) + " is shown as " + Integer.toHexString(tint);
			require(tint >>> 24 == 0 && 0.2126F * red + 0.7152F * green + 0.0722F * blue >= 0.44F * 255.0F, "too dark: " + shown);
			require(red < 200 || Math.max(green, blue) >= 150, "as red as the button: " + shown);
		}
		require(ArmsModeMouse.tint(0x80E0FF) == 0x80E0FF && ArmsModeMouse.tint(0xFFE040) == 0xFFE040, "a clear colour is changed");
	}

	public static void run() {
		verifyRims();
		verifyPulses();
		verifyCooling();
		verifyUsable();
		verifyArrows();
		verifyLayoutByLook();
		verifyBarDrawsBothLooks();
		verifyWarnings();
		verifyArmsModeMouse();
		RunningRimSmokeTest.run();
		ClassicHotbarSmokeTest.run();
		SkillFramesSmokeTest.run();
	}

	/** A locked slot shows its cold rim whatever it does; then held, pressed, recalled, on, unusable, in that order. */
	private static void verifyRims() {
		require(SkillBarFrames.rim(true, true, true, true, true, false, true) == SkillSprite.LOCKED, "a locked slot shows the lock first");
		require(SkillBarFrames.rim(false, true, true, true, true, false, false) == SkillSprite.HELD
				&& SkillBarFrames.rim(false, true, true, true, true, false, true) == SkillSprite.HELD_LIT,
				"a held-ready slot shows its green rim, the whole of it lit every other beat");
		require(SkillBarFrames.rim(false, false, true, true, true, false, true) == SkillSprite.PRESSED, "a pressed slot is sunk");
		require(SkillBarFrames.pressed(false, true, true) && SkillBarFrames.pressed(true, false, false) && !SkillBarFrames.pressed(false, false, true),
				"a slot is pressed while its key is down, whatever the skill does, and after a click");
		require(!SkillBarFrames.pressed(false, true, false), "of a key's click and hold only the one that took the press");
		require(SkillBarFrames.rim(false, false, false, true, true, false, true) == SkillSprite.RECALLED,
				"a skill going on with the Stand recalled shows its jade rim");
		require(SkillBarFrames.rim(false, false, false, false, true, false, false) == SkillSprite.ACTIVE,
				"what an add-on's policy marks shows the cyan rim with its lamp");
		require(SkillBarFrames.rim(false, false, false, false, false, false, false) == SkillSprite.UNUSABLE,
				"a slot that cannot be used shows the dimmed rim");
		require(SkillBarFrames.rim(false, false, false, false, false, true, true) == null, "a slot at rest is the row's own");
		for (SkillSprite rim : new SkillSprite[] { SkillSprite.HELD, SkillSprite.HELD_LIT, SkillSprite.PRESSED, SkillSprite.RECALLED,
				SkillSprite.ACTIVE }) {
			require(SkillBarFrames.liesOver(rim), rim + " lies over a neighbour that cannot be used");
		}
		require(!SkillBarFrames.liesOver(SkillSprite.UNUSABLE) && !SkillBarFrames.liesOver(SkillSprite.LOCKED), "those two lie under");
		require(SkillBarFrames.overChosen(SkillSprite.HELD) == SkillSprite.HELD && SkillBarFrames.overChosen(SkillSprite.HELD_LIT) == SkillSprite.HELD_LIT
				&& SkillBarFrames.overChosen(SkillSprite.ACTIVE) == SkillSprite.LAMP_ACTIVE
				&& SkillBarFrames.overChosen(SkillSprite.RECALLED) == SkillSprite.LAMP_RECALLED,
				"what the chosen slot does stays to be seen on its gold frame");
		require(SkillBarFrames.overChosen(SkillSprite.PRESSED) == null && SkillBarFrames.overChosen(SkillSprite.UNUSABLE) == null
				&& SkillBarFrames.overChosen(null) == null, "a press sinks the gold frame itself, what cannot be used shows on the icon alone");
	}

	/** While the bar selects the chosen frame's gold steps down and up; the held rim: two beats of 6 ticks. */
	private static void verifyPulses() {
		float[] ticks = { 0F, 4.9F, 5F, 9.9F, 10F, 14.9F, 15F, 19.9F, 20F, 25.1F, -0.1F };
		int[] light = { 0xFF, 0xFF, 0xE0, 0xE0, 0xC4, 0xC4, 0xE0, 0xE0, 0xFF, 0xE0, 0xE0 };
		for (int i = 0; i < ticks.length; i++) {
			require(SkillBarFrames.chosenPulse(ticks[i]) == (0xFF000000 | light[i] * 0x010101), "the chosen frame at " + ticks[i]
					+ " ticks is 0x" + Integer.toHexString(SkillBarFrames.chosenPulse(ticks[i])));
		}
		require(!SkillBarFrames.heldLit(0L) && !SkillBarFrames.heldLit(299L) && SkillBarFrames.heldLit(300L)
				&& SkillBarFrames.heldLit(599L) && !SkillBarFrames.heldLit(600L), "the held rim changes every 300 ms");
	}

	/** Only the rows of the icon that still cool are grey, whole rows, from the top. */
	private static void verifyCooling() {
		require(CoolingIcon.rows(0) == 0 && CoolingIcon.rows(0.5F) == 8 && CoolingIcon.rows(1) == 16 && CoolingIcon.rows(0.03F) == 0
				&& CoolingIcon.rows(0.04F) == 1 && CoolingIcon.rows(-1) == 0 && CoolingIcon.rows(3) == 16, "the icon's rows that cool");
	}

	/** The frame's usable state follows the icon's tint: a queued press and a held key's own press are usable. */
	private static void verifyUsable() {
		ResourceLocation namespace = ResourceLocation.fromNamespaceAndPath("rotp_test", "power");
		AbilityType<Ability> type = new AbilityType<>(ResourceLocation.fromNamespaceAndPath("rotp_test", "frames"), Ability::new);
		Ability ability = type.createInstance(new AbilityId(null, namespace, "frames"));
		PowerHudControlsElement.AbilityBindUI slot = new PowerHudControlsElement.AbilityBindUI();
		slot.ability = check(ability, ConditionCheck.POSITIVE);
		require(PowerHudControlsElement.slotUsable(slot), "a usable slot");
		slot.ability = check(ability, ConditionCheck.NEGATIVE);
		require(!PowerHudControlsElement.slotUsable(slot), "a refused slot is not usable");
		slot.ability = check(ability, ConditionCheck.NEGATIVE.asCooldownOnly());
		require(PowerHudControlsElement.slotUsable(slot), "a slot that only cools is drawn usable: its icon's grey rows tell the cooldown");
		require(PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT, slot.ability, false) == BlitFloat.NO_TINT
				&& PowerHudControlsElement.abilityColor(BlitFloat.NO_TINT, slot.ability, true) == PowerHudControlsElement.unusableIconTint(true),
				"what is ready again of its icon has its full colour; the classic look dims it whole");
		slot.ability = check(ability, ConditionCheck.NEGATIVE_QUEUED);
		require(PowerHudControlsElement.slotUsable(slot), "a queued press is drawn usable");
		slot.ability = check(ability, ConditionCheck.NEGATIVE_OWN_HELD_PRESSED_AGAIN);
		require(PowerHudControlsElement.slotUsable(slot), "the held key's own slot is drawn usable, as its icon");
		slot.ability = check(ability, ConditionCheck.POSITIVE);
		slot.givenToItem = true;
		require(!PowerHudControlsElement.slotUsable(slot), "a slot whose press goes to a held item is drawn unusable");
		ResourceLocation icon = ResourceLocation.fromNamespaceAndPath("rotp_test", "icon");
		require(SkillBarFrames.extraSlotUsable(new SkillBarExtraRow.Slot(icon, Component.literal("cooling"), 0.5F, false, () -> {}))
				&& SkillBarFrames.extraSlotUsable(new SkillBarExtraRow.Slot(icon, Component.literal("ready"), 0, true, () -> {}))
				&& !SkillBarFrames.extraSlotUsable(new SkillBarExtraRow.Slot(icon, Component.literal("refused"), 0, false, () -> {})),
				"an add-on's slot that cools is drawn usable, one it refuses is not");
		SkillBarExtraRow.Slot goesOn = new SkillBarExtraRow.Slot(icon, Component.literal("goes on"), 0, false, () -> {}, 0.5F);
		require(SkillBarFrames.extraSlotUsable(goesOn) && SkillBarFrames.extraRim(goesOn, false) == SkillSprite.ACTIVE
				&& SkillBarFrames.extraRim(goesOn, true) == SkillSprite.PRESSED, "one that goes on is lit, whether it can be used or not");
		require(SkillBarFrames.extraRim(new SkillBarExtraRow.Slot(icon, Component.literal("ready"), 0, true, () -> {}), false) == null
				&& SkillBarFrames.extraRim(new SkillBarExtraRow.Slot(icon, Component.literal("cooling"), 0.5F, false, () -> {}), false) == null
				&& SkillBarFrames.extraRim(new SkillBarExtraRow.Slot(icon, Component.literal("refused"), 0, false, () -> {}), false) == SkillSprite.UNUSABLE,
				"any other has the rim of the bar's own slots");
	}

	/** The compact bar's arrows: 2 px off the row on both sides, inside the room they take, level with the slots. */
	private static void verifyArrows() {
		int arrow = SkillSprite.ARROW_LEFT.width;
		require(arrow == SkillSprite.ARROW_RIGHT.width, "both arrows are as wide");
		for (int slotsX : new int[] { 19, 30 }) {
			for (int n = 1; n <= 5; n++) {
				int left = SkillSprite.arrowX(slotsX, n, true);
				int right = SkillSprite.arrowX(slotsX, n, false);
				require(slotsX - (left + arrow) == 2 && right - (slotsX + SkillSprite.rowWidth(n)) == 2, "2 px off the row: " + left + ", " + right);
				require(left - (slotsX - CompactStandHotbarWindow.STEEL_MARKER_WIDTH) == 2
						&& right + arrow == slotsX + n * PowerHudControlsElement.SLOT_WIDTH + CompactStandHotbarWindow.STEEL_MARKER_WIDTH,
						"the arrows stay in the room the bar keeps for them, off the key");
			}
		}
		require(SkillSprite.ARROW_Y * 2 + SkillSprite.ARROW_LEFT.height == SkillSprite.SLOT_SIZE - 1, "level with the slots");
	}

	/** The classic bar keeps ROTP's room and the line under it; the R775 one the room of its arrows and no line under it. */
	private static void verifyLayoutByLook() {
		require(CompactStandHotbarWindow.markerWidth(true) == CompactStandHotbarWindow.MARKER_WIDTH
				&& CompactStandHotbarWindow.markerWidth(false) == CompactStandHotbarWindow.STEEL_MARKER_WIDTH, "each look's arrow room");
		PowerHudControlsElement.HotbarUILine line = new PowerHudControlsElement.HotbarUILine();
		line.keybindWidth = 10;
		require(line.slotsX() == 10, "no arrow, the slots start after the key");
		line.hiddenBefore = true;
		require(line.slotsX() == 10 + CompactStandHotbarWindow.MARKER_WIDTH, "the classic bar's slots start after ROTP's arrow");
		line.markerWidth = CompactStandHotbarWindow.markerWidth(false);
		require(line.slotsX() == 19, "the R775 bar's slots start after its arrow sprite");
		require(!line.hasTextLine(), "a bar with no switch key keeps no line under it");
		line.switchHint = Component.literal("hint");
		require(line.hasTextLine(), "the classic bar keeps the line of its switch hint");
		line.isSelectingAbility = true;
		line.textOverSlots = true;
		require(!line.hasTextLine(), "the R775 bar has its number keys over its slots: no line is kept under it");
		PowerHudControlsElement.ExtraRowUI row = new PowerHudControlsElement.ExtraRowUI();
		require(row.showsTitle(), "an add-on's row shows its title");
		row.selecting = true;
		require(!row.showsTitle(), "in the classic look its number keys take the title's place");
		row.textOverSlots = true;
		require(!row.showsTitle(), "in the R775 look they stand over the row");
		row.selecting = false;
		require(!row.showsTitle(), "which has no title: the player sees what he has become");
	}

	/** The warnings stand beside the key rows as far as the rows' height holds them, clear of the crosshair; the rest under. */
	private static void verifyWarnings() {
		int right = 4 + 17 + 2 * PowerHudControlsElement.SLOT_WIDTH + 2;
		require(SkillBarWarnings.x(right) == 67 && SkillBarWarnings.textRoom(right, 640) == 156
				&& SkillBarWarnings.textRoom(right, 960) == 156, "up to the end of the bars' column: " + SkillBarWarnings.textRoom(right, 640));
		require(SkillBarWarnings.textRoom(right, 480) == 135, "short of the crosshair: " + SkillBarWarnings.textRoom(right, 480));
		require(SkillBarWarnings.textRoom(right, 390) == 90 && SkillBarWarnings.textRoom(right, 388) == 0, "too little room is none");
		require(SkillBarWarnings.textRoomUnder(4, 640, false) == 219 && 4 + 18 + 219 == right + 4 + 18 + SkillBarWarnings.textRoom(right, 640),
				"under the bar they end where those beside the key rows do: " + SkillBarWarnings.textRoomUnder(4, 640, false));
		require(SkillBarWarnings.textRoomUnder(4, 480, false) == 198 && SkillBarWarnings.textRoomUnder(4, 200, false) == 90,
				"there too short of the crosshair, never under the least room: " + SkillBarWarnings.textRoomUnder(4, 480, false));
		require(SkillBarWarnings.textRoomUnder(4, 640, true) == 618 && SkillBarWarnings.textRoomUnder(4, 480, true) == 458,
				"in the classic look to the screen's end: " + SkillBarWarnings.textRoomUnder(4, 640, true));
		require(SkillBarWarnings.height(1, 9) == 16 && SkillBarWarnings.height(2, 9) == 17 && SkillBarWarnings.height(5, 9) == 44,
				"as high as the icon, or as the lines");
		require(SkillBarWarnings.beside(new int[] {44}, 44) == 1 && SkillBarWarnings.beside(new int[] {45}, 44) == 0
				&& SkillBarWarnings.beside(new int[] {26, 16, 16}, 44) == 2 && SkillBarWarnings.beside(new int[] {45, 16}, 44) == 0
				&& SkillBarWarnings.beside(new int[0], 44) == 0, "the first ones that fit the rows' height");
		require(SkillBarWarnings.top(16, 16, 44) == 3 && SkillBarWarnings.top(16, 42, 44) == 2 && SkillBarWarnings.top(26, 26, 44) == 0,
				"level with the first row, higher where they need the room");
		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("introom=UiLook.classic()||this.binds.isEmpty()?0:SkillBarWarnings.textRoom(rowsRight,screenWidth);")
				&& hud.contains("introomUnder=SkillBarWarnings.textRoomUnder(getX(),screenWidth,UiLook.classic());"
						+ "inty=getY()+controlsHeight+4;for(Componentwarning:warningLines.subList(beside,warningLines.size())){"
						+ "List<FormattedCharSequence>lines=CjkText.split(font,warning,roomUnder);"
						+ "intheight=SkillBarWarnings.height(lines.size(),font.lineHeight);"
						+ "addWarning(font,getX(),y,height,lines);y+=height;}"),
				"the classic look's warnings stay under the bar; all there are wrapped, the next one under the last line");
	}

	private static void verifyBarDrawsBothLooks() {
		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("if(hotbar.switchAbilityKey!=null&&UiLook.classic()){"
				+ "ClientKeyboundKey=hotbar.switchAbilityKey.getKey();if(boundKey!=null){"
				+ "ClientModSettings.Settingssettings=ClientModSettings.getSettingsReadOnly();"
				+ "hotbarUI.switchHint=Component.translatable(HotbarSelectionRules.switchHintKey(")
				&& count(hud, "Component.translatable(HotbarSelectionRules.switchHintKey(") == 1,
				"the switch hint is written only in the classic look: the R775 bar shows no instruction line");
		require(hud.contains("hotbarUI.markerWidth=CompactStandHotbarWindow.markerWidth(UiLook.classic());")
				&& hud.contains("+(hotbarUI.hiddenAfter?hotbarUI.markerWidth:4);")
				&& hud.contains("if(hotbar.hasTextLine()){y+=font.lineHeight+2;}") && hud.contains("(line.hasTextLine()?lineHeight+2:0)")
				&& count(hud, "textOverSlots=!UiLook.classic();") == 2 && count(hud, "?NUMBERS_RISE:0;") == 1
				&& hud.contains("newScreenRectangle(getX(),getY()+row.y-NUMBERS_RISE,rowWidth,NUMBERS_RISE+SLOT_HEIGHT+2)")
				&& hud.contains("y+=lineGap(UiLook.classic());hotbar.y=y;") && hud.contains("inty=controlsHeight+lineGap(UiLook.classic());row.y=y;")
				&& PowerHudControlsElement.lineGap(true) == 8 && PowerHudControlsElement.lineGap(false) == 10
				&& hud.contains("controlsHeight=y+SLOT_HEIGHT+2+(row.textOverSlots?0:font.lineHeight+2);"),
				"the bar is laid out by its look");
		require(hud.contains("y+=hotbar.textOverSlots?-NUMBERS_RISE:SLOT_HEIGHT+4;if(hotbar.isSelectingAbility){")
				&& hud.contains("row.textOverSlots?y-NUMBERS_RISE:underY,textColor);"),
				"the number keys stand in the gap over the slots, or on the line under them, by the look");
		String controls = body(hud, "publicvoidrenderControls(");
		require(controls.contains("booleansteel=!UiLook.classic();")
				&& controls.contains("if(!steel){renderClassicBindRow(guiGraphics,bind,x,y,mc,alpha);}else{"
						+ "renderSteelBindRow(guiGraphics,bind,x,y,mc,partialTick,alpha,controlsEnabled);x=x0;y=y0;continue;}")
				&& controls.contains("if(!steel){renderClassicHotbarRow(guiGraphics,hotbar,x,y,mc,alpha);}else{"
						+ "renderSteelHotbarRow(guiGraphics,hotbar,x,y,mc,partialTick,alpha,controlsEnabled);}")
				&& controls.contains("if(!steel){for(HotbarSlotUIslot:hotbar.slots){") && !controls.contains("SkillBarArt"),
				"the official port's rows in the classic look, the new rows in the R775 one");
		String bindRow = body(hud, "privatestaticvoidrenderSteelBindRow(");
		String hotbarRow = body(hud, "privatestaticvoidrenderSteelHotbarRow(");
		String extraRow = body(hud, "privatestaticvoidrenderSteelExtraRow(");
		require(inOrder(bindRow, "SkillBarArt.row(", "renderSteelRim(", "renderSteelIcon(", "renderOpenerEdge(", "renderTemporalHoldBorder(")
				&& inOrder(hotbarRow, "SkillBarArt.row(", "renderSteelRim(", "renderSteelIcon(", "renderChosen(",
						"renderOpenerEdge(", "renderTemporalHoldBorder(", "SkillBarArt.padlock(")
				&& inOrder(hotbarRow, "SkillBarArt.row(", "slot.rim()", "renderSteelExtraIcon(", "renderChosen(", "renderExtraTimeLeft(")
				&& inOrder(extraRow, "SkillBarArt.row(", "SkillBarFrames.extraRim(", "renderSteelExtraIcon(", "renderChosen(", "renderExtraTimeLeft(")
				&& body(hud, "privatestaticvoidrenderSteelExtraIcon(").contains("CoolingIcon.draw(guiGraphics,iconX,iconY,slot.cooldown(),"),
				"the row, the rims, the icons, the chosen frame over every neighbour, over it what the lower edge says and the padlock");
		require(body(hud, "privatestaticvoidrenderChosen(").contains("SkillBarArt.chosen(guiGraphics.pose(),x,y,rim==SkillSprite.PRESSED,"),
				"the chosen slot's gold frame is sunk while its key is down");
		String icon = body(hud, "privatestaticvoidrenderSteelIcon(");
		require(inOrder(icon, "CoolingIcon.draw(", "if(showsReturnArrow(abilityUi.temporal)){SkillBarArt.returnOutline(guiGraphics.pose(),iconX,iconY,tint);}"),
				"a ready Temporary Cancel's white arrow has its ink");
		require(bindRow.contains("(ability,false,selectionTint(ability,AbilitySelectionSurface.DIRECT_BIND_ACTIVE,alpha).isPresent(),mc)")
				&& hotbarRow.contains("steelRim(ability,isLocked(slot),chosen&&hotbarSelectionTint(ability,alpha).isPresent(),mc)"),
				"what an add-on's policy marks is on: a key's slot, a bar's chosen one");
		require(!bindRow.contains(".fill(") && !hotbarRow.contains(".fill(") && !extraRow.contains(".fill(")
				&& icon.contains("CoolingIcon.draw(guiGraphics,iconX,iconY,cooldownRatio(ability,power,partialTick),") && !icon.contains("fill("),
				"nothing is laid over a slot's inside: the icon itself shows its cooldown");
		require(!extraRow.contains("openerEdge") && !body(hud, "privatestaticvoidrenderOpenerEdge(").contains("cooldownRatio"),
				"no line says once more what a cooling icon shows");
		require(body(hud, "publicvoidrenderPreview(").contains(
				"SkillBarArt.row(guiGraphics.pose(),x+17,y,4,SkillFrames.Material.STONE,BlitFloat.NO_TINT);"), "the layout screen's preview row");
		require(body(hud, "privatevoidrenderExtraRow(").contains("if(!UiLook.classic()){renderSteelExtraRow("), "an add-on's row by the look");
		require(!body(hud, "privatestaticbooleanslotHeldReadyToFire(").contains("fill("),
				"a held-ready slot comes from the green sheet in the classic look, the R775 one turns its rim green");
		require(hud.contains("publicstaticvoidrenderCooldownFill(GuiGraphicsguiGraphics,floatx,floaty,floatratio){if(!UiLook.classic()){"
						+ "introws=CoolingIcon.rows(ratio);if(rows>0){ClassicHotbar.fillRect(guiGraphics,x+SkillSprite.ICON_OFFSET,"
						+ "y+SkillSprite.ICON_OFFSET,SkillSprite.ICON_SIZE,rows,WAITING_ROWS_VEIL);}return;}"
						+ "renderClassicCooldownFill(guiGraphics,x,y,ratio);}")
				&& body(hud, "publicstaticvoidrenderCoolingIcon(").contains("if(!UiLook.classic()){CoolingIcon.draw(guiGraphics,iconX,iconY,ratio,icon);return;}icon.run();"
						+ "renderClassicCooldownFill(guiGraphics,iconX-SkillSprite.ICON_OFFSET,iconY-SkillSprite.ICON_OFFSET,ratio);")
				&& body(hud, "publicstaticvoidrenderClassicCooldownFill(").contains("ClassicHotbar.drawCooldown(guiGraphics,x,y,ratio);"),
				"a cooldown an icon draws of its own: the rows that wait dark in the R775 look, the official white fill in the classic one");
		String markers = body(hud, "privatestaticvoidrenderOverflowMarkers(");
		require(markers.contains("if(!UiLook.classic()){") && count(markers, "SkillBarArt.arrow(guiGraphics.pose(),slotsX,y,") == 2
				&& markers.contains("fillMarker(guiGraphics,slotsX-CompactStandHotbarWindow.MARKER_WIDTH,markerY,true,colour);"),
				"the compact bar's arrows by the look");
		require(compact(source("client/ui/AbilitySelectionWheel.java")).contains(
						"PowerHudControlsElement.renderClassicCooldownFill(guiGraphics,iconX-3,iconY-3,slot.cooldown());"),
				"a Stand skin's own wheel keeps ROTP's cooldown fill on its row");
	}

	private static AbilityConditionCheck check(Ability ability, ConditionCheck condition) {
		try {
			Constructor<AbilityConditionCheck> constructor = AbilityConditionCheck.class.getDeclaredConstructor(Ability.class);
			constructor.setAccessible(true);
			AbilityConditionCheck check = constructor.newInstance(ability);
			check.conditionCheck = condition;
			return check;
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("SkillBarFramesSmokeTest: " + e, e);
		}
	}

	/** Whether the parts stand in the text, each after the one before it. */
	private static boolean inOrder(String text, String... parts) {
		int at = -1;
		for (String part : parts) {
			at = text.indexOf(part, at + 1);
			if (at < 0) {
				return false;
			}
		}
		return true;
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			n++;
		}
		return n;
	}

	/** The compacted text from {@code start} to the brace that closes the block it opens. */
	private static String body(String compact, String start) {
		int at = compact.indexOf(start);
		require(at >= 0, "found " + start);
		int open = compact.indexOf('{', at);
		int depth = 0;
		for (int i = open; i < compact.length(); i++) {
			char c = compact.charAt(i);
			if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return compact.substring(at, i + 1);
			}
		}
		throw new IllegalStateException("SkillBarFramesSmokeTest: no end to " + start);
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("SkillBarFramesSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("SkillBarFramesSmokeTest: " + message);
		}
		checks++;
	}
}
