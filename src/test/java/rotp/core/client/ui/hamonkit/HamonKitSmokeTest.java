package rotp.core.client.ui.hamonkit;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import rotp.core.client.standskin.StandSkin;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabTooltips;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.UiStyle;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

/**
 * The Hamon window kit without a game, against the concept sheet the owner approved (v2): the grain, the colours each
 * Stand's skin makes, an override file, the classic look that is 1.16's for every Stand, the text rule of light and dark
 * insides, the baked frame and tabs, the window's size on small and large screens, the long bar, the files the kit draws,
 * the slot grid and its strip, the groups by mod, the search box and the list's bar, the locked slot, a kit window's tab
 * tooltip, the 1.16 tile under Hamon's own pages and the parts of a window one sees through. Pass check names to run only
 * those.
 */
public final class HamonKitSmokeTest {
	private static final Path ASSETS = Path.of("src/main/resources/assets/jojo_ripples");
	private static final Map<String, Runnable> CHECKS = new LinkedHashMap<>();
	private static final Pattern DRAW = Pattern.compile("\\.blit\\(|\\.blitSprite\\(|renderSkillSquare\\(|blitHamonIcon\\(");
	private static final Pattern LEAVES_BLENDING_OFF = Pattern.compile("draw(Centered)?String\\(|\\.fill\\(|renderItem\\(|Tooltip\\(");
	private static int checks;

	static {
		CHECKS.put("grain", HamonKitSmokeTest::grain);
		CHECKS.put("derivedThemes", HamonKitSmokeTest::derivedThemes);
		CHECKS.put("overrideFile", HamonKitSmokeTest::overrideFile);
		CHECKS.put("classicLook", HamonKitSmokeTest::classicLook);
		CHECKS.put("lightInside", HamonKitSmokeTest::lightInside);
		CHECKS.put("middlingInside", HamonKitSmokeTest::middlingInside);
		CHECKS.put("textOnDarkInside", HamonKitSmokeTest::textOnDarkInside);
		CHECKS.put("everyHueReads", HamonKitSmokeTest::everyHueReads);
		CHECKS.put("bakedFrame", HamonKitSmokeTest::bakedFrame);
		CHECKS.put("largerWindowFile", HamonKitSmokeTest::largerWindowFile);
		CHECKS.put("windowSize", HamonKitSmokeTest::windowSize);
		CHECKS.put("longBar", HamonKitSmokeTest::longBar);
		CHECKS.put("kitFiles", HamonKitSmokeTest::kitFiles);
		CHECKS.put("slotGrid", HamonKitSmokeTest::slotGrid);
		CHECKS.put("modGroups", HamonKitSmokeTest::modGroups);
		CHECKS.put("searchAndList", HamonKitSmokeTest::searchAndList);
		CHECKS.put("lockedSlot", HamonKitSmokeTest::lockedSlot);
		CHECKS.put("tabTooltip", HamonKitSmokeTest::tabTooltip);
		CHECKS.put("ringUnderContent", HamonKitSmokeTest::ringUnderContent);
		CHECKS.put("hamonPages", HamonKitSmokeTest::hamonPages);
		CHECKS.put("seeThroughParts", HamonKitSmokeTest::seeThroughParts);
	}

	// the grey of vanilla's empty_armor_slot_*.png, which an add-on's worn slot icon follows
	private static final int EMPTY_SLOT_ICON = 0x555555;

	private HamonKitSmokeTest() {}

	public static void main(String[] args) {
		List<String> names = args.length > 0 ? List.of(args) : List.copyOf(CHECKS.keySet());
		for (String name : names) {
			Runnable check = CHECKS.get(name);
			if (check == null) {
				throw new IllegalArgumentException("no check " + name);
			}
			check.run();
		}
		System.out.println("HamonKitSmokeTest: " + checks + " checks passed");
	}

	// the 16 x 16 multipliers as still_themes.py drew them
	private static void grain() {
		close(HamonGrain.noise(3, 7, 61), 0.455939574, "noise(3, 7, 61)");
		close(HamonGrain.mottle(5, 9, 67, 4), 0.404877165, "mottle(5, 9, 67)");
		double[][] pins = {
				{0.971541, 1.033248, 1.020034, 0.978159},
				{0.932799, 1.024664, 0.988756, 0.972247},
				{0.975086, 1.020000, 1.011293, 1.017282},
				{0.975080, 1.019894, 1.019843, 0.977751},
				{0.962004, 1.025547, 0.962497, 0.997506}};
		HamonGrain[] grains = {HamonGrain.METAL, HamonGrain.STONE, HamonGrain.CLOTH, HamonGrain.SLATE, HamonGrain.LEATHER};
		for (int i = 0; i < grains.length; i++) {
			HamonGrain grain = grains[i];
			double max = 0;
			for (int y = 0; y < 16; y++) {
				for (int x = 0; x < 16; x++) {
					max = Math.max(max, grain.at(x, y));
				}
			}
			close(grain.worst(), pins[i][0], grain + " darkest");
			close(max, pins[i][1], grain + " lightest");
			close(grain.at(0, 0), pins[i][2], grain + " at 0, 0");
			close(grain.at(5, 9), pins[i][3], grain + " at 5, 9");
			close(grain.at(5 + 16, 9 - 32), pins[i][3], grain + " repeats every 16");
			check(HamonGrain.byKey(grain.key()) == grain, grain + " by its key");
		}
	}

	// GE, D4C, Civil War, Highway Star and Echoes as the sheet drew them, and a grey skin keeps the 1.16 look
	private static void derivedThemes() {
		Object[][] rows = {
				{0xD88F1F, "leather", HamonGrain.LEATHER, 0xEDE6DA, 0x5E5444, 0xFFB440, 0xFFC366},
				{0x01E4F9, "cloth", HamonGrain.CLOTH, 0xD8EBED, 0x425C5E, 0x40EFFF, 0x66F2FF},
				{0xBE0002, "stone", HamonGrain.STONE, 0xF7EBEB, 0x5E4242, 0xFF4042, 0xFF6668},
				{0x6A5ACD, "slate", HamonGrain.SLATE, 0xE6E4F0, 0x4B485E, 0x8470FF, 0x8470FF},
				{0xB6FFB6, "jade", HamonGrain.LEATHER, 0xE4EDE4, 0x4B5E4B, 0x8CFF8C, 0xB6FFB6}};
		for (Object[] row : rows) {
			int skin = (Integer) row[0];
			JsonObject json = new JsonObject();
			json.addProperty("pattern", (String) row[1]);
			json.addProperty("grain", ((HamonGrain) row[2]).key());
			HamonTheme.Spec spec = HamonTheme.spec(skin, json);
			HamonTheme theme = theme(spec);
			String name = String.format("skin #%06X", skin);
			hex(theme.frame(), (Integer) row[3], name + " frame");
			hex(spec.inside(), (Integer) row[4], name + " inside");
			hex(spec.highlight(), (Integer) row[5], name + " highlight");
			hex(spec.accent(), (Integer) row[6], name + " accent");
			check(spec.grain() == row[2], name + " grain");
			check(spec.tinted() && spec.tile().equals(HamonTheme.pattern((String) row[1])), name + " pattern");
			check(!theme.lightInside && theme.shadow && theme.text == 0xFFFFFF, name + " white text with its shadow");
		}
		HamonTheme ge = theme(HamonTheme.spec(0xD88F1F, gold()));
		hex(ge.main, 0x544B3C, "GE inside main tone");
		hex(ge.soft, 0xCACACA, "GE soft");
		hex(ge.heading, 0xFFC366, "GE heading");
		hex(ge.good, 0x55FF55, "GE good");
		hex(ge.wait, 0xFFBF40, "GE wait");
		hex(ge.bad, 0xFFBBBB, "GE bad");
		hex(ge.track, 0x000000, "GE track");
		hex(ge.partFill(), HamonColors.lightened(0xFFC366, 0.45), "GE part fill");
		check(HamonTheme.spec(0x808080, null) == HamonTheme.NEUTRAL, "a grey skin keeps the 1.16 look");
		check(HamonTheme.spec(0xFFFFFF, null) == HamonTheme.NEUTRAL, "a skin without a colour keeps the 1.16 look");
		HamonTheme.Spec plain = HamonTheme.spec(0xD88F1F, null);
		check(plain.grain() == HamonTheme.DEFAULT_GRAIN && plain.tile().equals(HamonTheme.pattern("quilt")),
				"a Stand without a file gets the quilt and the stone grain");
		HamonTheme neutral = theme(HamonTheme.NEUTRAL);
		check(neutral.frame() == 0xFFFFFF && !neutral.spec.tinted()
				&& neutral.spec.tile().equals(HamonTheme.QUILT_116), "the 1.16 window and quilt");
		hex(neutral.main, 0x4F5672, "1.16 inside main tone");
		hex(neutral.soft, 0xCECECE, "1.16 soft");
		hex(neutral.heading, 0xFFFFFF, "1.16 heading");
		hex(neutral.wait, 0xFFC44C, "1.16 wait");
		hex(neutral.bad, 0xFFBFBF, "1.16 bad");
		hex(neutral.partFill(), 0x8C8C8C, "1.16 part fill, beside a white one");
	}

