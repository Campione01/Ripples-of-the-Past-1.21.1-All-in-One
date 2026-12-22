package rotp.core.client.ui.hamonkit;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.resources.ResourceLocation;
import rotp.core.core.JojoMod;

/**
 * A Stand's look of the Hamon window: the frame's tint and grain, the inside's tile, the colour of the slot under the
 * mouse, the accent of bars and headings, and the text colours that read on that inside. Made from the skin's colour,
 * or from an override file {@code assets/<namespace>/ui_themes/<stand>.json} (keys frame, inside, pattern, tile,
 * highlight, accent, trim, text, heading, grain; a missing key is made from the skin's colour).
 */
public final class HamonTheme {
	/** The 1.16 inside, under its own quilt. */
	public static final int NEUTRAL_INSIDE = 0x4F5672;
	/** The text a light inside starts from: a dark warm brown. */
	public static final int DARK_TEXT = 0x34260F;
	/** The window title, as 1.16 drew it, which the frame must carry at 4.5:1. */
	public static final int TITLE = 0x404040;
	/** A skin colour with less saturation is grey: its window keeps the 1.16 look. */
	public static final double GREY_SATURATION = 0.12;
	public static final ResourceLocation QUILT_116 = JojoMod.resLoc("textures/gui/advancements/jojo.png");
	public static final String PATTERN_FOLDER = "textures/gui/hamon_kit/pattern/";
	public static final HamonGrain DEFAULT_GRAIN = HamonGrain.STONE;
	public static final String DEFAULT_PATTERN = "quilt";

	/**
	 * What a theme is made of. {@code tile} is drawn repeated over the inside, multiplied by {@code inside} when
	 * {@code tinted} (a grey pattern) or as it is.
	 */
	public record Spec(int frame, int inside, ResourceLocation tile, boolean tinted, int highlight, int accent,
			@Nullable Integer trim, @Nullable Integer text, @Nullable Integer heading, @Nullable HamonGrain grain) {

		Spec withFrame(int newFrame) {
			return new Spec(newFrame, inside, tile, tinted, highlight, accent, trim, text, heading, grain);
		}
	}

	/** The look of a window without a Stand, and of a Stand whose skin colour is grey: the 1.16 Hamon window. */
	public static final Spec NEUTRAL = new Spec(0xFFFFFF, NEUTRAL_INSIDE, QUILT_116, false, 0x55FF55, 0xFFFFFF,
			null, null, null, null);

	public static ResourceLocation pattern(String name) {
		return JojoMod.resLoc(PATTERN_FOLDER + name + ".png");
	}

	/**
	 * The look made from a skin colour: a muted frame of its hue, lifted until the title reads; a dark, desaturated
	 * inside of the same hue under {@code pattern}; the colour itself, bright, for the slot under the mouse and the accent.
	 */
	public static Spec derive(int skinColor, HamonGrain grain, ResourceLocation pattern) {
		double[] hsv = HamonColors.toHsv(skinColor);
		double h = hsv[0];
		double s = hsv[1];
		if (s < GREY_SATURATION) {
			return NEUTRAL;
		}
		double worst = grain.worst();
		double frameSat = 0.02 + 0.07 * Math.min(s, 1.0);
		int frame = HamonColors.hsv(h, frameSat, 0.93);
		while (HamonColors.contrastOnBody(TITLE, frame, worst) < 4.5 && frameSat > 0) {
			frameSat = Math.max(0, frameSat - 0.01);
			frame = HamonColors.hsv(h, frameSat, Math.min(1.0, 0.93 + (0.07 * s + 0.02 - frameSat)));
		}
		int inside = HamonColors.hsv(h, 0.16 + 0.14 * s, 0.37);
		int highlight = HamonColors.hsv(h, Math.min(0.75, Math.max(0.45, s)), 1.0);
		int accent = HamonColors.hsv(h, Math.min(s, 0.6), 1.0);
		return new Spec(frame, inside, pattern, true, highlight, accent, null, null, null, grain);
	}

