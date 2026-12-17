package rotp.core.client.ui.utils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.standskin.StandSkinColors;
import rotp.core.client.ui.hamonkit.HamonColors;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabTooltips;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Light Stand and skin names on paper (R775 RA-37, RA-51, RB-30: GER's ivory name at 1.04:1): every colour a name is
 * drawn in on paper reads at least {@link PaperInk#FLOOR}, a colour that already reads is kept, a light one keeps its hue
 * and gets no darker than it needs, and the skins tab, the Stand info page and the menu's tab tooltip draw their names
 * through it.
 */
public final class PaperInkSmokeTest {
	// WCAG AA for body text, the UI kit's rule
	private static final double FLOOR = 4.5;
	private static final int[][] PAPERS = {PaperInk.WINDOW, PaperInk.TOOLTIP, PaperInk.SHEER_TOOLTIP};
	// the skin colours the live re-check found under 2:1 on the window's paper
	private static final int[] FOUND_LIVE = {
			0xF9F7EE, // Gold Experience Requiem, all five skins
			0xE3F3F3, // Killer Queen and Killer Queen Lion, skinh
			0xF2F2F2, 0xFDFD5E, 0x81FBFC, 0xECF173, // King Crimson skins i/j, b, e, m
			0xF3DB35, // The World Over Heaven
			0xD5D5D5, // Whitesnake
			0xE9C9A4, // Hey Ya
			0xFFD800, 0xD8B100 }; // The World, its colour and its official one for text on white
	private static int checked;

	private PaperInkSmokeTest() {}

	public static void main(String[] args) {
		require(PaperInk.FLOOR == FLOOR, "the floor is " + PaperInk.FLOOR + ":1, not " + FLOOR + ":1");
		verifyPapers();
		verifyFloor();
		verifyComponents();
		verifyScreens();
		System.out.println("Paper ink smoke test passed (window paper from both textures, " + checked
				+ " colour and paper pairs at " + FLOOR + ":1 or better, kept colours, hues, flat lines, skins tab, "
				+ "Stand info page, tab tooltip).");
	}

	// the window's paper is the colour the textures have where the names are drawn
	private static void verifyPapers() {
		String root = "src/main/resources/assets/jojo_ripples/textures/gui/paper_style/";
		// the skins tab's line above the boxes (one or two lines from y 3), the info page's name box inside its frame
		Set<Integer> found = new TreeSet<>();
		found.addAll(colorsIn(root + "stand_skins_bg.png", 5, 3, 224, 21));
		found.addAll(colorsIn(root + "stand_stats.png", 7, 6, 222, 30));
		Set<Integer> window = new TreeSet<>();
		for (int paper : PaperInk.WINDOW) {
			window.add(paper);
		}
		require(found.equals(window), "the window's paper under the names is " + found + ", the ink reads against " + window);
		require(Arrays.equals(PaperInk.TOOLTIP, new int[] {0xFFFFFF})
				&& Arrays.equals(PaperInk.SHEER_TOOLTIP, new int[] {0xFFFFFF, 0xC0C0C0}),
				"the tooltips' papers are not white, and white at 75 % over black");
	}

	private static Set<Integer> colorsIn(String file, int x0, int y0, int x1, int y1) {
		try {
			BufferedImage image = ImageIO.read(Path.of(System.getProperty("user.dir")).resolve(file).toFile());
			Set<Integer> colors = new TreeSet<>();
			for (int y = y0; y <= y1; y++) {
				for (int x = x0; x <= x1; x++) {
					colors.add(image.getRGB(x, y) & 0xFFFFFF);
				}
			}
			return colors;
		}
		catch (IOException e) {
			throw new AssertionError(file, e);
		}
	}

	private static void verifyFloor() {
		List<Integer> colors = new ArrayList<>();
		for (int color : FOUND_LIVE) {
			colors.add(color);
		}
		colors.addAll(coreSkinColors());
		for (int r = 0; r < 256; r += 17) {
			for (int g = 0; g < 256; g += 17) {
				for (int b = 0; b < 256; b += 17) {
					colors.add(r << 16 | g << 8 | b);
				}
			}
		}
		for (int[] papers : PAPERS) {
			for (int color : colors) {
				verifyInk(color, papers);
			}
		}
		require(PaperInk.ink(0xF9F7EE, PaperInk.WINDOW) != 0xF9F7EE, "GER's ivory is drawn as it is on the window's paper");
		require(PaperInk.ink(0xFF000000, PaperInk.WINDOW) == 0xFF000000 && PaperInk.ink(0x80F9F7EE, PaperInk.WINDOW) >>> 24 == 0x80,
				"the ink changes black or drops the colour's alpha");
		require(PaperInk.ink(0x8E45FF, PaperInk.TOOLTIP) == 0x8E45FF,
				"Star Platinum's purple, which reads on the white tooltip, was changed");
	}

	private static void verifyInk(int color, int[] papers) {
		int ink = PaperInk.ink(color, papers);
		double before = HamonColors.worstContrast(color, papers);
		double after = HamonColors.worstContrast(ink, papers);
		String pair = String.format("#%06X on %s", color, paperNames(papers));
		require(after >= FLOOR, pair + " reads only " + after + ":1 as #" + String.format("%06X", ink));
		if (before >= FLOOR) {
			require(ink == color, pair + " already reads, yet it became #" + String.format("%06X", ink));
		}
		else {
			// the same colour darkened: no channel lighter, the channels' order kept
			int[] in = channels(color);
			int[] out = channels(ink);
			for (int i = 0; i < 3; i++) {
				require(out[i] <= in[i], pair + " got lighter in a channel: #" + String.format("%06X", ink));
				for (int j = 0; j < 3; j++) {
					require(in[i] <= in[j] || out[i] >= out[j], pair + " changed its hue: #" + String.format("%06X", ink));
				}
			}
			require(after < FLOOR * 1.35, pair + " was darkened far past the floor: " + after + ":1");
		}
		checked++;
	}

	private static int[] channels(int rgb) {
		return new int[] {rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF};
	}

	private static String paperNames(int[] papers) {
		StringBuilder names = new StringBuilder();
		for (int paper : papers) {
			names.append(String.format("#%06X ", paper));
		}
		return names.toString().trim();
	}

	// every colour the core's own skins name, for names and for text on white
	private static List<Integer> coreSkinColors() {
		List<Integer> colors = new ArrayList<>();
		try (Stream<Path> files = Files.walk(Path.of("src/main/resources/assets"))) {
			for (Path file : files.filter(path -> path.getFileName().toString().equals("skin.json")
					&& path.getParent().getParent().getFileName().toString().equals("stand_skins")).toList()) {
				JsonObject skin = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (skin.has("color")) {
					StandSkinColors parsed = StandSkinColors.from(skin.get("color"));
					colors.add(parsed.primary() & 0xFFFFFF);
					colors.add(parsed.textOnWhite() & 0xFFFFFF);
				}
			}
		}
		catch (IOException e) {
			throw new AssertionError("the core's skins", e);
		}
		require(colors.size() >= 20, "found only " + colors.size() / 2 + " core skins with a colour");
		return colors;
	}

	// a name nested in a line (no game here to translate one: JojoMenuTabTooltipGameTests takes the translated line)
	private static void verifyComponents() {
		Component ger = Component.literal("GER").withColor(0xF9F7EE).withStyle(ChatFormatting.BOLD);
		Component line = Component.literal("Stand: ").append(ger).append(", ")
				.append(Component.literal("ok").withStyle(ChatFormatting.DARK_GRAY)).withStyle(ChatFormatting.BLACK);
		Component inked = PaperInk.ink(line, PaperInk.WINDOW);
		require(inked.getString().equals("Stand: GER, ok"), "the inked line reads " + inked.getString());
		require(TextColor.fromLegacyFormat(ChatFormatting.BLACK).equals(inked.getStyle().getColor()),
				"the line's own black was lost");
		List<String> pieces = new ArrayList<>();
		inked.visit((style, piece) -> {
			TextColor color = style.getColor();
			require(color != null && HamonColors.worstContrast(color.getValue(), PaperInk.WINDOW) >= FLOOR,
					"\"" + piece + "\" reads under the floor");
			pieces.add(piece + (style.isBold() ? "*" : "") + "#" + String.format("%06X", color.getValue()));
			return Optional.empty();
		}, Style.EMPTY);
		require(pieces.equals(List.of("Stand: #000000", "GER*#" + String.format("%06X", PaperInk.ink(0xF9F7EE, PaperInk.WINDOW)),
				", #000000", "ok#555555")), "the pieces: " + pieces);
		require(Integer.valueOf(0xF9F7EE).equals(ger.getStyle().getColor().getValue()), "the shared name was restyled");

		Component plain = PaperInk.ink(Component.literal("no colour"), PaperInk.WINDOW);
		plain.visit((style, piece) -> {
			require(style.getColor() == null, "a piece with no colour got one, so the screen's own ink is gone");
			return Optional.empty();
		}, Style.EMPTY);

		// the menu's tab tooltip on the 75 % paper: the Stand's name inside the black tab name
		Component tabName = Component.literal("Stand: ").append(Component.literal("KQ").withColor(0xE3F3F3));
		List<Component> seen = new ArrayList<>();
		JojoMenuTabTooltips.lines(tabName, List.of(), (text, width) -> {
			seen.add(text);
			return List.of(text.getString());
		});
		require(seen.size() == 1 && seen.get(0).getString().equals("Stand: KQ"), "the tab name: " + seen);
		seen.get(0).visit((style, piece) -> {
			TextColor color = style.getColor();
			require(color != null && HamonColors.worstContrast(color.getValue(), PaperInk.SHEER_TOOLTIP) >= FLOOR,
					"\"" + piece + "\" of the tab name reads under the floor on the 75 % paper");
			return Optional.empty();
		}, Style.EMPTY);
		require(tabName.getStyle().getColor() == null, "the tab's own name was restyled");
	}

	private static void verifyScreens() {
		String skins = compact(read("src/main/java/rotp/core/client/standskin/StandSkinsScreen.java"));
		String nameLine = skins.substring(skins.indexOf("privatevoidrenderSkinNameLine("),
				skins.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(nameLine.contains("CjkText.split(minecraft.font,PaperInk.ink(skinName,PaperInk.WINDOW),width-10);"),
				"the skins tab's line above the boxes (the worn, viewed or picked skin) is not inked for the window's paper");
		String tooltip = skins.substring(skins.indexOf("privatestaticList<FormattedCharSequence>classicTooltip("));
		require(tooltip.contains("Componentname=PaperInk.ink(skin.displayName().copy().withColor(skin.textOnWhite()),PaperInk.TOOLTIP);"),
				"the classic skins tab's hover box does not ink the skin's name for the white tooltip");
		String info = compact(read("src/main/java/rotp/core/powersystem/standpower/client_screens/StandInfoScreen.java"));
		require(info.contains("ComponentstandName=PaperInk.ink(Component.translatable(\"jojo_ripples.stand_stat.stand_name\","
				+ "knownStand?nameOnWhite(override,power):Component.translatable(\"multiplayer.status.unknown\")),PaperInk.WINDOW);")
				&& info.contains("ComponentstandUser=PaperInk.ink(Component.translatable(\"jojo_ripples.stand_stat.stand_user\",")
				&& info.contains("returnskin!=null?name.copy().withColor(skin.textOnWhite()):name;"),
				"the Stand info page does not write the Stand's name in its colour for text on white, inked for the paper");
		String tabs = compact(read("src/main/java/rotp/core/client/ui/screen_jojomenu/JojoMenuTabTooltips.java"));
		require(tabs.contains("Componentblack=PaperInk.ink(name.copy().withStyle(ChatFormatting.BLACK),PaperInk.SHEER_TOOLTIP);"),
				"the paper tab tooltip does not ink its name for the 75 % paper");
	}

	private static String read(String file) {
		try {
			return Files.readString(Path.of(System.getProperty("user.dir")).resolve(file));
		}
		catch (IOException e) {
			throw new AssertionError(file, e);
		}
	}

	private static String compact(String text) {
		return text.replaceAll("(?m)//.*$", "").replaceAll("\\s+", "");
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
