package rotp.core.api.client.hud;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.client.ui.hud_power.ClassicHotbar;
import rotp.core.client.ui.hud_power.SkillSprite;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The skill bar's shared pieces as an add-on puts them together: every sprite is there in the table's size, a row of any
 * length keeps the official hotbar's inside pixel for pixel in both materials, no state touches that inside, and the line
 * over the hotbar stands where vanilla names the item. Run by SkillBarFramesSmokeTest.
 */
public final class SkillFramesSmokeTest {
	private static final Path ASSETS = Path.of(System.getProperty("user.dir")).resolve("src/main/resources/assets/jojo_ripples/textures/gui");

	private SkillFramesSmokeTest() {}

	public static void run() {
		try {
			for (SkillSprite sprite : SkillSprite.values()) {
				BufferedImage image = image(sprite);
				require(image.getWidth() == sprite.width && image.getHeight() == sprite.height, sprite + " has the table's size");
			}
			BufferedImage official = ImageIO.read(ASSETS.resolve("overlay_hotbar.png").toFile());
			verifyRows(official, SkillSprite.ROW_STONE, SkillSprite.ROW_STONE_END);
			verifyRows(official, SkillSprite.ROW_PLATINUM, SkillSprite.ROW_PLATINUM_END);
			verifyStates();
		}
		catch (IOException e) {
			throw new IllegalStateException("SkillFramesSmokeTest: " + e, e);
		}
		require(SkillSprite.edgeColumns(0) == 0 && SkillSprite.edgeColumns(0.5F) == 8 && SkillSprite.edgeColumns(1) == 16
				&& SkillSprite.edgeColumns(-1) == 0 && SkillSprite.edgeColumns(7) == 16, "the lower edge's line");
		require(SkillSprite.TIME_Y + SkillSprite.TIME_LEFT.height == SkillSprite.SLOT_SIZE
				&& SkillSprite.TIME_Y == SkillSprite.CHOSEN_OFFSET + SkillSprite.CHOSEN.height - 3,
				"the line of what goes away lies in the slot's two lowest rows, on the gold of the chosen frame, inside its outline");
		require(SkillSprite.arrowX(30, 5, true) == 23 && SkillSprite.arrowX(30, 5, false) == 134, "an arrow is 2 px off the row");
		verifyLine();
	}

	private static void verifyRows(BufferedImage official, SkillSprite strip, SkillSprite end) throws IOException {
		BufferedImage stripImage = image(strip);
		BufferedImage endImage = image(end);
		for (int slots = 1; slots <= 24; slots++) {
			int width = SkillFrames.rowWidth(slots);
			BufferedImage row = new BufferedImage(width, SkillFrames.ROW_HEIGHT, BufferedImage.TYPE_INT_ARGB);
			int at = 0;
			for (int[] piece : SkillSprite.rowPieces(slots)) {
				require(piece[0] == at && piece[2] > 0 && piece[1] + piece[2] <= strip.width, slots + " slots: the pieces follow on");
				copy(stripImage, piece[1], row, at, piece[2]);
				at += piece[2];
			}
			require(at == width - end.width, slots + " slots: the row's end closes it");
			copy(endImage, 0, row, at, end.width);
			for (int slot = 0; slot < slots; slot++) {
				int[] piece = ClassicHotbar.slotPiece(slots, slot);
				int slotX = slot * SkillFrames.SLOT_STEP;
				int inside = SkillFrames.ICON_OFFSET;
				for (int y = inside; y < inside + SkillFrames.ICON_SIZE; y++) {
					for (int x = inside; x < inside + SkillFrames.ICON_SIZE; x++) {
						int want = official.getRGB(piece[1] + x - piece[0], piece[2] + ClassicHotbar.TOP + y);
						// past the longest official row both repeat middle slots, not the same ones
						require(slots > 19 || row.getRGB(slotX + x, y) == want,
								strip + ", slot " + slot + " of " + slots + ": the official inside at " + x + "," + y);
					}
				}
			}
			require(row.getRGB(0, 0) >>> 24 == 0 && row.getRGB(width - 1, 21) >>> 24 == 0 && row.getRGB(width / 2, 0) == 0xFF161614,
					slots + " slots: cut corners, a soft outline");
		}
		require(SkillSprite.rowPieces(0).isEmpty(), "no slots, no row");
	}

	private static void verifyStates() throws IOException {
		for (SkillSprite state : SkillSprite.values()) {
			if (state.width != SkillSprite.SLOT_SIZE && state != SkillSprite.CHOSEN) {
				continue;
			}
			BufferedImage image = image(state);
			int inside = SkillFrames.ICON_OFFSET - (state == SkillSprite.CHOSEN ? SkillSprite.CHOSEN_OFFSET : 0);
			for (int y = 0; y < SkillFrames.ICON_SIZE; y++) {
				for (int x = 0; x < SkillFrames.ICON_SIZE; x++) {
					require(image.getRGB(inside + x, inside + y) >>> 24 == 0, state + " leaves the slot's inside alone");
				}
			}
		}
	}

	private static void verifyLine() {
		require(HotbarLine.overHotbarY(400, 59, 49, true) == 338 && HotbarLine.overHotbarY(270, 49, 49, true) == 208,
				"over the hearts and the armour, 338 of 400");
		require(HotbarLine.overHotbarY(400, 69, 59, true) == 328, "higher over two rows of hearts, as vanilla's name");
		require(HotbarLine.overHotbarY(400, 39, 39, false) == 352, "lower without hearts, as vanilla's name");
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_test", "a");
		SelectionWheelRing.Entry entry = SelectionWheelRing.Entry.of(id, id, Component.literal("name")).withLines(Component.literal("target"));
		HotbarLine line = HotbarLine.of(entry, null);
		require(line != null && HotbarLine.of(entry.withNumber(3), line) == line, "the line stays while it says the same");
		HotbarLine timed = HotbarLine.of(entry.withTimeLeft(0.9F), line);
		require(timed != line && HotbarLine.of(entry.withTimeLeft(0.2F), timed) == timed, "a time that runs does not make it anew");
		SelectionWheelRing.Price price = new SelectionWheelRing.Price(id, Component.literal("45"), true);
		HotbarLine priced = HotbarLine.of(entry.withPrice(price), line);
		require(priced != line && HotbarLine.of(entry.withPrice(new SelectionWheelRing.Price(id, Component.literal("45"), false)), priced) != priced
				&& HotbarLine.of(entry.withPrice(price).withLockedReason(Component.literal("no")), priced) != priced,
				"another price, one the player cannot pay, a reason: a new line");
		require(HotbarLine.of(SelectionWheelRing.Entry.empty(null), line) == null, "a place without a name has no line");
	}

	private static void copy(BufferedImage from, int u, BufferedImage to, int x, int width) {
		for (int row = 0; row < from.getHeight(); row++) {
			for (int column = 0; column < width; column++) {
				to.setRGB(x + column, row, from.getRGB(u + column, row));
			}
		}
	}

	private static BufferedImage image(SkillSprite sprite) throws IOException {
		return ImageIO.read(ASSETS.resolve("sprites").resolve(sprite.path + ".png").toFile());
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("SkillFramesSmokeTest: " + message);
		}
	}
}