	/** The frame moved toward white until the title reads at 4.5:1 on its darkest grained body pixel. */
	public static int lifted(int frame, @Nullable HamonGrain grain) {
		double worst = grain != null ? grain.worst() : 1.0;
		while (HamonColors.contrastOnBody(TITLE, frame, worst) < 4.5
				&& Math.min(HamonColors.red(frame), Math.min(HamonColors.green(frame), HamonColors.blue(frame))) < 255) {
			frame = HamonColors.rgb(towardWhite(HamonColors.red(frame)), towardWhite(HamonColors.green(frame)),
					towardWhite(HamonColors.blue(frame)));
		}
		return frame;
	}

	private static int towardWhite(int channel) {
		return Math.min(255, HamonColors.round(channel + (255 - channel) * 0.1 + 0.5));
	}

	/**
	 * The spec for a skin colour and its override file ({@code null} without one). The file's grain and pattern choose
	 * what the colour makes; its colours then replace the made ones.
	 */
	public static Spec spec(int skinColor, @Nullable JsonObject override) {
		if (override == null) {
			return derive(skinColor, DEFAULT_GRAIN, pattern(DEFAULT_PATTERN));
		}
		boolean grey = HamonColors.toHsv(skinColor)[1] < GREY_SATURATION;
		HamonGrain grain = grey ? null : DEFAULT_GRAIN;
		if (override.has("grain")) {
			String key = override.get("grain").getAsString().toLowerCase(Locale.ROOT);
			grain = key.equals("none") ? null : HamonGrain.byKey(key);
			if (grain == null && !key.equals("none")) {
				throw new IllegalArgumentException("unknown grain: " + key);
			}
		}
		ResourceLocation pattern = override.has("pattern") ? patternOrPath(override.get("pattern").getAsString())
				: pattern(DEFAULT_PATTERN);
		Spec spec = grey ? NEUTRAL : derive(skinColor, grain != null ? grain : DEFAULT_GRAIN, pattern);
		ResourceLocation tile = spec.tile();
		boolean tinted = spec.tinted();
		if (override.has("tile")) {
			tile = ResourceLocation.parse(override.get("tile").getAsString());
			tinted = false;
		}
		else if (override.has("pattern") || override.has("inside") && !tinted) {
			tile = pattern;
			tinted = true;
		}
		return new Spec(
				color(override, "frame", spec.frame()),
				color(override, "inside", spec.inside()),
				tile, tinted,
				color(override, "highlight", spec.highlight()),
				color(override, "accent", spec.accent()),
				optionalColor(override, "trim"),
				optionalColor(override, "text"),
				optionalColor(override, "heading"),
				grain);
	}

	private static ResourceLocation patternOrPath(String value) {
		return value.indexOf(':') >= 0 ? ResourceLocation.parse(value) : pattern(value);
	}

	private static int color(JsonObject json, String key, int fallback) {
		Integer value = optionalColor(json, key);
		return value != null ? value : fallback;
	}

	@Nullable
	private static Integer optionalColor(JsonObject json, String key) {
		JsonElement element = json.get(key);
		if (element == null || element.isJsonNull()) {
			return null;
		}
		String text = element.getAsString().trim();
		if (text.startsWith("#")) {
			text = text.substring(1);
		}
		if (text.length() != 6) {
			throw new IllegalArgumentException(key + " is not a #RRGGBB colour: " + element);
		}
		return Integer.parseInt(text, 16);
	}

	public final Spec spec;
	public final int tileWidth;
	public final int tileHeight;
	/** The most common colour of the inside, and whether the text on it is dark. */
	public final int main;
	public final boolean lightInside;
	/** Body text, quieter text, headings and the chosen name, and the three states. */
	public final int text;
	public final int soft;
	public final int heading;
	public final int good;
	public final int wait;
	public final int bad;
	/** White text with its shadow on a dark inside; dark text without one on a light inside. */
	public final boolean shadow;
	public final int selectionOutline;
	public final int selectionFill;
	/** The scroll bar's track. */
	public final int track;
	private final int[] tones;

