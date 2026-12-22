package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import rotp.core.api.client.hud.SkillFramesSmokeTest;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;

import net.minecraft.resources.ResourceLocation;

/**
 * The HUD's skill bar in its two looks (owner 12-15). The R775 look, the default: the connected row with a quiet divider
 * between its slots (12-20), a slot frame over a slot by what it does (SkillBarFrames), the picked slot's ring, the stepped
 * pick pulse on its outline, the lit held-ready ring, the dark cooldown veil, the arrows of the compact bar, no instruction
 * line. The classic look: the official port's hotbar pieces (ClassicHotbarSmokeTest), the gold recalled fill and the
 * switch hint. Checks the rules, the layout of each look and that the bar draws each look. Run by WheelFramesSmokeTest.
 */
public final class SkillBarFramesSmokeTest {
	private static final String FRAMES = "src/main/resources/assets/jojo_ripples/" + SlotFrameAtlas.TEXTURE;
	private static int checks;

	private SkillBarFramesSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Skill bar frames smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		try {
			verifySlotFrames();
			verifyPickFrames();
			verifyPulses();
			verifyUsable();
			verifyAtlas();
			verifyArrows();
			verifyLayoutByLook();
			verifyBarDrawsBothLooks();
			verifyWarnings();
			ClassicHotbarSmokeTest.run();
			SkillFramesSmokeTest.run();
		}
		catch (IOException e) {
			throw new IllegalStateException("SkillBarFramesSmokeTest: " + e, e);
		}
	}

	/** A locked slot shows its padlock frame whatever it does; then held, recalled, unusable, cooling, in that order. */
	private static void verifySlotFrames() {
		require(SkillBarFrames.slotFrame(true, true, true, false, true, true) == SlotFrameAtlas.Frame.LOCKED, "a locked slot shows the lock first");
		require(SkillBarFrames.slotFrame(false, true, true, false, true, false) == SlotFrameAtlas.Frame.HELD
				&& SkillBarFrames.slotFrame(false, true, true, false, true, true) == SlotFrameAtlas.Frame.HELD_LIT,
				"a held-ready slot shows its green frame, lit every other beat");
		require(SkillBarFrames.slotFrame(false, false, true, false, true, true) == SlotFrameAtlas.Frame.RECALLED,
				"a skill going on with the Stand recalled shows its amber frame");
		require(SkillBarFrames.slotFrame(false, false, false, false, true, false) == SlotFrameAtlas.Frame.UNUSABLE,
				"a slot that cannot be used shows the muted frame, cooling or not");
		require(SkillBarFrames.slotFrame(false, false, false, true, true, false) == SlotFrameAtlas.Frame.COOLDOWN,
				"a usable slot cooling down shows the cooldown frame");
		require(SkillBarFrames.slotFrame(false, false, false, true, false, false) == SlotFrameAtlas.Frame.NORMAL
				&& SkillBarFrames.slotFrame(false, false, false, true, false, true) == SlotFrameAtlas.Frame.NORMAL,
				"a slot at rest shows the plain frame, the held beat aside");
	}

	private static void verifyPickFrames() {
		require(SkillBarFrames.pickFrame(true, true, false) == SlotFrameAtlas.Frame.PICKED_HELD
				&& SkillBarFrames.pickFrame(true, false, true) == SlotFrameAtlas.Frame.PICKED_HELD_LIT,
				"the picked slot held ready rings green (1.16's green selection), its ring pulsing");
		require(SkillBarFrames.pickFrame(false, true, false) == SlotFrameAtlas.Frame.PICKED_TINT
				&& SkillBarFrames.pickFrame(false, true, true) == SlotFrameAtlas.Frame.PICKED_TINT,
				"an add-on's tint goes on the neutral ring");
		require(SkillBarFrames.pickFrame(false, false, false) == SlotFrameAtlas.Frame.PICKED
				&& SkillBarFrames.pickFrame(false, false, true) == SlotFrameAtlas.Frame.PICKED, "else the gold ring");
	}

	/** The pick pulse: three stepped alphas then off, every half second; the held pins: two beats of 4 ticks. */
	private static void verifyPulses() {
		float[] ticks = { 0F, 2.4F, 2.5F, 4.9F, 5F, 7.4F, 7.5F, 9.99F, 10F, 12.6F, -0.1F };
		int[] alpha = { 0xFF, 0xFF, 0xAA, 0xAA, 0x55, 0x55, 0, 0, 0xFF, 0xAA, 0 };
		for (int i = 0; i < ticks.length; i++) {
			require(SkillBarFrames.pickPulseAlpha(ticks[i]) == alpha[i], "the pick pulse at " + ticks[i] + " ticks is 0x"
					+ Integer.toHexString(SkillBarFrames.pickPulseAlpha(ticks[i])) + ", not 0x" + Integer.toHexString(alpha[i]));
		}
		require(SkillBarFrames.PICK_PULSE_TICKS == 10.0F, "the pick pulse runs 10 ticks");
		require(SkillBarFrames.HELD_PULSE_MILLIS == 200L && !SkillBarFrames.heldLit(0L) && !SkillBarFrames.heldLit(199L)
				&& SkillBarFrames.heldLit(200L) && SkillBarFrames.heldLit(399L) && !SkillBarFrames.heldLit(400L),
				"the held ring changes every 4 ticks");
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
		slot.ability = check(ability, ConditionCheck.NEGATIVE_QUEUED);
		require(PowerHudControlsElement.slotUsable(slot), "a queued press is drawn usable");
		slot.ability = check(ability, ConditionCheck.NEGATIVE_OWN_HELD_PRESSED_AGAIN);
		require(PowerHudControlsElement.slotUsable(slot), "the held key's own slot is drawn usable, as its icon");
		slot.ability = check(ability, ConditionCheck.POSITIVE);
		slot.givenToItem = true;
		require(!PowerHudControlsElement.slotUsable(slot), "a slot whose press goes to a held item is drawn unusable");
	}

	private static void verifyAtlas() throws IOException {
		BufferedImage atlas = ImageIO.read(Path.of(System.getProperty("user.dir")).resolve(FRAMES).toFile());
		SlotFrameAtlas.Frame held = SlotFrameAtlas.Frame.PICKED_HELD;
		SlotFrameAtlas.Frame lit = SlotFrameAtlas.Frame.PICKED_HELD_LIT;
		int heldRim = atlas.getRGB(held.u + 11, held.v + 1);
		int heldPin = atlas.getRGB(held.u + 1, held.v + 2);
		int litPin = atlas.getRGB(lit.u + 1, lit.v + 2);
		int differ = 0;
		for (int y = 0; y < lit.size; y++) {
			for (int x = 0; x < lit.size; x++) {
				int a = atlas.getRGB(held.u + x, held.v + y);
				int b = atlas.getRGB(lit.u + x, lit.v + y);
				if (a != b) {
					differ++;
					require(a == heldRim && b == heldPin || a == heldPin && b == litPin,
							"only the rim and its pins light, a step each, the rim to the pins' green: " + x + "," + y);
				}
			}
		}
		require(differ == 64 + 8 && light(litPin) > light(heldPin), "the lit ring lights its rim and eight corner pins: " + differ);
		require(alpha(atlas, lit.u + 11, lit.v + 11) == 0, "the lit ring is open in the middle");
		require((rgb(atlas, SlotFrameAtlas.Frame.PICKED.u + 11, SlotFrameAtlas.Frame.PICKED.v + 1)) == 0xC49A3B
				&& (heldRim & 0xFFFFFF) == 0x4E9A54, "the picked ring in sunk gold, held ready in muted jade");
		int neutral = rgb(atlas, SlotFrameAtlas.Frame.PICKED_TINT.u + 11, SlotFrameAtlas.Frame.PICKED_TINT.v + 1);
		require((neutral >> 16) == (neutral & 255) && (neutral >> 8 & 255) == (neutral & 255), "the tinted ring is grey to take any tint");
		for (SlotFrameAtlas.Frame frame : new SlotFrameAtlas.Frame[] { SlotFrameAtlas.Frame.NORMAL, SlotFrameAtlas.Frame.COOLDOWN,
				SlotFrameAtlas.Frame.UNUSABLE, SlotFrameAtlas.Frame.LOCKED, SlotFrameAtlas.Frame.HELD, SlotFrameAtlas.Frame.RECALLED }) {
			require(frame.size == PowerHudControlsElement.SLOT_WIDTH && frame.inset() == 2,
					frame + ": a slot's frame fills its 20 px step round the icon at (x + 3, y + 3)");
		}
		require(SlotFrameAtlas.Frame.PICKED.size == 22 && SlotFrameAtlas.Frame.PICKED.inset() == 3,
				"the picked ring is 22 px, a pixel over each neighbour's edge");
		verifyRow(atlas);
		verifyRowDividers(atlas);
	}

	/**
	 * The connected row (12-20): one band of ink, rim and dark well under all the slots, as tall as the picked ring and a
	 * pixel past the frames at each end, pinned in bronze at its two ends only; its middle tile runs on without a seam.
	 */
	private static void verifyRow(BufferedImage atlas) {
		SlotFrameAtlas.Sprite row = SlotFrameAtlas.Sprite.ROW;
		int end = SlotFrameAtlas.ROW_END;
		int tile = row.width - 2 * end;
		require(row.height == SlotFrameAtlas.Frame.PICKED.size && tile % 2 == 0 && SlotFrameAtlas.rowWidth(3) == 62
				&& SlotFrameAtlas.rowWidth(1) == SlotFrameAtlas.Frame.PICKED.size, "the row is a 3-slice as tall as the picked ring");
		int pin = atlas.getRGB(row.u + 1, row.v + 1);
		require(alpha(atlas, row.u, row.v) == 0 && rgb(atlas, row.u + 1, row.v) == 0x120F0C && (pin & 0xFFFFFF) == 0x876E42,
				"the row's ends are cut, inked and pinned");
		for (int y = 0; y < row.height; y++) {
			require(atlas.getRGB(row.u + end, row.v + y) == atlas.getRGB(row.u + row.width - end, row.v + y)
							&& atlas.getRGB(row.u + end - 1, row.v + y) == atlas.getRGB(row.u + row.width - end - 1, row.v + y),
					"the middle tile runs on from the left end, into itself and into the right end, at row " + y);
			for (int x = 0; x < row.width; x++) {
				int here = atlas.getRGB(row.u + x, row.v + y);
				require(here == atlas.getRGB(row.u + row.width - 1 - x, row.v + row.height - 1 - y), "the row is the same turned half round");
				require(x < end || x >= row.width - end || here != pin, "no pin between the slots, at " + x + "," + y);
			}
		}
		for (int slots = 1; slots <= 10; slots++) {
			int at = 0;
			List<int[]> pieces = SlotFrameAtlas.rowPieces(slots);
			for (int i = 0; i < pieces.size(); i++) {
				int[] piece = pieces.get(i);
				boolean first = i == 0;
				boolean last = i == pieces.size() - 1;
				require(piece[0] == at && piece[2] > 0 && piece[2] % 2 == 0
								&& piece[1] == (first ? 0 : last ? row.width - end : end) && piece[2] <= (first || last ? end : tile),
						slots + " slots: the row's pieces follow on, ends at the ends, whole or even cut tiles between");
				at += piece[2];
			}
			require(at == SlotFrameAtlas.rowWidth(slots), slots + " slots: the row spans its slots");
		}
		require(SlotFrameAtlas.rowPieces(0).isEmpty(), "no slots, no row");
	}

	/**
	 * The dividers: where two slots of the row meet, a dark stone line from rail to rail inside the row's ink, with no bronze
	 * in it and a pixel clear of the icons on both sides, under the state frames and the icons.
	 */
	private static void verifyRowDividers(BufferedImage atlas) {
		SlotFrameAtlas.Sprite row = SlotFrameAtlas.Sprite.ROW;
		SlotFrameAtlas.Sprite line = SlotFrameAtlas.Sprite.ROW_DIVIDER;
		int middle = row.u + SlotFrameAtlas.ROW_END;
		require(line.width == 2 && line.height == row.height - 2 && rgb(atlas, middle, row.v) == 0x120F0C
				&& rgb(atlas, middle, row.v + row.height - 1) == 0x120F0C, "the divider spans the row inside its ink");
		for (int y = -1; y <= line.height; y++) {
			for (int x = -1; x <= line.width; x++) {
				int here = atlas.getRGB(line.u + x, line.v + y);
				if (x < 0 || x == line.width || y < 0 || y == line.height) {
					require(here >>> 24 == 0, "nothing beside the divider in the atlas, at " + x + "," + y);
					continue;
				}
				require(here == (y == 0 || y == line.height - 1 ? 0xFF2B2723 : 0xD02B2622),
						"the divider is dark stone, a dot on each rail, at " + x + "," + y + ": " + Integer.toHexString(here));
			}
		}
		for (int slots = 0; slots <= 10; slots++) {
			int[] dividers = SlotFrameAtlas.rowDividers(slots);
			require(dividers.length == Math.max(0, slots - 1), slots + " slots: a divider between each two, none at the ends");
			for (int i = 0; i < dividers.length; i++) {
				int iconEnd = i * PowerHudControlsElement.SLOT_WIDTH + 3 + SlotFrameAtlas.ICON;
				int nextIcon = (i + 1) * PowerHudControlsElement.SLOT_WIDTH + 3;
				require(dividers[i] - iconEnd == 1 && nextIcon - (dividers[i] + line.width) == 1,
						"the divider after slot " + i + " is a pixel clear of both icons: " + dividers[i]);
			}
		}
		String drawn = body(compact(source("client/ui/hud_power/SlotFrames.java")), "publicstaticvoidrenderRow(");
		require(drawn.endsWith("for(intdivider:SlotFrameAtlas.rowDividers(slots)){"
				+ "renderSprite(pose,x+divider,y+1,SlotFrameAtlas.Sprite.ROW_DIVIDER,tint);}}"),
				"the row draws its dividers over its band, in the bar's own alpha");
	}

	/** The compact bar's arrows: 2 px off the frames on both sides, inside the room they take, level with the frames. */
	private static void verifyArrows() {
		int arrow = SlotFrameAtlas.Sprite.ARROW_LEFT.width;
		require(arrow == SlotFrameAtlas.Sprite.ARROW_RIGHT.width && SlotFrameAtlas.Sprite.ARROW_LEFT.height == 7, "the arrows are 5 x 7");
		for (int slotsX : new int[] { 17, 30 }) {
			for (int n = 1; n <= 5; n++) {
				int left = CompactStandHotbarWindow.steelArrowX(slotsX, n, true);
				int right = CompactStandHotbarWindow.steelArrowX(slotsX, n, false);
				int framesLeft = slotsX + 1;
				int framesRight = slotsX + n * PowerHudControlsElement.SLOT_WIDTH + 1;
				require(framesLeft - (left + arrow) == 2 && right - framesRight == 2, "an arrow is 2 px off the frames: " + left + ", " + right);
				require(left >= slotsX - CompactStandHotbarWindow.STEEL_MARKER_WIDTH + 2
						&& right + arrow <= slotsX + n * PowerHudControlsElement.SLOT_WIDTH + CompactStandHotbarWindow.STEEL_MARKER_WIDTH,
						"the arrows stay in the room the bar keeps for them, off the key");
			}
		}
		for (int y : new int[] { 0, 41 }) {
			double arrowMiddle = CompactStandHotbarWindow.steelArrowY(y) + 3.0;
			double frameMiddle = y + 1 + (PowerHudControlsElement.SLOT_HEIGHT - 1) / 2.0;
			require(Math.abs(arrowMiddle - frameMiddle) <= 0.5, "the arrow is level with the frames: " + arrowMiddle + " / " + frameMiddle);
		}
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
		require(line.slotsX() == 18, "the R775 bar's slots start after its arrow sprite");
		require(!line.hasTextLine(), "a bar with no switch key keeps no line under it");
		line.switchHint = net.minecraft.network.chat.Component.literal("hint");
		require(line.hasTextLine(), "the classic bar keeps the line of its switch hint");
		line.isSelectingAbility = true;
		line.textOverSlots = true;
		require(!line.hasTextLine(), "the R775 bar has its number keys and hint over its slots: no line is kept under it");
		PowerHudControlsElement.ExtraRowUI row = new PowerHudControlsElement.ExtraRowUI();
		require(row.showsTitle(), "an add-on's row shows its title");
		row.selecting = true;
		require(!row.showsTitle(), "in the classic look its number keys take the title's place");
		row.textOverSlots = true;
		require(row.showsTitle(), "in the R775 look they stand over the row, the title stays");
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
				&& count(hud, "textOverSlots=!UiLook.classic();") == 2 && count(hud, "?LINE_GAP:0;") == 2,
				"the bar is laid out by its look");
		require(hud.contains("y+=hotbar.textOverSlots?-LINE_GAP:SLOT_HEIGHT+4;if(hotbar.isSelectingAbility){")
				&& hud.contains("row.textOverSlots?y-LINE_GAP:underY,textColor);"),
				"the number keys and the hint stand in the gap over the slots, or on the line under them, by the look");
		String controls = body(hud, "publicvoidrenderControls(");
		require(controls.contains("booleansteel=!UiLook.classic();")
				&& count(controls, "if(!steel){renderClassicBindRow(") + count(controls, "if(!steel){renderClassicHotbarRow(") == 2
				&& controls.contains("renderClassicBindRow(guiGraphics,bind,x,y,mc,alpha);}else{"
						+ "SlotFrames.renderRow(guiGraphics.pose(),x,y,bind.slotCount(),alpha);}")
				&& controls.contains("renderClassicHotbarRow(guiGraphics,hotbar,x,y,mc,alpha);}else{"
						+ "SlotFrames.renderRow(guiGraphics.pose(),x,y,hotbar.slots.size(),alpha);}")
				&& count(controls, "renderSteelSlot(guiGraphics,x,y,") == 2 && !controls.contains("SlotFrameAtlas.Frame.NORMAL"),
				"the official port's rows in the classic look, the connected row in the R775 one");
		require(body(hud, "privatestaticvoidrenderSteelSlot(").contains("if(frame!=SlotFrameAtlas.Frame.NORMAL){"
						+ "SlotFrames.renderFrameAround(guiGraphics.pose(),x+3,y+3,frame,alpha);}")
				&& body(hud, "publicvoidrenderPreview(").contains("SlotFrames.renderRow(guiGraphics.pose(),x+17,y,4,BlitFloat.NO_TINT);"),
				"a slot at rest is the row's own cell; a slot doing something shows its frame over it");
		require(controls.contains("if(picked&&steel){renderSteelPick(") && controls.contains("if(picked&&!steel){booleangreen=classicGreen(")
				&& controls.contains("if(slot==hotbar.selected&&steel){") && controls.contains("elseif(slot==hotbar.selected){intselectionTint=alpha;"),
				"the picked slot's ring by the look");
		require(controls.contains("renderPickPulse(guiGraphics,slotsX+hotbar.slots.indexOf(hotbar.selected)*SLOT_WIDTH,y,")
				&& controls.indexOf("renderPickPulse(") > controls.lastIndexOf("renderSteelSlot(guiGraphics,x,y,"),
				"the pick pulse is drawn after every frame of the bar, so that no frame covers a side of it");
		require(controls.contains("booleanlocked=slot.numberKey<0;")
				&& controls.contains("if(steel&&locked){SlotFrames.renderPadlock(guiGraphics.pose(),x+3,y+3,SlotFrameAtlas.Frame.LOCKED,"),
				"a locked slot shown by the setting gets its padlock");
		String row = body(hud, "privatevoidrenderExtraRow(");
		require(row.contains("if(!steel){ClassicHotbar.drawRow(guiGraphics.pose(),x,y,slots.size(),null,alpha);}"
						+ "else{SlotFrames.renderRow(guiGraphics.pose(),x,y,slots.size(),alpha);}")
				&& row.contains("SkillBarFrames.slotFrame(false,false,false,slot.usable(),slot.cooldown()>0,false)")
				&& row.contains("if(steel&&frame!=SlotFrameAtlas.Frame.NORMAL){")
				&& row.contains("if(i==row.selected&&steel){renderSteelPick(") && row.contains("renderPickPulse(guiGraphics,slotsX+row.selected*SLOT_WIDTH,y,"),
				"an add-on's row by the look");
		require(!body(hud, "privatestaticbooleanslotHeldReadyToFire(").contains("fill(")
				&& body(hud, "privatestaticbooleanrenderRunningWithStandRecalled(").contains(
						"if(UiLook.classic()){guiGraphics.fill(x+1,y+1,x+21,y+21,RUNNING_WITH_STAND_RECALLED_FILL);"),
				"the gold fill is the classic look's, a held-ready slot comes from the green sheet there; the R775 one frames"
						+ " the slot");
		require(hud.contains("publicstaticvoidrenderCooldownFill(GuiGraphicsguiGraphics,floatx,floaty,floatratio){if(!UiLook.classic()){"
						+ "SlotFrames.renderCooldownVeil(guiGraphics,x+3.0F,y+3.0F,ratio);return;}renderClassicCooldownFill(guiGraphics,x,y,ratio);}")
				&& body(hud, "publicstaticvoidrenderClassicCooldownFill(").contains("ClassicHotbar.drawCooldown(guiGraphics,x,y,ratio);"),
				"the cooldown: the dark veil in the R775 look, the official white fill in the classic one");
		String markers = body(hud, "privatestaticvoidrenderOverflowMarkers(");
		require(markers.startsWith("privatestaticvoidrenderOverflowMarkers(") && markers.contains("if(!UiLook.classic()){")
				&& markers.contains("SlotFrameAtlas.Sprite.ARROW_LEFT") && markers.contains("SlotFrameAtlas.Sprite.ARROW_RIGHT")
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

	private static int alpha(BufferedImage im, int x, int y) {
		return im.getRGB(x, y) >>> 24;
	}

	private static int rgb(BufferedImage im, int x, int y) {
		return im.getRGB(x, y) & 0xFFFFFF;
	}

	private static double light(int argb) {
		return 0.299 * (argb >> 16 & 255) + 0.587 * (argb >> 8 & 255) + 0.114 * (argb & 255);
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
