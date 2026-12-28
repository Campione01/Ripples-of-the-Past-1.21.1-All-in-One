package rotp.core.client.ui.hud_power;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

import javax.imageio.ImageIO;

import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;

import net.minecraft.resources.ResourceLocation;

/**
 * The classic look's skill bar is the official 1.21.1 port's (DrawHotbar, renderCooldown and abilityColor at 47ca1ce1):
 * its two sheets as the official ships them, a row cut per slot into pieces that make up the row sprite of the row's
 * length, a green slot and selection from the green sheet for 1.16's held-ready and green-selection cues, the official
 * dim of an unusable icon, and the white cooldown fill rising by fractions of a pixel. Run by SkillBarFramesSmokeTest.
 */
public final class ClassicHotbarSmokeTest {
	private static final String GUI = "src/main/resources/assets/jojo_ripples/textures/gui/";
	/** The official files at 47ca1ce1: name, SHA-256. */
	private static final String[][] OFFICIAL_SHA256 = {
			{"overlay_hotbar.png", "fec4277121aa99075fb5867af4777787bb5f485abf6a438b9759b44231a3ddb4"},
			{"overlay_hotbar_green.png", "153a44e74f15a675f699b619c2ae00f7825677af8f4e2232a4bbc43e017a1ea9"}};
	private static int checks;