	/**
	 * The theme of {@code spec}, whose tile is {@code tilePixels} (0xAARRGGBB, {@code tileWidth} per row): the frame
	 * lifted, then each text colour moved until it reads on every tone of the inside as drawn.
	 */
	public HamonTheme(Spec spec, int[] tilePixels, int tileWidth) {
		this.spec = spec.withFrame(lifted(spec.frame(), spec.grain()));
		this.tileWidth = tileWidth;
		this.tileHeight = tilePixels.length / tileWidth;
		Map<Integer, Integer> counts = new LinkedHashMap<>();
		for (int x = 0; x < tileWidth; x++) {
			for (int y = 0; y < tileHeight; y++) {
				int pixel = tilePixels[y * tileWidth + x];
				int tone = (spec.tinted() ? HamonColors.multiplied(pixel, spec.inside()) : pixel) & 0xFFFFFF;
				counts.merge(tone, 1, Integer::sum);
			}
		}
		int[] tones = counts.keySet().stream().mapToInt(Integer::intValue).toArray();
		this.tones = tones;
		int mainTone = tones[0];
		for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
			if (entry.getValue() > counts.get(mainTone)) {
				mainTone = entry.getKey();
			}
		}
		this.main = mainTone;
		// the side that can read best on every tone: a middling grey inside takes dark text (black reads 5.9:1 on #888888,
		// white 3.5:1), where white text and colours moved toward it could not reach 4.5:1
		this.lightInside = HamonColors.worstContrast(0x000000, tones) > HamonColors.worstContrast(0xFFFFFF, tones);
		int headingFrom = spec.heading() != null ? spec.heading() : spec.accent();
		if (lightInside) {
			this.text = HamonColors.reach(spec.text() != null ? spec.text() : DARK_TEXT, tones, 7.0, true);
			this.soft = HamonColors.reach(HamonColors.mixed(text, main, 0.6), tones, 4.5, true);
			this.heading = HamonColors.reach(headingFrom, tones, 4.5, true);
			this.good = HamonColors.reach(0x2E8B2E, tones, 4.5, true);
			this.wait = HamonColors.reach(0xB07000, tones, 4.5, true);
			this.bad = HamonColors.reach(0xC03030, tones, 4.5, true);
			this.shadow = false;
			this.selectionOutline = heading;
			this.selectionFill = HamonColors.scaled(main, 0.88);
			this.track = HamonColors.scaled(main, 0.45);
		}
		else {
			this.text = HamonColors.reach(spec.text() != null ? spec.text() : 0xFFFFFF, tones, 7.0, false);
			this.soft = HamonColors.reach(0xAAAAAA, tones, 4.5, false);
			this.heading = HamonColors.reach(headingFrom, tones, 4.5, false);
			this.good = HamonColors.reach(0x55FF55, tones, 4.5, false);
			this.wait = HamonColors.reach(0xFFAA00, tones, 4.5, false);
			this.bad = HamonColors.reach(0xFF5555, tones, 4.5, false);
			this.shadow = true;
			this.selectionOutline = 0x808080;
			this.selectionFill = 0x000000;
			this.track = 0x000000;
		}
	}

	public int frame() {
		return spec.frame();
	}

	/** Every tone of the inside as drawn, once each: what the text colours are made to read on. */
	public int[] tones() {
		return tones.clone();
	}

	/**
	 * {@code rgb} moved as this theme moves its own text colours (darker on a light inside, toward white on a dark one)
	 * until it has {@code need} against every tone of the inside, so an add-on's own colours read as the theme's do.
	 */
	public int readable(int rgb, double need) {
		return HamonColors.reach(rgb, tones, need, lightInside);
	}

	/** The bar's other fill, the part a choice would add: the accent lightened, or grey beside the 1.16 look's white. */
	public int partFill() {
		return spec.accent() == 0xFFFFFF ? 0x8C8C8C : HamonColors.lightened(spec.accent(), 0.45);
	}

	/** What the baked frame and tabs depend on, as a resource path part. */
	public String bakeKey() {
		return String.format(Locale.ROOT, "%06x_%s_%s", spec.frame(),
				spec.grain() != null ? spec.grain().key() : "none",
				spec.trim() != null ? String.format(Locale.ROOT, "%06x", spec.trim()) : "none");
	}
}