	// what a file can set and how it fails
	private static void overrideFile() {
		JsonObject none = new JsonObject();
		none.addProperty("grain", "none");
		check(HamonTheme.spec(0xD88F1F, none).grain() == null, "grain none");
		JsonObject bad = new JsonObject();
		bad.addProperty("grain", "velvet");
		expectThrown(() -> HamonTheme.spec(0xD88F1F, bad), "an unknown grain");
		JsonObject badColor = new JsonObject();
		badColor.addProperty("accent", "#12345");
		expectThrown(() -> HamonTheme.spec(0xD88F1F, badColor), "a colour that is not #RRGGBB");
		JsonObject colours = new JsonObject();
		colours.addProperty("accent", "#123456");
		colours.addProperty("highlight", "ABCDEF");
		HamonTheme.Spec spec = HamonTheme.spec(0xD88F1F, colours);
		hex(spec.accent(), 0x123456, "accent from the file");
		hex(spec.highlight(), 0xABCDEF, "highlight from the file without #");
		hex(spec.frame(), HamonTheme.derive(0xD88F1F, HamonGrain.STONE, HamonTheme.pattern("quilt")).frame(),
				"frame still made from the skin");
		JsonObject path = new JsonObject();
		path.addProperty("pattern", "rotp_test:textures/gui/weave.png");
		check(HamonTheme.spec(0xD88F1F, path).tile().equals(ResourceLocation.parse("rotp_test:textures/gui/weave.png")),
				"a pattern by its full path");
		JsonObject greyInside = new JsonObject();
		greyInside.addProperty("inside", "#203040");
		HamonTheme.Spec grey = HamonTheme.spec(0x808080, greyInside);
		check(grey.tinted() && grey.tile().equals(HamonTheme.pattern("quilt")) && grey.inside() == 0x203040
				&& grey.grain() == null, "a grey skin's file with an inside colour gets the quilt in it");
		check(HamonThemes.overridePath(ResourceLocation.parse("rotp_twoh:the_world_over_heaven"))
				.equals(ResourceLocation.parse("rotp_twoh:ui_themes/the_world_over_heaven.json")), "where a file goes");
	}