	private ClassicHotbarSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Classic hotbar smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		try {
			verifySheets();
			verifySlicing();
			verifyCooldown();
			verifyTints();
			verifyGreen();
			verifyWiring();
		}
		catch (IOException | ReflectiveOperationException | NoSuchAlgorithmException e) {
			throw new IllegalStateException("ClassicHotbarSmokeTest: " + e, e);
		}
	}

	/** Both sheets are the official files, and a green slot or selection has the plain one's shape everywhere. */
	private static void verifySheets() throws IOException, NoSuchAlgorithmException {
		for (String[] file : OFFICIAL_SHA256) {
			byte[] bytes = Files.readAllBytes(Path.of(GUI, file[0]));
			String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
			require(sha.equals(file[1]), file[0] + " is the official file (" + sha + ")");
		}
		BufferedImage plain = ImageIO.read(Path.of(GUI, "overlay_hotbar.png").toFile());
		BufferedImage green = ImageIO.read(Path.of(GUI, "overlay_hotbar_green.png").toFile());
		require(plain.getWidth() == ClassicHotbar.TEX_SIZE && plain.getHeight() == ClassicHotbar.TEX_SIZE
				&& green.getWidth() == ClassicHotbar.TEX_SIZE && green.getHeight() == ClassicHotbar.TEX_SIZE, "both sheets are 512 px");
		int differ = 0;
		for (int y = 0; y < ClassicHotbar.TEX_SIZE; y++) {
			for (int x = 0; x < ClassicHotbar.TEX_SIZE; x++) {
				if (plain.getRGB(x, y) >>> 24 != green.getRGB(x, y) >>> 24) {
					differ++;
				}
			}
		}
		require(differ == 0, "the green sheet has the plain one's alpha everywhere (" + differ + " px differ)");
		require(ClassicHotbar.SHEET.equals(PowerHudControlsElement.HOTBARS_TEX)
				&& ClassicHotbar.GREEN_SHEET.getPath().equals("textures/gui/overlay_hotbar_green.png"), "the sheets' paths");
		require(ClassicHotbar.SELECTION_U == 450 && ClassicHotbar.SELECTION_V == 10 && ClassicHotbar.SELECTION_SIZE == 52
				&& ClassicHotbar.SELECTION_OFFSET == 15, "DrawHotbar.drawHotbarSelection's piece and place");
	}

	/**
	 * DrawHotbar.drawHotbarSlot: the first slot's piece starts 14 px left of it and 14 above, every other one 1 px right of
	 * its slot, the first and the last 15 px wider. The pieces of a row meet, and up to 19 slots make up the row sprite of
	 * its length; a longer row stays inside the longest sprite.
	 */
	private static void verifySlicing() {
		for (int length = 1; length <= 25; length++) {
			int spriteSlots = Math.min(length, PowerHudControlsElement.HOTBARS.length);
			GuiIcon row = PowerHudControlsElement.HOTBARS[spriteSlots - 1];
			int rowU = Math.round(row.minU * ClassicHotbar.TEX_SIZE);
			int rowV = Math.round(row.minV * ClassicHotbar.TEX_SIZE);
			int spriteEnd = rowU + 2 * ClassicHotbar.END + PowerHudControlsElement.SLOT_WIDTH * spriteSlots;
			require(row.width >= spriteEnd - rowU, length + " slots: the sprite holds its slots");
			int screenEnd = 1 - ClassicHotbar.END;
			int uEnd = rowU;
			for (int slot = 0; slot < length; slot++) {
				int[] piece = ClassicHotbar.slotPiece(length, slot);
				int left = slot * PowerHudControlsElement.SLOT_WIDTH + piece[0];
				require(left == screenEnd, length + " slots, slot " + slot + ": the piece meets the one before it");
				require(piece[2] == rowV && piece[1] >= rowU && piece[1] + piece[3] <= spriteEnd,
						length + " slots, slot " + slot + ": the piece is cut from its row's sprite");
				if (length <= PowerHudControlsElement.HOTBARS.length) {
					require(piece[1] == uEnd, length + " slots, slot " + slot + ": the piece goes on where the one before ended");
				}
				screenEnd = left + piece[3];
				uEnd = piece[1] + piece[3];
			}
			require(screenEnd == PowerHudControlsElement.SLOT_WIDTH * length + ClassicHotbar.END + 1,
					length + " slots: the row ends 15 px past its last slot");
			require(length > PowerHudControlsElement.HOTBARS.length || uEnd == spriteEnd, length + " slots: the pieces are the whole sprite");
		}
		require(Arrays.equals(ClassicHotbar.slotPiece(1, 0), new int[] {-14, 390, 50, 50}), "one slot: the official 50 px sprite");
		require(Arrays.equals(ClassicHotbar.slotPiece(4, 2), new int[] {1, 385, 200, 20}), "a middle slot: 20 px, 1 px right of it");
		require(Arrays.equals(ClassicHotbar.slotPiece(4, 3), new int[] {1, 405, 200, 35}), "the last slot: 35 px");
		require(ClassicHotbar.TOP == 14 && ClassicHotbar.HEIGHT == 50, "the row's height and its rise above the slots");
	}

	/** PowerHudControlsElement.renderCooldown: 0x80FFFFFF from the icon's bottom, 16 * ratio tall, in fractions of a pixel. */
	private static void verifyCooldown() {
		require(ClassicHotbar.COOLDOWN_FILL == 0x80FFFFFF, "the official fill colour");
		require(ClassicHotbar.cooldownRect(10, 20, 0) == null && ClassicHotbar.cooldownRect(10, 20, -1) == null
				&& ClassicHotbar.cooldownRect(10, 20, Float.NaN) == null, "no fill without a cooldown");
		require(Arrays.equals(ClassicHotbar.cooldownRect(10, 20, 0.5F), new float[] {13, 31, 16, 8}), "half a cooldown");
		float ratio = 0.3F;
		float[] some = ClassicHotbar.cooldownRect(10, 20, ratio);
		require(some[1] == 23 + 16 * (1 - ratio) && some[3] == 16 * ratio && some[3] != Math.round(some[3]),
				"the fill is not rounded to whole pixels: " + Arrays.toString(some));
		require(Arrays.equals(ClassicHotbar.cooldownRect(10, 20, 2), new float[] {13, 23, 16, 16}), "never past the icon's top");
	}

	/** The official abilityColor dims an unusable icon to 0x606060, opaque; the R775 look a third as bright at 1.16's half alpha. */
	private static void verifyTints() throws ReflectiveOperationException {
		ResourceLocation namespace = ResourceLocation.fromNamespaceAndPath("rotp_test", "power");
		AbilityType<Ability> type = new AbilityType<>(ResourceLocation.fromNamespaceAndPath("rotp_test", "classic"), Ability::new);
		Ability ability = type.createInstance(new AbilityId(null, namespace, "classic"));
		AbilityConditionCheck usable = check(ability, ConditionCheck.POSITIVE);
		AbilityConditionCheck refused = check(ability, ConditionCheck.NEGATIVE);
		AbilityConditionCheck queued = check(ability, ConditionCheck.NEGATIVE_QUEUED);
		int opaque = 0xFFFFFFFF;
		int disabled = 0x40FFFFFF;
		require(PowerHudControlsElement.CLASSIC_UNUSABLE_ICON_TINT == 0xFF606060
				&& PowerHudControlsElement.unusableIconTint(true) == 0xFF606060
				&& PowerHudControlsElement.unusableIconTint(false) == PowerHudControlsElement.UNUSABLE_ICON_TINT, "each look's dim");
		require(PowerHudControlsElement.abilityColor(opaque, refused, true) == 0xFF606060
				&& PowerHudControlsElement.abilityColor(disabled, refused, true) == 0x40606060, "classic: the official dim, at the bar's alpha");
		require(PowerHudControlsElement.abilityColor(opaque, refused, false) == 0x80555555, "R775: 1.16's half alpha, a third as bright");
		require(PowerHudControlsElement.abilityColor(opaque, usable, true) == opaque
				&& PowerHudControlsElement.abilityColor(opaque, queued, true) == PowerHudControlsElement.QUEUED_ICON_TINT,
				"a usable icon stays plain and a queued one keeps its cue in the classic look");
		PowerHudControlsElement.AbilityBindUI givenAway = new PowerHudControlsElement.AbilityBindUI();
		givenAway.ability = usable;
		givenAway.givenToItem = true;
		require(PowerHudControlsElement.slotColor(opaque, givenAway, true) == 0xFF606060
				&& PowerHudControlsElement.slotColor(opaque, givenAway, false) == 0x80555555,
				"a slot the held item takes is dimmed as each look dims an unusable one");
	}

	/** Green in the classic look: held ready to fire, or a selection a policy tints green; the sheet's green is drawn plain. */
	private static void verifyGreen() {
		int opaque = 0xFFFFFFFF;
		int disabled = 0x40FFFFFF;
		require(PowerHudControlsElement.classicGreen(true, opaque, opaque), "a slot held ready to fire is green");
		require(PowerHudControlsElement.classicGreen(false, 0xFF00FF00, opaque)
				&& PowerHudControlsElement.classicGreen(false, 0x4000FF00, disabled), "a green selection tint, at the bar's alpha");
		require(!PowerHudControlsElement.classicGreen(false, opaque, opaque)
				&& !PowerHudControlsElement.classicGreen(false, 0xFFFF0000, opaque)
				&& !PowerHudControlsElement.classicGreen(false, 0xFF00FF00, disabled), "no other tint is green");
	}

	private static void verifyWiring() {
		String hud = compact(source("client/ui/hud_power/PowerHudControlsElement.java"));
		String controls = body(hud, "publicvoidrenderControls(");
		require(count(controls, "if(!steel){renderClassicBindRow(guiGraphics,bind,x,y,mc,alpha);}") == 1
				&& count(controls, "if(!steel){renderClassicHotbarRow(guiGraphics,hotbar,x,y,mc,alpha);}") == 1,
				"the classic rows are cut per slot before their icons");
		require(controls.contains("booleangreen=classicGreen(heldReadyToFire,frameTint,alpha);"
						+ "ClassicHotbar.drawSelection(guiGraphics.pose(),green,x,y,green?alpha:frameTint);")
				&& controls.contains("booleangreen=classicGreen(heldReadyToFire,selectionTint,alpha);"
						+ "ClassicHotbar.drawSelection(guiGraphics.pose(),green,x,y,yieldedSelectionTint(hotbar,green?alpha:selectionTint));"),
				"a key's and a hotbar's selection from the green sheet when green, drawn plain as the official does");
		require(!hud.contains("HOTBAR_SELECTION") && !hud.contains(".render(guiGraphics.pose(),x-14,y-14,")
				&& !hud.contains("HELD_READY_TO_FIRE_FILL") && !hud.contains("COOLDOWN_OVERLAY_COLOR"),
				"no whole-row sprite, tinted selection, green fill or 1.16 cooldown colour is left");
		require(!body(hud, "privatestaticbooleanslotHeldReadyToFire(").contains("fill("), "a held-ready slot is not filled");
		require(body(hud, "privatestaticvoidrenderClassicBindRow(").contains(
						"green[slot++]=classicGreen(slotHeldReadyToFire(ability,mc),bindSelectionTint(ability,alpha),alpha);")
				&& body(hud, "privatestaticvoidrenderClassicHotbarRow(").contains(
						"hotbar.slots.get(slot)==hotbar.selected?hotbarSelectionTint(sprite,alpha).orElse(alpha):alpha"),
				"a slot is green as its selection would be: held ready to fire, or picked under a green tint");
		String row = body(hud, "privatevoidrenderExtraRow(");
		require(row.contains("else{ClassicHotbar.drawRow(guiGraphics.pose(),x,y,slots.size(),null,alpha);for(")
				&& row.contains("ClassicHotbar.drawSelection(guiGraphics.pose(),false,x,y,frameTint);")
				&& row.contains("renderClassicExtraSlot(guiGraphics,x,y,mc,slot,alpha);")
				&& controls.contains("if(slot.extra!=null){renderClassicExtraSlot(guiGraphics,x,y,mc,slot.extra,alpha);}")
				&& body(hud, "privatestaticvoidrenderClassicExtraSlot(").contains("slot.usable()?alpha:ARGB32.multiply(alpha,unusableIconTint())"),
				"an add-on's row in the official pieces, also where it has joined the bar");
		require(body(hud, "publicstaticvoidrenderClassicCooldownFill(").contains("ClassicHotbar.drawCooldown(guiGraphics,x,y,ratio);"),
				"the classic cooldown is the official fill");
		require(body(hud, "publicvoidrenderPreview(").contains(
				"ClassicHotbar.drawRow(guiGraphics.pose(),x+17,y,4,null,BlitFloat.NO_TINT);"), "the layout screen's preview row");
		String pieces = compact(source("client/ui/hud_power/ClassicHotbar.java"));
		require(body(pieces, "publicstaticvoiddrawRow(").contains("booleanfromGreen=green!=null&&slot<green.length&&green[slot];"
				+ "BlitFloat.blit(pose,mc,fromGreen?GREEN_SHEET:SHEET,x+slot*PowerHudControlsElement.SLOT_WIDTH+piece[0],y-TOP,")
				&& body(pieces, "publicstaticvoiddrawSelection(").contains("green?GREEN_SHEET:SHEET,x-SELECTION_OFFSET,y-SELECTION_OFFSET,"),
				"a green slot and a green selection come from the green sheet, at DrawHotbar's places");
		require(body(pieces, "publicstaticvoiddrawCooldown(").contains("fillRect(guiGraphics,rect[0],rect[1],rect[2],rect[3],COOLDOWN_FILL);")
				&& body(pieces, "staticvoidfillRect(").contains("RenderType.guiOverlay()"), "the cooldown is DrawRect's float rectangle");
	}

	private static AbilityConditionCheck check(Ability ability, ConditionCheck condition) throws ReflectiveOperationException {
		Constructor<AbilityConditionCheck> constructor = AbilityConditionCheck.class.getDeclaredConstructor(Ability.class);
		constructor.setAccessible(true);
		AbilityConditionCheck check = constructor.newInstance(ability);
		check.conditionCheck = condition;
		return check;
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
		throw new IllegalStateException("ClassicHotbarSmokeTest: no end to " + start);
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
			throw new IllegalStateException("ClassicHotbarSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("ClassicHotbarSmokeTest: " + message);
		}
		checks++;
	}
}
