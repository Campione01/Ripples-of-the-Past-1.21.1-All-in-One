package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

/**
 * The controls editor's and the Stand skills list's slots in their two looks (owner 12-15). The R775 look, the default:
 * the even paper slots of the frames atlas (PaperSlotRules), the chosen and drop rings drawn again over the icon, the
 * struck hidden slot, the padlock on hotbars turned off and on skills out of reach, the dark cooldown veil, no
 * instruction lines (the hotbars move up to the sidebar's first icon; the mouse buttons show in a slot's tooltip after
 * 1.5 s). The classic look: ROTP's slot texture, outlines, fills and lines. Both: the helper text core.tsv deletes is
 * gone. Checks the rules, the atlas, each look's layout and that the screens draw each look. Run by WheelFramesSmokeTest.
 */
public final class PaperSlotsSmokeTest {
	private static final String FRAMES = "src/main/resources/assets/jojo_ripples/" + SlotFrameAtlas.TEXTURE;
	private static final String CONTROLS = "client/ui/screen_jojomenu/ControlSchemeScreen.java";
	private static final String SKILLS = "powersystem/standpower/client_screens/StandSkillsScreen.java";
	private static int checks;

	private PaperSlotsSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Paper slots smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		try {
			verifyRules();
			verifyAtlas();
			verifyControlsLayoutByLook();
			verifyControlsDrawBothLooks();
			verifySkillsDrawBothLooks();
			verifyDeletedText();
		}
		catch (IOException e) {
			throw new IllegalStateException("PaperSlotsSmokeTest: " + e, e);
		}
	}

	private static void verifyRules() {
		require(PaperSlotRules.hotbarSlot(true, false) == SlotFrameAtlas.Paper.NORMAL
				&& PaperSlotRules.hotbarSlot(true, true) == SlotFrameAtlas.Paper.HIDDEN
				&& PaperSlotRules.hotbarSlot(false, false) == SlotFrameAtlas.Paper.LOCKED
				&& PaperSlotRules.hotbarSlot(false, true) == SlotFrameAtlas.Paper.LOCKED,
				"a hotbar slot: locked while the hotbars are off, else hidden or at rest");
		require(PaperSlotRules.hotbarIconTint(true, false) == PaperSlotRules.NO_TINT
				&& PaperSlotRules.hotbarIconTint(true, true) == PaperSlotRules.HIDDEN_ICON_TINT
				&& PaperSlotRules.hotbarIconTint(false, true) == PaperSlotRules.LOCKED_ICON_TINT
				&& PaperSlotRules.LOCKED_ICON_TINT == 0x40404040,
				"its icon: whole, faded when hidden, 1.16's dimming when the hotbars are off");
		require(PaperSlotRules.skillSlot(true, true) == SlotFrameAtlas.Paper.CHOSEN
				&& PaperSlotRules.skillSlot(false, true) == SlotFrameAtlas.Paper.LOCKED
				&& PaperSlotRules.skillSlot(false, false) == SlotFrameAtlas.Paper.NORMAL,
				"a skill's row: the chosen one first, then one out of reach");
		require(PaperSlotRules.passiveSlot(true, false, true) == SlotFrameAtlas.Paper.CHOSEN
				&& PaperSlotRules.passiveSlot(false, false, true) == SlotFrameAtlas.Paper.LOCKED
				&& PaperSlotRules.passiveSlot(false, true, true) == SlotFrameAtlas.Paper.COOLDOWN
				&& PaperSlotRules.passiveSlot(false, true, false) == SlotFrameAtlas.Paper.NORMAL,
				"a passive's row: chosen, locked, cooling down, ready");
		require(PaperSlotRules.rowText(true) == 18 && PaperSlotRules.rowText(false) == 20,
				"a row's text: 1.16's place in the classic look, 2 px further in the R775 one");
		// the slot is drawn at the icon - 1 and is 18 wide: its ink ends at the icon + 17
		require(PaperSlotRules.rowText(false) - (SlotFrameAtlas.PAPER_CELL - 1) >= 3,
				"the R775 row's text keeps 3 px off the slot's ink");
		SlotFrameAtlas.Sprite padlock = SlotFrameAtlas.Sprite.PADLOCK_PAPER;
		require(PaperSlotRules.padlockX() + padlock.width == SlotFrameAtlas.PAPER_CELL
				&& PaperSlotRules.padlockY() + padlock.height == SlotFrameAtlas.PAPER_CELL && PaperSlotRules.padlockX() > 8,
				"the padlock sits in the slot's bottom-right corner, clear of the icon's middle");
	}

	/** Each ring drawn again over an icon is its slot's own ink and ring; the hidden slot's strike crosses the icon. */
	private static void verifyAtlas() throws IOException {
		BufferedImage atlas = ImageIO.read(Path.of(System.getProperty("user.dir")).resolve(FRAMES).toFile());
		SlotFrameAtlas.Paper[] rings = { SlotFrameAtlas.Paper.CHOSEN, SlotFrameAtlas.Paper.DROP, SlotFrameAtlas.Paper.EDITED };
		SlotFrameAtlas.PaperOverlay[] overlays = { SlotFrameAtlas.PaperOverlay.CHOSEN, SlotFrameAtlas.PaperOverlay.DROP,
			SlotFrameAtlas.PaperOverlay.EDITED };
		for (int k = 0; k < rings.length; k++) {
			SlotFrameAtlas.Paper paper = rings[k];
			SlotFrameAtlas.PaperOverlay overlay = overlays[k];
			for (int y = 0; y < SlotFrameAtlas.PAPER_CELL; y++) {
				for (int x = 0; x < SlotFrameAtlas.PAPER_CELL; x++) {
					int depth = Math.min(Math.min(x, SlotFrameAtlas.PAPER_CELL - 1 - x), Math.min(y, SlotFrameAtlas.PAPER_CELL - 1 - y));
					int over = atlas.getRGB(overlay.u() + x, overlay.v() + y);
					if (depth <= 1) {
						require(over == atlas.getRGB(paper.u() + x, paper.v() + y), overlay + " is " + paper + "'s ink and ring at " + x + "," + y);
					}
					else {
						require(over >>> 24 == 0, overlay + " leaves the icon clear at " + x + "," + y);
					}
				}
			}
		}
		int normalRing = atlas.getRGB(SlotFrameAtlas.Paper.NORMAL.u() + 9, SlotFrameAtlas.Paper.NORMAL.v() + 1);
		for (SlotFrameAtlas.Paper paper : rings) {
			require(atlas.getRGB(paper.u() + 9, paper.v() + 1) != normalRing, paper + " rings in its own colour");
		}
		SlotFrameAtlas.PaperOverlay strike = SlotFrameAtlas.PaperOverlay.STRIKE;
		require(atlas.getRGB(strike.u() + 1, strike.v() + 1) >>> 24 == 0 && atlas.getRGB(strike.u() + 8, strike.v() + 8) >>> 24 == 255,
				"the strike runs over the icon, not the slot's edge");
		SlotFrameAtlas.Sprite padlock = SlotFrameAtlas.Sprite.PADLOCK_PAPER;
		for (int y = 0; y < padlock.height; y++) {
			for (int x = 0; x < padlock.width; x++) {
				require(atlas.getRGB(padlock.u + x, padlock.v + y) == atlas.getRGB(padlock.u + padlock.width - 1 - x, padlock.v + y),
						"the paper padlock is even left and right");
			}
		}
	}

	/** The classic editor keeps its two lines over the hotbars; the R775 one starts the hotbars level with the sidebar. */
	private static void verifyControlsLayoutByLook() {
		String screen = source(CONTROLS);
		int classic = constant(screen, "HOTBARS_Y");
		int steel = constant(screen, "STEEL_HOTBARS_Y");
		int sidebarIconTop = constant(screen, "SLOTS_Y_OFFSET") + constant(screen, "POWER_NAME_HEIGHT") - constant(screen, "SLOT_HEIGHT");
		require(classic == 26, "the classic hotbars stay under the two lines, at 26: " + classic);
		require(steel == sidebarIconTop && steel < classic, "the R775 hotbars start level with the sidebar's first power icon: " + steel);
		String compact = compact(screen);
		require(body(compact, "protectedvoidlayoutEditor(").contains("inty=UiLook.classic()?HOTBARS_Y:STEEL_HOTBARS_Y;"),
				"the editor is laid out by the look");
	}

	private static void verifyControlsDrawBothLooks() {
		String screen = compact(source(CONTROLS));
		String render = body(screen, "publicvoidrender(GuiGraphicsguiGraphics,");
		require(render.contains("booleansteel=!UiLook.classic();"), "the editor draws the chosen look");
		require(render.contains("booleaninstructionLines=UiLook.classic();if(instructionLines){guiGraphics.drawString(font,"
						+ "Component.translatable(\"jojo.screen.edit_hud_layout.hint.lmb\")")
				&& count(render, "\"jojo.screen.edit_hud_layout.hint.lmb\"") == 2,
				"the mouse button lines are the classic look's; the R775 look has no instruction line");
		require(render.contains("booleancue=slotCue.step(steel&&hoveredSlot!=null?hoveredPos:null,Util.getMillis());")
				&& render.contains("if(cue){lines.add(Component.translatable(\"jojo.screen.edit_hud_layout.hint.lmb\")")
				&& count(screen, "slotCue.cancel();") == 2,
				"in the R775 look a slot's mouse buttons show in its tooltip once the pointer has rested 1.5 s on it");
		require(render.indexOf("if(powerClassLine.powerClass==editedPowerClass&&steel){SlotFrames.renderPaper(guiGraphics.pose(),"
						+ "powerIconX-1,powerIconY-1,SlotFrameAtlas.Paper.EDITED);}") >= 0
				&& render.indexOf("SlotFrameAtlas.Paper.EDITED") < render.indexOf("PowerHud.renderClientStandIcon(")
				&& render.contains("if(powerClassLine.powerClass==editedPowerClass&&!steel){guiGraphics.renderOutline(powerIconX-1,"
						+ "powerIconY-1,18,18,0xFF404040);}") && !render.contains("PaperOverlay.EDITED"),
				"the edited power's slot lies behind its icon, which stays whole; the classic look keeps its outline");
		require(render.contains("if(chosen&&steel){SlotFrames.renderPaperOverlay(pose,abilityX,abilityY,SlotFrameAtlas.PaperOverlay.CHOSEN);}"
						+ "elseif(chosen){guiGraphics.renderOutline(abilityX,abilityY,SLOT_WIDTH,SLOT_HEIGHT,0xFFD0A000);}"),
				"the chosen ability's ring by the look");
		require(render.contains("if(dropTarget&&steel){SlotFrames.renderPaperOverlay(pose,x+pos.x,y+pos.y,SlotFrameAtlas.PaperOverlay.DROP);}"
						+ "elseif(dropTarget){guiGraphics.renderOutline(x+pos.x,y+pos.y,SLOT_WIDTH,SLOT_HEIGHT,0xFF00A000);}"),
				"the drop target's ring by the look");
		require(count(screen, "abilitySlot.render(") == 4 && count(screen, "SlotFrameAtlas.Paper.NORMAL);") == 3,
				"ROTP's slot in the classic look, the R775 paper slot in the other, in the sidebar, the dragged slot and the key list");
		String classicSlot = body(screen, "protectedvoidrenderHotbarSlot(");
		require(classicSlot.contains("if(!UiLook.classic()){renderSteelHotbarSlot(guiGraphics,slot,slotX,slotY,abilityIconSprites,standSkin);return;}")
						&& classicSlot.contains("0xA0505050") && classicSlot.contains("0xFFB02020"),
				"a hotbar slot by the look: the classic one keeps its grey and red fills");
		String steelSlot = body(screen, "protectedvoidrenderSteelHotbarSlot(");
		require(steelSlot.contains("PaperSlotRules.hotbarSlot(scheme.hotbarsEnabled,slot.hidden)")
						&& steelSlot.contains("PaperSlotRules.hotbarIconTint(scheme.hotbarsEnabled,slot.hidden)")
						&& steelSlot.contains("if(slot.hidden){SlotFrames.renderPaperOverlay(pose,slotX,slotY,SlotFrameAtlas.PaperOverlay.STRIKE);}")
						&& steelSlot.contains("if(!scheme.hotbarsEnabled){SlotFrames.renderPaperPadlock(pose,slotX,slotY);}"),
				"the R775 hotbar slot: struck when hidden, padlocked while the hotbars are off");
	}

	private static void verifySkillsDrawBothLooks() {
		String screen = compact(source(SKILLS));
		String render = body(screen, "publicvoidrender(GuiGraphicsguiGraphics,");
		require(render.contains("booleansteel=!UiLook.classic();inttextX=spriteX+PaperSlotRules.rowText(!steel);")
				&& render.contains("if(steel){SlotFrames.renderPaper(guiGraphics.pose(),spriteX-1,spriteY-1,"
						+ "PaperSlotRules.skillSlot(chosen,!unlockedOrOnlyMissingStandExp));}")
				&& render.contains("if(steel){renderPaperMarks(guiGraphics,spriteX-1,spriteY-1,chosen,!unlockedOrOnlyMissingStandExp);}")
				&& render.contains("spriteY+17,skill.implemented.rowTint)"),
				"a skill's row by the look, its status tint kept");
		String passives = body(screen, "privatefloatrenderPassives(");
		require(passives.contains("PaperSlotRules.passiveSlot(chosen,unlocked,ratio>0)")
				&& passives.contains("if(ratio>0&&steel){SlotFrames.renderCooldownVeil(guiGraphics,spriteX,spriteY,ratio);")
				&& passives.contains("elseif(ratio>0){intfillTop=spriteY+Math.round(16*(1-ratio));"
						+ "guiGraphics.fill(spriteX,fillTop,spriteX+16,spriteY+16,COOLDOWN_OVERLAY_COLOR);"),
				"a passive's cooldown: the dark veil in the R775 look, ROTP's white wash in the classic one");
		require(!screen.contains("spriteX+18") && count(screen, "textX,spriteY+4,") == 5,
				"every row's text starts where its look puts it");
		String marks = body(screen, "privatevoidrenderPaperMarks(");
		require(marks.contains("SlotFrameAtlas.PaperOverlay.CHOSEN") && marks.contains("SlotFrames.renderPaperPadlock("),
				"the chosen ring over the icon, the padlock on a row out of reach");
	}

	/** core.tsv's "delete" rows of the two screens are no longer drawn, in either look: their keys go. */
	private static void verifyDeletedText() {
		String controls = source(CONTROLS);
		for (String key : new String[] { "edit_hud_layout.remove", "edit_hud_layout.hotbars_on", "edit_hud_layout.hotbars_off",
				"edit_hud_layout.mc_controls", "edit_hud_layout.no_power", "edit_hud_layout.hint.keybinds", "edit_hud_layout.hint.hotbars" }) {
			require(!controls.contains(key), "the controls editor no longer draws " + key);
		}
		String skills = source(SKILLS);
		require(!skills.contains("jojo_ripples.stand_exp.desc") && !skills.contains("\"jojo_ripples.stand_skills.passive\"")
				&& compact(skills).contains("MutableComponentstate=Component.empty();"),
				"the Stand skills page no longer draws the Stand EXP blurb or the passive's no-key line");
		String compactSkills = compact(skills);
		require(compactSkills.contains("privatefinalHoverTiphoverTip=HoverTip.onPaper();")
				&& body(compactSkills, "publicvoidrender(GuiGraphicsguiGraphics,").endsWith("hoverTip.offer(trainSkillButton,mouseX,mouseY,"
						+ "()->List.of(Component.translatable(\"jojo_ripples.stand_skills.train.creative_only\")));"
						+ "hoverTip.render(guiGraphics,font,mouseX,mouseY);}")
				&& !compactSkills.contains("trainSkillButton.setTooltip(")
				&& count(compactSkills, "hoverTip.cancel();") == 3,
				"the train button's Creative-only limit is a hover box after 1.5 s, gone on a click, a scroll or a drag");
	}

	private static int constant(String source, String name) {
		Matcher matcher = Pattern.compile("\\b" + name + "\\s*=\\s*(\\d+);").matcher(source);
		require(matcher.find(), "found " + name);
		return Integer.parseInt(matcher.group(1));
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
		throw new IllegalStateException("PaperSlotsSmokeTest: no end to " + start);
	}

	/** The source without its line comments and white space. */
	private static String compact(String text) {
		return text.replaceAll("//[^\n]*", "").replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("PaperSlotsSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("PaperSlotsSmokeTest: " + message);
		}
		checks++;
	}
}