	// the official port has none of these windows, so the classic look draws 1.16's for every Stand: no tint, no grain, its own
	// tile; a switch of the look shows on the next window opened or gone back to
	private static void classicLook() {
		ResourceLocation id = ResourceLocation.parse("jojo_ripples:gold_experience");
		StandSkin skin = new StandSkin(id, id, OptionalInt.of(0xD88F1F), Optional.empty()) {
			@Override
			public int getColor() {
				throw new IllegalArgumentException("the window is made from the Stand's colour");
			}
		};
		inStyle(UiStyle.NEW, () -> expectThrown(() -> HamonThemes.of(skin), "in the new look a window without the Stand's colour"));
		inStyle(UiStyle.CLASSIC, () -> check(HamonThemes.of(skin) == HamonThemes.neutral()
				&& HamonThemes.neutral().spec.equals(HamonTheme.NEUTRAL), "the classic look's window is not the plain 1.16 one"));
		inStyle(UiStyle.NEW, () -> expectThrown(() -> HamonThemes.of(skin), "back in the new look a window without the Stand's colour"));
		int windows = 0;
		try (var files = Files.walk(Path.of("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String source = read(file).replaceAll("\\s+", "");
				if (!source.contains("theme=HamonThemes.current();")) {
					continue;
				}
				windows++;
				// Screen.init runs when a window opens and when the settings give it back
				check(source.matches(".*protectedvoidinit\\(\\)\\{(super\\.init\\(\\);)?theme=HamonThemes\\.current\\(\\);.*")
						&& !source.contains("repositionElements("), file.getFileName() + " keeps its first theme when it is shown again");
			}
		}
		catch (IOException e) {
			throw new AssertionError("src/main/java", e);
		}
		check(windows >= 4, "Gold Experience's two windows and the followers' two take the Stand's theme: " + windows);
	}

	// The World Over Heaven's file as the sheet drew it: platinum, gold inlay, dark text without a shadow
	private static void lightInside() {
		HamonTheme theme = twoh();
		hex(theme.frame(), 0xE7E4DD, "TWOH frame lifted from E0DDD4");
		check(theme.lightInside && !theme.shadow, "TWOH inside is light: no shadow");
		hex(theme.main, 0xC4C1B9, "TWOH main tone");
		hex(theme.text, 0x2C200D, "TWOH text");
		hex(theme.soft, 0x474137, "TWOH soft");
		hex(theme.heading, 0x543D0C, "TWOH heading");
		hex(theme.good, 0x184918, "TWOH good");
		hex(theme.wait, 0x583800, "TWOH wait");
		hex(theme.bad, 0x781E1E, "TWOH bad");
		hex(theme.track, 0x585753, "TWOH track");
		hex(theme.selectionFill, 0xACAAA3, "TWOH selection fill");
		hex(theme.selectionOutline, theme.heading, "TWOH selection outline");
		int[] tones = tones(heavenTile(), false, 0);
		check(HamonColors.worstContrast(theme.text, tones) >= 7.0, "TWOH text 7:1");
		for (int color : new int[] {theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
			check(HamonColors.worstContrast(color, tones) >= 4.5, String.format("TWOH #%06X 4.5:1", color));
		}
		hex(theme.readable(0xA87A18, 4.5), theme.heading, "TWOH readable() moves a colour as the heading was moved");
		int[] own = theme.tones();
		int[] drawn = tones.clone();
		Arrays.sort(own);
		Arrays.sort(drawn);
		check(Arrays.equals(own, drawn), "TWOH tones() are the inside's tones as drawn");
		int[] handed = theme.tones();
		handed[0] ^= 0xFFFFFF;
		check(theme.tones()[0] != handed[0], "tones() hands out a copy");
		check(HamonColors.contrastOnBody(HamonTheme.TITLE, theme.frame(), HamonGrain.METAL.worst()) >= 4.5,
				"TWOH title 4.5:1 on its darkest frame pixel");
		check(HamonColors.contrastOnBody(HamonTheme.TITLE, 0xE0DDD4, HamonGrain.METAL.worst()) < 4.5,
				"the file's own frame was too dark for the title");
	}

	// a file's middling grey inside takes dark text: white reads 3.5:1 on #888888, so the states moved toward it all ended
	// white, where black reads 5.9:1
	private static void middlingInside() {
		HamonTheme theme = new HamonTheme(new HamonTheme.Spec(0xFFFFFF, 0x888888, HamonTheme.QUILT_116, false, 0x55FF55,
				0xFFFFFF, null, null, null, null), new int[] {0xFF888888}, 1);
		check(theme.lightInside && !theme.shadow, "#888888 takes dark text without a shadow");
		int[] tones = {0x888888};
		for (int color : new int[] {theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
			check(HamonColors.worstContrast(color, tones) >= 4.5, String.format("#%06X reads 4.5:1 on #888888", color));
		}
		check(theme.good != theme.wait && theme.wait != theme.bad && theme.good != theme.bad,
				String.format("the three states stay apart: #%06X #%06X #%06X", theme.good, theme.wait, theme.bad));
	}

	// a file's text colour on a dark inside is kept where it reads, and lifted until it does, as on a light inside
	private static void textOnDarkInside() {
		int[] dark = {0xFF202020};
		HamonTheme kept = new HamonTheme(new HamonTheme.Spec(0xFFFFFF, 0x202020, HamonTheme.QUILT_116, false, 0x55FF55,
				0xFFFFFF, null, 0xC0C0FF, null, null), dark, 1);
		check(!kept.lightInside && kept.shadow, "#202020 takes light text with its shadow");
		hex(kept.text, 0xC0C0FF, "the file's text, 9.5:1 on #202020");
		HamonTheme lifted = new HamonTheme(new HamonTheme.Spec(0xFFFFFF, 0x202020, HamonTheme.QUILT_116, false, 0x55FF55,
				0xFFFFFF, null, 0x404060, null, null), dark, 1);
		check(HamonColors.worstContrast(lifted.text, new int[] {0x202020}) >= 7.0 && lifted.text != 0xFFFFFF,
				String.format("the file's dim text lifted to 7:1, not replaced by white: #%06X", lifted.text));
		check(theme(HamonTheme.NEUTRAL).text == 0xFFFFFF, "without a text colour, white");
	}

	// every hue, saturation and brightness of a skin colour gives a window that reads
	private static void everyHueReads() {
		int[] quilt = pixels(ASSETS.resolve("textures/gui/hamon_kit/pattern/quilt.png"));
		int[] quilt116 = pixels(ASSETS.resolve("textures/gui/advancements/jojo.png"));
		int itemSlot = image(ASSETS.resolve("textures/gui/hamon_window_2.png")).getRGB(
				HamonWindow.ITEM_FACE.u + HamonLayout.SLOT / 2, HamonWindow.ITEM_FACE.v + HamonLayout.SLOT / 2);
		check(HamonColors.contrast(EMPTY_SLOT_ICON, itemSlot) >= 3.0, "an empty slot's icon shows on the 1.16 item slot");
		for (int hue = 0; hue < 360; hue += 5) {
			for (double s : new double[] {0.12, 0.3, 0.6, 1.0}) {
				for (double v : new double[] {0.4, 0.7, 1.0}) {
					int skin = HamonColors.hsv(hue / 360.0, s, v);
					HamonTheme.Spec spec = HamonTheme.spec(skin, null);
					int[] tile = spec.tinted() ? quilt : quilt116;
					HamonTheme theme = new HamonTheme(spec, tile, 16);
					String name = String.format("skin #%06X", skin);
					double worst = spec.grain() != null ? spec.grain().worst() : 1.0;
					check(HamonColors.contrastOnBody(HamonTheme.TITLE, theme.frame(), worst) >= 4.5, name + " title");
					check(HamonColors.contrast(EMPTY_SLOT_ICON, HamonColors.multiplied(itemSlot, theme.frame())) >= 3.0,
							name + " empty slot icon");
					int[] tones = tones(tile, spec.tinted(), spec.inside());
					check(HamonColors.worstContrast(theme.text, tones) >= (theme.lightInside ? 7.0 : 4.5), name + " text");
					for (int color : new int[] {theme.soft, theme.heading, theme.good, theme.wait, theme.bad}) {
						check(HamonColors.worstContrast(color, tones) >= 4.5, name + String.format(" #%06X", color));
					}
					check(theme.readable(theme.lightInside ? 0xC03030 : 0xFF5555, 4.5) == theme.bad,
							name + " readable() moves a colour as the theme's own");
				}
			}
		}
	}

	// the frame and tabs as the sheet baked them
	private static void bakedFrame() {
		BufferedImage window = image(ASSETS.resolve("textures/gui/hamon_window.png"));
		int[] source = window.getRGB(0, 0, 256, 256, null, 0, 256);
		HamonTheme geTheme = theme(HamonTheme.spec(0xD88F1F, gold()));
		int[] ge = HamonBake.window(source, 256, geTheme);
		pixel(ge, 227, 2, 0xFFB5B0A7, "GE body pixel 227, 2");
		pixel(ge, 4, 3, 0xFFB8B2A9, "GE body pixel 4, 3");
		pixel(ge, 100, 3, 0xFFB8B2A9, "GE body pixel 100, 3");
		pixel(ge, 229, 100, 0xFF000000, "GE outline");
		pixel(ge, 8, 17, 0xFF1D1C1B, "GE inner line, dark");
		pixel(ge, 221, 24, 0xFF89857E, "GE inner line, light");
		for (int y = HamonLayout.SOURCE_HEIGHT; y < 256; y++) {
			for (int x = 0; x < 256; x++) {
				check(ge[y * 256 + x] == source[y * 256 + x], "the bar parts stay as they are at " + x + ", " + y);
			}
		}
		int[] twoh = HamonBake.window(source, 256, twoh());
		pixel(twoh, 227, 2, 0xFFB7B5AF, "TWOH body pixel 227, 2");
		pixel(twoh, 4, 3, 0xFFB2B0AA, "TWOH body pixel 4, 3");
		pixel(twoh, 8, 17, 0xFF756022, "TWOH gold inlay, dark");
		pixel(twoh, 221, 24, 0xFFD4AE3E, "TWOH gold inlay, light");
		BufferedImage tabs = image(ASSETS.resolve("textures/gui/vanilla/screen_tabs.png"));
		int[] tabSource = tabs.getRGB(0, 0, 256, 256, null, 0, 256);
		int[] geTabs = HamonBake.tabs(tabSource, 256, geTheme);
		pixel(geTabs, 63, 92, 0xFFB8B2A9, "GE tab body 63, 92");
		pixel(geTabs, 63, 93, 0xFFB6B0A8, "GE tab body 63, 93");
		grainOnBodyOnly(source, ge, HamonLayout.SOURCE_WIDTH, HamonLayout.SOURCE_HEIGHT, geTheme, "GE window");
		grainOnBodyOnly(tabSource, geTabs, 256, 256, geTheme, "GE tabs");
		int[] neutral = HamonBake.window(source, 256, theme(HamonTheme.NEUTRAL));
		check(Arrays.equals(neutral, source), "the 1.16 look leaves the window as it is");
		check(theme(HamonTheme.NEUTRAL).bakeKey().equals("ffffff_none_none"), "the 1.16 bake key");
	}

	// a resource pack's hamon_window.png at twice the size: the whole window is themed, the bar parts under it are not
	private static void largerWindowFile() {
		int[] small = image(ASSETS.resolve("textures/gui/hamon_window.png")).getRGB(0, 0, 256, 256, null, 0, 256);
		int[] large = new int[512 * 512];
		for (int y = 0; y < 512; y++) {
			for (int x = 0; x < 512; x++) {
				large[y * 512 + x] = small[y / 2 * 256 + x / 2];
			}
		}
		HamonTheme ge = theme(HamonTheme.spec(0xD88F1F, gold()));
		int[] baked = HamonBake.window(large, 512, ge);
		int right = 4 * 512 + 455;
		check(large[right] == HamonBake.BODY && baked[right] == HamonBake.themed(HamonBake.BODY, 455, 4, ge.frame(), ge.spec.grain()),
				String.format("the body at the window's right edge (227, 2 in the file's own size) is themed: %08X", baked[right]));
		int bottom = 401 * 512 + 9;
		check(large[bottom] == HamonBake.BODY && baked[bottom] == HamonBake.themed(HamonBake.BODY, 9, 401, ge.frame(), ge.spec.grain()),
				String.format("and the body near its bottom (4, 200): %08X", baked[bottom]));
		for (int i = 454 * 512; i < large.length; i++) {
			check(baked[i] == large[i], "the bar parts stay as they are at " + i % 512 + ", " + i / 512);
		}
	}

	/**
	 * Everything but the body (the bevel's light and shade, the outline, the clear corners) is only the 1.16 pixel times
	 * the frame, never grained; and enough of it lies where the grain is far from 1 for a grained bevel to show.
	 */
	private static void grainOnBodyOnly(int[] source, int[] baked, int width, int height, HamonTheme theme, String what) {
		HamonGrain grain = theme.spec.grain();
		int bevel = 0;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int i = y * 256 + x;
				if (source[i] == HamonBake.BODY) {
					continue;
				}
				if (baked[i] != HamonColors.multiplied(source[i], theme.frame())) {
					check(false, String.format("%s pixel %d, %d is grained: %08X from %08X", what, x, y, baked[i],
							source[i]));
				}
				if (source[i] >>> 24 == 0xFF && Math.abs(grain.at(x, y) - 1) > 0.01) {
					bevel++;
				}
			}
		}
		check(bevel > 100, what + ": only " + bevel + " opaque pixels off the body where the grain shows");
	}

	// 1.16's HamonTabGui and HamonScreen.renderWindow, in both looks as the official port has no Hamon pages: the tile lies under
	// every page and moves with it, the buttons lie on it, and the frame comes last, its soft inner shadow on the tile
	private static void hamonPages() {
		check(IJojoMenuScreen.DEFAULT_WIDTH == HamonLayout.SOURCE_WIDTH && IJojoMenuScreen.DEFAULT_HEIGHT == HamonLayout.SOURCE_HEIGHT,
				"a page is the window of hamon_window.png");
		HamonLayout.Box inside = new HamonLayout.Box(0, 0, HamonLayout.SOURCE_WIDTH, HamonLayout.SOURCE_HEIGHT).inside();
		BufferedImage window = image(ASSETS.resolve("textures/gui/hamon_window.png"));
		int shadow = 0;
		for (int y = 2; y < HamonLayout.SOURCE_HEIGHT - 2; y++) {
			for (int x = 2; x < HamonLayout.SOURCE_WIDTH - 2; x++) {
				int alpha = window.getRGB(x, y) >>> 24;
				boolean tiled = x >= inside.x() && x < inside.right() && y >= inside.y() && y < inside.bottom();
				check(tiled || alpha == 255, "the frame is open where no tile lies, at " + x + ", " + y);
				if (alpha > 0 && alpha < 255) {
					shadow++;
				}
			}
		}
		check(shadow > 4000, "the frame's inner shadow is half-transparent: " + shadow + " pixels");
		int[] tile = pixels(ASSETS.resolve(HamonTheme.QUILT_116.getPath()));
		check(tile.length == 16 * 16 && Arrays.stream(tile).allMatch(argb -> argb >>> 24 == 255), "the 1.16 tile is 16 x 16 and opaque");
		String under = "publicvoidrenderBackground(GuiGraphicsgui,intmouseX,intmouseY,floatpartialTick){"
				+ "super.renderBackground(gui,mouseX,mouseY,partialTick);";
		String inWindow = "HamonWindow.inside(gui,HamonThemes.neutral(),newBox(getWindowX(this),getWindowY(this),"
				+ "getWindowWidth(),getWindowHeight()).inside(),";
		check(compact("impl/powers/hamon/client/HamonIntroScreen").contains(under + inWindow + "scrolling.scrollOffset);}"),
				"the world shows through the words of Hamon's introduction");
		check(compact("impl/powers/hamon/client/HamonSkillsScreen").contains(under + inWindow + "0F);}"),
				"the world shows through Hamon's skill pages");
		String stats = compact("impl/powers/hamon/client/HamonStatsScreen");
		check(stats.contains(under + "renderTiledBackground(gui,getWindowX(this),getWindowY(this));}")
				&& stats.split("renderTiledBackground\\(", -1).length == 3, "the tile of Hamon's stats covers the frame's shadow");
		check(compact("client/ui/hamonkit/HamonWindow").contains("graphics.blit(theme.spec.tile(),inside.x(),inside.y(),0F,-scroll,"
				+ "inside.width(),inside.height(),theme.tileWidth,theme.tileHeight);"), "the tile stays behind when a page scrolls");
		check(compact("client/ui/screen_jojomenu/PlaceholderScreen").contains("super.render(guiGraphics,mouseX,mouseY,p_283123_);"
				+ "intx=getWindowX(this);inty=getWindowY(this);intwidth=getWindowWidth();intheight=getWindowHeight();"
				+ "RenderSystem.enableBlend();BlitFloat.blit(guiGraphics.pose(),Minecraft.getInstance(),texture,"
				+ "x,y,width,height,0,0,0,width,height,256,256,BlitFloat.NO_TINT);RenderSystem.disableBlend();"),
				"the frame's soft inner shadow is a solid black ring: vanilla's background leaves blending off");
	}

	// Vanilla's background, every text and every fill leave blending off, and no blit turns it on: a half-transparent part
	// drawn without turning it on comes out solid. 1.16 turns it on for Hamon's, the official port for the pose's slot.
	private static void seeThroughParts() {
		halfTransparent("textures/gui/hamon_window_2.png", 26, 0, 26, 52, "the green and red over a skill's square");
		halfTransparent("textures/gui/hamon_window_2.png", 26, 78, 26, 52, "the green and red over a last skill's square");
		halfTransparent("textures/gui/hamon_window_2.png", 192, 0, 32, 32, "the glass over the stats tab's three bars");
		halfTransparent("textures/hamon/afterimages.png", 0, 0, 32, 32, "a skill's icon");
		halfTransparent("textures/gui/hamon_window.png", 186, 249, 17, 5, "the shine over a full breathing bar");
		halfTransparent("stand_skins/gold_experience/assets/jojo_ripples/textures/ability/revert_lifeform.png", 0, 0, 64, 64,
				"the lifeforms tab's icon");
		halfTransparent("textures/gui/sprites/widget/pose_slot.png", 0, 0, 64, 64, "a pose's slot");
		String skills = "impl/powers/hamon/client/HamonSkillsScreen";
		String tabs = "client/ui/screen_jojomenu/JojoMenuTabs";
		List<String> solid = Stream.of(
				new Part("the squares and icons of a skill page", skills,
						"privatevoidrenderGeneralSkillTree(", "privatevoidrenderSkillSquare(", 4),
				new Part("the icons on a technique's card", skills,
						"privatevoidrenderTechniqueCardIcon(", "privatevoidrenderDetails(", 3),
				new Part("the technique slots", skills,
						"privatevoidrenderTechniqueSlots(", "privateHamonSkillDefinitiontechniqueSlotSkill(", 6),
				new Part("the shine over a full breathing bar", "impl/powers/hamon/client/HamonStatsScreen",
						"privatevoidrenderFullTrainingShine(", "privatevoiddrawExerciseBar(", 1),
				new Part("the stats tab's icon", tabs,
						"privatestaticvoidrenderHamonStatsIcon(", "privatestaticvoidrenderHamonTechniqueIcon(", 4),
				new Part("the lifeforms tab's icon", tabs, "publicstaticfinalTabSTAND_LIFEFORMS=", ".withName(", 1),
				new Part("a pose's slot", "mechanics/jojopose/client/JojoPoseWidget",
						"protectedvoidrenderWidget(", "renderPosedPlayer(guiGraphics,", 1))
				.filter(part -> !part.blended()).map(Part::what).toList();
		check(solid.isEmpty(), "blending is off, so these come out solid: " + solid);
	}

	private static void halfTransparent(String file, int u, int v, int width, int height, String what) {
		BufferedImage image = image(ASSETS.resolve(file));
		check(Arrays.stream(image.getRGB(u, v, width, height, null, 0, width)).map(argb -> argb >>> 24)
				.anyMatch(alpha -> alpha > 0 && alpha < 255), what + ": no half-transparent pixel in " + file);
	}

	/** What a source draws between two of its texts, in {@code draws} draws. */
	private record Part(String what, String source, String from, String to, int draws) {
		/** Whether all of it lies in one stretch with blending on, in either look. */
		boolean blended() {
			String all = compact(source);
			int start = all.indexOf(from);
			int end = all.indexOf(to, start + 1);
			check(start >= 0 && end > start, what + ": not found in " + source);
			String part = all.substring(start, end);
			check(draws(part) == draws, what + ": " + draws(part) + " draws, not " + draws);
			int on = part.indexOf("RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();");
			int off = part.indexOf("RenderSystem.disableBlend();", on + 1);
			return on >= 0 && off > on && draws(part.substring(on, off)) == draws
					&& !LEAVES_BLENDING_OFF.matcher(part.substring(on, off)).find()
					&& !part.contains("UiLook") && !part.contains("ClassicLook");
		}

		private static long draws(String source) {
			return DRAW.matcher(source).results().count();
		}
	}

	// 330 x 290 on the owner's 768 x 480, smaller screens shrink it, never under 1.16's size
	private static void windowSize() {
		HamonLayout.Box owner = HamonLayout.window(768, 480);
		check(owner.equals(new HamonLayout.Box(219, 95, 330, 290)), "768 x 480: " + owner);
		check(owner.inside().equals(new HamonLayout.Box(228, 113, 312, 263)), "its inside: " + owner.inside());
		check(HamonLayout.window(960, 540).width() == 330 && HamonLayout.window(960, 540).height() == 290, "960 x 540");
		check(HamonLayout.window(480, 270).equals(new HamonLayout.Box(75, 8, 330, 254)), "480 x 270: "
				+ HamonLayout.window(480, 270));
		check(HamonLayout.window(320, 240).equals(new HamonLayout.Box(32, 6, 256, 227)), "320 x 240: "
				+ HamonLayout.window(320, 240));
		check(HamonLayout.window(200, 150).width() == 230 && HamonLayout.window(200, 150).height() == 227,
				"never under 230 x 227");
		for (int w = 200; w <= 1000; w += 7) {
			for (int h = 150; h <= 600; h += 7) {
				HamonLayout.Box box = HamonLayout.window(w, h);
				check(box.width() >= 230 && box.width() <= 330 && box.height() >= 227 && box.height() <= 290,
						"size bounds at " + w + " x " + h);
				check(box.width() == 330 || box.width() == 230 || box.x() == HamonLayout.SIDE_ROOM,
						"a shrunk window keeps room for its tabs at " + w + " x " + h);
				check(box.inside().width() == box.width() - 18 && box.inside().height() == box.height() - 27,
						"inside at " + w + " x " + h);
			}
		}
	}

	// the 1.16 bar at any length, and its fills
	private static void longBar() {
		int[] lengths = {58, 103, 149, 194, 239, 285, 330};
		for (int units = 0; units < lengths.length; units++) {
			check(HamonLayout.barLength(units) == lengths[units], "bar of " + units + " units");
		}
		check(HamonLayout.barUnitsFor(296) == 5 && HamonLayout.barUnitsFor(196) == 3, "units that fit");
		check(HamonLayout.barUnitsFor(57) == 0, "a bar too long for its room keeps no unit");
		for (int x = 0; x < 98; x++) {
			check(HamonLayout.fillColumn(x, 100) == x, "a short fill keeps the strip's start");
		}
		check(HamonLayout.fillColumn(98, 100) == 190 && HamonLayout.fillColumn(99, 100) == 191, "and its end");
		check(HamonLayout.fillColumn(2, 300) == 2 && HamonLayout.fillColumn(3, 300) == 3
				&& HamonLayout.fillColumn(150, 300) == 3 && HamonLayout.fillColumn(296, 300) == 3, "a long fill repeats column 3");
		check(HamonLayout.fillColumn(297, 300) == 189 && HamonLayout.fillColumn(299, 300) == 191, "and ends as the strip");
		check(HamonLayout.fillPixels(103, 0.5F) == 51 && HamonLayout.fillPixels(103, 2F) == 101
				&& HamonLayout.fillPixels(103, -1F) == 0, "fill pixels stay in the bar");
	}

	// the files the kit draws and the credit
	private static void kitFiles() {
		for (String name : new String[] {"quilt", "spots", "stars", "stripes", "rain", "tiles", "waves", "leather", "cloth",
				"stone", "slate", "jade"}) {
			BufferedImage tile = image(ASSETS.resolve("textures/gui/hamon_kit/pattern/" + name + ".png"));
			check(tile.getWidth() == 16 && tile.getHeight() == 16, name + " is 16 x 16");
			for (int argb : tile.getRGB(0, 0, 16, 16, null, 0, 16)) {
				check(argb >>> 24 == 255 && HamonColors.red(argb) == HamonColors.green(argb)
						&& HamonColors.green(argb) == HamonColors.blue(argb), name + " is opaque grey");
			}
		}
		BufferedImage fill = image(ASSETS.resolve("textures/gui/hamon_kit/bar_fill.png"));
		check(fill.getWidth() == HamonLayout.FILL_WIDTH && fill.getHeight() == 2 * HamonLayout.FILL_HEIGHT, "bar fill size");
		BufferedImage hover = image(ASSETS.resolve("textures/gui/hamon_kit/slot_hover.png"));
		BufferedImage slots = image(ASSETS.resolve("textures/gui/hamon_window_2.png"));
		for (int y = 0; y < 26; y++) {
			for (int x = 0; x < 26; x++) {
				int ring = hover.getRGB(x, y);
				check(ring >>> 24 == slots.getRGB(26 + x, y) >>> 24, "the hover ring keeps hamon_window_2's alpha");
				check(ring >>> 24 == 0 || (ring & 0xFFFFFF) == 0xFFFFFF, "the hover ring is white");
			}
		}
		String credit = read(Path.of("ASSET_SOURCES.md"));
		for (String token : new String[] {"textures/gui/hamon_kit/", "textures/gui/vanilla/screen_tabs.png",
				"textures/gui/hamon_window.png", "textures/gui/hamon_window_2.png", "textures/gui/advancements/jojo.png"}) {
			check(credit.contains(token), "ASSET_SOURCES.md credits " + token);
		}
		String resources = read(Path.of("src/main/java/rotp/core/client/ModClientResources.java"));
		check(resources.contains("event.registerReloadListener(HamonThemes.RELOAD);"), "themes reload with the resources");
	}

	// the search box's red cross, 8 x 7 and 12 in from its right, with the text 2 short of it; the list's bar measured as
	// the paper list measures its clicks
	private static void searchAndList() {
		check(HamonSearchField.onClear(10, 20, 100, 20, 98, 26) && HamonSearchField.onClear(10, 20, 100, 20, 105.9, 32.9),
				"the cross covers 98..105 x 26..32 of a box at 10, 20, 100 x 20");
		check(!HamonSearchField.onClear(10, 20, 100, 20, 97.9, 26) && !HamonSearchField.onClear(10, 20, 100, 20, 106, 26)
				&& !HamonSearchField.onClear(10, 20, 100, 20, 98, 25.9) && !HamonSearchField.onClear(10, 20, 100, 20, 98, 33),
				"the cross ends where it is drawn");
		check(HamonSearchField.textWidth(100) == 82 && 4 + HamonSearchField.textWidth(100) + 2 == 100 - 12,
				"the text stops 2 short of the cross");
		check(HamonSearchField.textWidth(10) == 1, "a box too small still has a text width");
		String list = read(Path.of("src/main/java/rotp/core/client/ui/hamonkit/HamonList.java")).replaceAll("\\s+", "");
		String paper = read(Path.of("src/main/java/rotp/core/config/client/screen/PaperList.java")).replaceAll("\\s+", "");
		String thumb = "Math.min(ScrollPaging.thumb(height,height,getMaxPosition(),MIN_THUMB),height-4)";
		check(list.contains(thumb) && paper.contains(thumb) && list.contains("MIN_THUMB=18;") && paper.contains("MIN_THUMB=18;"),
				"the Hamon bar's thumb is the one the paper list's clicks measure");
		check(list.contains("ScrollPaging.thumbTop(height,thumb,getScrollAmount(),maxScroll)")
				&& list.contains("HamonWindow.scrollBar(graphics,theme.get(),getScrollbarPosition(),getY(),height,thumbY,thumb);")
				&& !list.contains("PaperUi"), "the bar is the theme's, where the paper list takes its clicks, without paper shade");
	}

	// the locked slot is 1.16's padlock on the closed slot of hamon_window_2.png, tinted as the closed one is
	private static void lockedSlot() {
		check(HamonWindow.Slot.CLOSED.u == 0 && HamonWindow.Slot.CLOSED.v == 0 && HamonWindow.Slot.OPEN.u == 0
				&& HamonWindow.Slot.OPEN.v == 26 && HamonWindow.Slot.CHOSEN.u == 0 && HamonWindow.Slot.CHOSEN.v == 52,
				"the three slots stay where they were");
		check(HamonWindow.Slot.LOCKED.u == 52 && HamonWindow.Slot.LOCKED.v == 0, "the locked slot is at u 52, v 0");
		BufferedImage slots = image(ASSETS.resolve("textures/gui/hamon_window_2.png"));
		int lock = 0;
		for (int y = 0; y < HamonLayout.SLOT; y++) {
			for (int x = 0; x < HamonLayout.SLOT; x++) {
				int closed = slots.getRGB(x, y);
				int locked = slots.getRGB(52 + x, y);
				check(closed >>> 24 == locked >>> 24, "the locked slot has the closed one's shape");
				if (locked != closed) {
					lock++;
					check(HamonColors.red(locked) == HamonColors.green(locked)
							&& HamonColors.green(locked) == HamonColors.blue(locked), "the padlock is grey, for the frame's tint");
				}
			}
		}
		check(lock >= 30, "a padlock is drawn on it: " + lock + " pixels");
		String window = read(Path.of("src/main/java/rotp/core/client/ui/hamonkit/HamonWindow.java")).replaceAll("\\s+", "");
		check(window.contains("if(slot!=Slot.CHOSEN){color(graphics,theme.frame());}")
				&& window.contains("graphics.blit(HamonKitTextures.SLOTS,x,y,slot.u,slot.v,HamonLayout.SLOT,HamonLayout.SLOT);"),
				"a slot is drawn from its own u and v; all but the gold one in the frame's colour");
	}

	// a Hamon window's tab tooltip: vanilla's dark one, the name in its white and the paper's dark inks made light
	private static void tabTooltip() {
		Component name = Component.literal("Techniques");
		Component dark = Component.literal("dark").withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY);
		Component black = Component.literal("black").withStyle(ChatFormatting.BLACK);
		Component gold = Component.literal("gold").withStyle(ChatFormatting.GOLD);
		List<Component> seen = new ArrayList<>();
		List<String> calls = new ArrayList<>();
		List<String> lines = JojoMenuTabTooltips.vanillaLines(name, List.of(dark, black, gold), (line, width) -> {
			seen.add(line);
			calls.add(line.getString() + "@" + width);
			return List.of(line.getString());
		});
		check(lines.equals(List.of("Techniques", "dark", "black", "gold")), "the lines: " + lines);
		check(calls.equals(List.of("Techniques@170", "dark@100", "black@100", "gold@100")), "split as the paper's: " + calls);
		check(seen.get(0).getStyle().getColor() == null, "the name in the tooltip's own white, not the paper's black");
		check(TextColor.fromLegacyFormat(ChatFormatting.GRAY).equals(seen.get(1).getStyle().getColor())
				&& seen.get(1).getStyle().isItalic(), "the paper's dark grey as 1.16's italic grey");
		check(TextColor.fromLegacyFormat(ChatFormatting.WHITE).equals(seen.get(2).getStyle().getColor()), "black as white");
		check(seen.get(3) == gold, "any other line as it is");
		check(TextColor.fromLegacyFormat(ChatFormatting.DARK_GRAY).equals(dark.getStyle().getColor()),
				"the tab's own line is not restyled");
		String screen = read(Path.of("src/main/java/rotp/core/client/ui/screen_jojomenu/IJojoMenuScreen.java")).replaceAll("\\s+", "");
		check(screen.contains("List<Component>extraLines=paper&&ClassicLook.on()?List.of():tab.getTooltipExtraLines();")
				&& screen.contains("BiFunction<Component,Integer,List<FormattedCharSequence>>wrap=(text,width)->CjkText.split(font,text,width);")
				&& screen.contains("List<FormattedCharSequence>lines=paper?JojoMenuTabTooltips.lines(name,extraLines,wrap)"
				+ ":JojoMenuTabTooltips.vanillaLines(name,extraLines,wrap);")
				&& screen.contains("if(paper){TooltipParams.set(TooltipParams.paperStyle());}"),
				"off the paper the tab tooltip takes the dark tooltip's lines and no paper style");
		check(screen.contains("defaultvoidrenderHamonTabTooltip(GuiGraphicsguiGraphics,Screenscreen,intmouseX,intmouseY){"
				+ "renderTabTooltip(guiGraphics,screen,mouseX,mouseY,false);}"), "a kit window's tab tooltip is the dark one");
	}

	// L1 A13: the hover ring's fill goes on the slot, under the model, face or words it holds; drawn after them, or before
	// them but moved in front, it washed dark creatures out
	private static void ringUnderContent() {
		String[] content = {"LifeformSlotIcon.render(", "PlayerFaceRenderer.draw(", "renderItem(", "renderModel(",
				"StandHead.render(", "drawIcon(", "drawString(", "HamonWindow.text(", "translate("};
		int rings = 0;
		try (var files = Files.walk(Path.of("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
				String source = read(file);
				for (String call : new String[] {"HamonWindow.slotHover(", "HamonWindow.slotRing("}) {
					for (int at = source.indexOf(call); at >= 0; at = source.indexOf(call, at + 1)) {
						rings++;
						int slot = source.lastIndexOf("HamonWindow.slot(", at);
						check(slot >= 0, file.getFileName() + ": a ring with no slot before it");
						String between = source.substring(slot, at);
						for (String drawn : content) {
							check(!between.contains(drawn), file.getFileName() + " draws " + drawn + " between a slot and its"
									+ " ring at " + source.substring(0, at).split("\n", -1).length);
						}
					}
				}
			}
		}
		catch (IOException e) {
			throw new AssertionError("src/main/java", e);
		}
		check(rings >= 6, "the rings of Choose Lifeform, the lifeform list and the follower roster are seen: " + rings);
	}

	// slots under headings at 28, one strip under its owner's row pushing the rows below down, the arrow keys as 1.16's
	// grid moved, the pointer's cell, and the scroll that brings a cell into view
	private static void slotGrid() {
		int[] groups = {12, 5};
		HamonSlotGrid closed = HamonSlotGrid.of(groups, 12, 10, 28, 28, 26, null, 10);
		check(closed.height() == 108 && closed.rows() == 3 && closed.items() == 17 && closed.cells() == 17
				&& closed.headingY(1) == 68 && !closed.stripOpen() && closed.stripTop() == -1, "two groups in three rows");
		check(closed.y(closed.cell(HamonSlotGrid.Kind.ITEM, 10)) == 40 && closed.x(closed.cell(HamonSlotGrid.Kind.ITEM, 11)) == 28
				&& closed.y(closed.cell(HamonSlotGrid.Kind.ITEM, 12)) == 80, "row by row, the next group under its heading");
		HamonSlotGrid cat = HamonSlotGrid.of(groups, 12, 10, 28, 28, 26, new HamonSlotGrid.Strip(3, 11, 2), 10);
		int lead = cat.cell(HamonSlotGrid.Kind.LEAD, 0);
		int first = cat.cell(HamonSlotGrid.Kind.STRIP, 0);
		int eighth = cat.cell(HamonSlotGrid.Kind.STRIP, 7);
		int ninth = cat.cell(HamonSlotGrid.Kind.STRIP, 8);
		check(cat.stripTop() == 40 && cat.stripBottom() == 102
				&& cat.height() == closed.height() + 2 * 28 + 2 * HamonSlotGrid.STRIP_PAD, "the band under its owner's row");
		check(cat.x(lead) == 0 && cat.y(lead) == 43 && cat.width(lead) == 54, "the lead takes two cells first");
		check(cat.x(first) == 56 && cat.y(first) == 43 && cat.x(eighth) == 252 && cat.x(ninth) == 0 && cat.y(ninth) == 71,
				"the strip's slots after it, wrapping at the columns");
		check(cat.y(cat.cell(HamonSlotGrid.Kind.ITEM, 10)) == 102 && cat.headingY(1) == 130, "the rows under it move down");
		int owner = cat.cell(HamonSlotGrid.Kind.ITEM, 3);
		check(cat.move(owner, HamonSlotGrid.Move.DOWN, false) == cat.cell(HamonSlotGrid.Kind.STRIP, 1), "down into the strip");
		check(cat.move(first, HamonSlotGrid.Move.UP, false) == cat.cell(HamonSlotGrid.Kind.ITEM, 2), "up to the slot over it");
		check(cat.move(eighth, HamonSlotGrid.Move.RIGHT, false) == lead && cat.move(lead, HamonSlotGrid.Move.LEFT, false) == eighth,
				"left and right wrap round the row");
		check(cat.move(owner, HamonSlotGrid.Move.LEFT, true) == cat.cell(HamonSlotGrid.Kind.ITEM, 0)
				&& cat.move(owner, HamonSlotGrid.Move.RIGHT, true) == cat.cell(HamonSlotGrid.Kind.ITEM, 9), "Ctrl: the row's ends");
		int last = cat.cell(HamonSlotGrid.Kind.ITEM, 16);
		int top = cat.cell(HamonSlotGrid.Kind.ITEM, 0);
		check(cat.move(last, HamonSlotGrid.Move.DOWN, false) == cat.cell(HamonSlotGrid.Kind.ITEM, 4)
				&& cat.move(top, HamonSlotGrid.Move.UP, false) == cat.cell(HamonSlotGrid.Kind.ITEM, 12),
				"up and down wrap between the first and last rows, the column kept");
		check(cat.move(eighth, HamonSlotGrid.Move.UP, true) == cat.cell(HamonSlotGrid.Kind.ITEM, 9)
				&& cat.move(top, HamonSlotGrid.Move.DOWN, true) == cat.cell(HamonSlotGrid.Kind.ITEM, 12), "Ctrl: the grid's top and bottom");
		check(cat.move(-1, HamonSlotGrid.Move.RIGHT, false) == 0
				&& HamonSlotGrid.of(new int[0], 12, 10, 28, 28, 26, null, 10).move(-1, HamonSlotGrid.Move.DOWN, false) == -1,
				"the first key starts at the first cell; an empty grid has none");
		check(cat.at(61, 48, 28, 28) == first && cat.at(30, 50, 28, 28) == lead && cat.at(5, 40, 28, 28) == -1,
				"the pointer's cell; the band's room is no cell");
		check(cat.firstRowBelow(0) == 0 && cat.firstRowBelow(39) == 1 && cat.firstRowBelow(1000) == cat.rows(),
				"the first row in sight");
		HamonSlotGrid frog = HamonSlotGrid.of(groups, 12, 10, 28, 28, 26, new HamonSlotGrid.Strip(3, 3, 0), 10);
		check(frog.cell(HamonSlotGrid.Kind.LEAD, 0) == -1 && frog.x(frog.cell(HamonSlotGrid.Kind.STRIP, 0)) == 0,
				"without a lead the slots start the strip");
		HamonSlotGrid list = HamonSlotGrid.of(groups, 12, 1, 28, 28, 26, new HamonSlotGrid.Strip(1, 3, 2), 10);
		check(list.stripTop() == 12 + 2 * 28 && list.x(list.cell(HamonSlotGrid.Kind.STRIP, 2)) == 4 * 28,
				"in a list the strip opens under its row, as wide as the grid");
		check(HamonSlotGrid.reveal(100, 126, 0, 80) == 46 && HamonSlotGrid.reveal(10, 36, 50, 80) == 10
				&& HamonSlotGrid.reveal(10, 36, 0, 80) == 0 && HamonSlotGrid.reveal(0, 200, 30, 80) == 0,
				"the scroll moves as little as it can");
		expectThrown(() -> HamonSlotGrid.of(groups, 12, 0, 28, 28, 26, null, 10), "a grid of no columns");
		expectThrown(() -> HamonSlotGrid.of(groups, 12, 10, 28, 28, 26, new HamonSlotGrid.Strip(3, 1, 10), 10),
				"a lead as wide as the strip");
	}

	// things grouped by the mod that adds them: Minecraft first, then by name; a namespace no mod has in title case
	private static void modGroups() {
		List<String> ids = List.of("rotp_pf12_fixture:unclassified", "minecraft:wolf", "jojo_ripples:coco_jumbo_turtle",
				"minecraft:cat", "alpha_mod:x", "zeta:y");
		List<ModGroups.Group<String>> groups = ModGroups.byMod(ids, SearchQuery::namespace,
				namespace -> namespace.equals("jojo_ripples") ? "Ripples of the Past" : ModGroups.title(namespace));
		check(groups.stream().map(ModGroups.Group::name).toList().equals(
				List.of("Minecraft", "Alpha Mod", "Ripples of the Past", "Rotp Pf12 Fixture", "Zeta")), "the groups' order: " + groups);
		check(groups.get(0).items().equals(List.of("minecraft:wolf", "minecraft:cat")), "a group keeps the order given");
		check(ModGroups.title("rotp_pf12_fixture").equals("Rotp Pf12 Fixture") && ModGroups.title("a.b-c/d").equals("A B C D")
				&& ModGroups.title("__").equals("__"), "words in title case");
		check(ModGroups.modName("rotp_sp").equals("Rotp Sp"), "outside a game a namespace is named in title case, never raw");
	}

	private static JsonObject gold() {
		try (Reader reader = Files.newBufferedReader(ASSETS.resolve("ui_themes/gold_experience.json"))) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
		catch (IOException e) {
			throw new AssertionError("ui_themes/gold_experience.json", e);
		}
	}

	private static HamonTheme twoh() {
		JsonObject json = JsonParser.parseString("{\"frame\": \"#E0DDD4\", \"inside\": \"#FFFFFF\", "
				+ "\"tile\": \"rotp_test:textures/gui/heaven.png\", \"highlight\": \"#E2B93B\", \"accent\": \"#E2B93B\", "
				+ "\"trim\": \"#D4AE3E\", \"text\": \"#34260F\", \"heading\": \"#A87A18\", \"grain\": \"metal\"}")
				.getAsJsonObject();
		HamonTheme.Spec spec = HamonTheme.spec(0xF3DB35, json);
		check(!spec.tinted(), "a tile is drawn as it is");
		return new HamonTheme(spec, heavenTile(), 16);
	}

	/** The concept's Over Heaven tile: platinum grain, two sheen streaks and two pale-gold sparkles. */
	private static int[] heavenTile() {
		int[] tile = new int[256];
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				int h = (x * 73 + y * 151 + x * y * 17) % 10;
				tile[y * 16 + x] = h == 0 ? 0xB0ADA4 : h < 3 ? 0xB8B5AC : h > 6 ? 0xCFCCC4 : 0xC4C1B9;
			}
		}
		for (int x = 2; x < 10; x++) {
			tile[6 * 16 + x] = 0xD3D0C7;
		}
		for (int x = 3; x < 8; x++) {
			tile[7 * 16 + x] = 0xB8B5AC;
		}
		for (int x = 8; x < 15; x++) {
			tile[13 * 16 + (x + 1) % 16] = 0xD3D0C7;
		}
		int[][] sparkles = {{10, 3, 0xD8B858}, {9, 3, 0xD2C088}, {11, 3, 0xD2C088}, {10, 2, 0xD2C088}, {10, 4, 0xD2C088},
				{8, 3, 0xCBC1A0}, {12, 3, 0xCBC1A0}, {10, 1, 0xCBC1A0}, {10, 5, 0xCBC1A0}, {3, 11, 0xD2C088},
				{2, 11, 0xCBC1A0}, {4, 11, 0xCBC1A0}, {3, 10, 0xCBC1A0}, {3, 12, 0xCBC1A0}};
		for (int[] sparkle : sparkles) {
			tile[sparkle[1] * 16 + sparkle[0]] = sparkle[2];
		}
		for (int i = 0; i < tile.length; i++) {
			tile[i] |= 0xFF000000;
		}
		return tile;
	}

	private static HamonTheme theme(HamonTheme.Spec spec) {
		Path tile = ASSETS.resolve(spec.tile().getPath());
		return new HamonTheme(spec, pixels(tile), 16);
	}

	private static int[] tones(int[] tile, boolean tinted, int inside) {
		return Arrays.stream(tile).map(p -> (tinted ? HamonColors.multiplied(p, inside) : p) & 0xFFFFFF)
				.distinct().toArray();
	}

	private static int[] pixels(Path path) {
		BufferedImage image = image(path);
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}

	private static BufferedImage image(Path path) {
		try {
			BufferedImage image = ImageIO.read(path.toFile());
			check(image != null, "no image at " + path);
			return image;
		}
		catch (IOException e) {
			throw new AssertionError(path.toString(), e);
		}
	}

	private static String read(Path path) {
		try {
			return Files.readString(path, StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new AssertionError(path.toString(), e);
		}
	}

	/** A source file without its white space and comments of one line. */
	private static String compact(String source) {
		return read(Path.of("src/main/java/rotp/core/" + source + ".java")).replaceAll("(?m)^\\s*//.*$", "").replaceAll("\\s+", "");
	}

	/** Runs {@code action} while the player's settings file says {@code style}. */
	private static void inStyle(UiStyle style, Runnable action) {
		try {
			Path settings = Files.createTempFile("ui-style", ".json");
			try {
				Files.writeString(settings, "{\"uiStyle\": \"" + style + "\"}");
				ClientModSettings.init(settings.toFile());
				action.run();
			}
			finally {
				Files.delete(settings);
			}
		}
		catch (IOException e) {
			throw new AssertionError("the settings file", e);
		}
	}

	private static void expectThrown(Runnable action, String what) {
		try {
			action.run();
		}
		catch (IllegalArgumentException e) {
			checks++;
			return;
		}
		throw new AssertionError(what + " was taken");
	}

	private static void pixel(int[] pixels, int x, int y, int expected, String what) {
		int actual = pixels[y * 256 + x];
		check(actual == expected, String.format("%s: %08X, expected %08X", what, actual, expected));
	}

	private static void hex(int actual, int expected, String what) {
		check(actual == expected, String.format("%s: #%06X, expected #%06X", what, actual, expected));
	}

	private static void close(double actual, double expected, String what) {
		check(Math.abs(actual - expected) < 1e-6, what + ": " + actual + ", expected " + expected);
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
