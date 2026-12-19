package rotp.core.client.ui.hamonkit;

/**
 * The themed frame and tabs as pixels (0xAARRGGBB rows): the 1.16 texture multiplied by the frame colour, its body pixels
 * grained, and on the window the dark and light inner line inlaid with the trim colour.
 */
public final class HamonBake {
	/** The body of hamon_window.png and screen_tabs.png, which the grain covers. */
	public static final int BODY = 0xFFC6C6C6;

	private HamonBake() {}

	static boolean isTrimDark(int argb) {
		return argb == 0xFF202020 || argb == 0xFF212121;
	}

	static boolean isTrimLight(int argb) {
		return argb == 0xFF919191 || argb == 0xFF949494;
	}

	/**
	 * hamon_window.png ({@code width} wide) with its window ({@link HamonLayout#SOURCE_WIDTH} x
	 * {@link HamonLayout#SOURCE_HEIGHT} at 0, 0 of its {@link HamonKitTextures#SIZE} square, as many times larger as a
	 * resource pack's file is) themed; the bar parts below it stay as they are.
	 */
	public static int[] window(int[] source, int width, HamonTheme theme) {
		int[] out = source.clone();
		int frame = theme.frame();
		HamonGrain grain = theme.spec.grain();
		Integer trim = theme.spec.trim();
		int dark = trim != null ? 0xFF000000 | HamonColors.scaled(trim, 0.55) : 0;
		int light = trim != null ? 0xFF000000 | trim : 0;
		int height = source.length / width;
		int windowWidth = Math.min(width, HamonLayout.SOURCE_WIDTH * width / HamonKitTextures.SIZE);
		int windowHeight = Math.min(height, HamonLayout.SOURCE_HEIGHT * height / HamonKitTextures.SIZE);
		for (int y = 0; y < windowHeight; y++) {
			for (int x = 0; x < windowWidth; x++) {
				int i = y * width + x;
				if (trim != null && isTrimDark(source[i])) {
					out[i] = dark;
				}
				else if (trim != null && isTrimLight(source[i])) {
					out[i] = light;
				}
				else {
					out[i] = themed(source[i], x, y, frame, grain);
				}
			}
		}
		return out;
	}

	/** screen_tabs.png ({@code width} wide) in the frame's colour and grain. */
	public static int[] tabs(int[] source, int width, HamonTheme theme) {
		int[] out = new int[source.length];
		for (int i = 0; i < source.length; i++) {
			out[i] = themed(source[i], i % width, i / width, theme.frame(), theme.spec.grain());
		}
		return out;
	}

	static int themed(int source, int x, int y, int frame, HamonGrain grain) {
		int pixel = HamonColors.multiplied(source, frame);
		if (grain != null && source == BODY) {
			double g = grain.at(x, y);
			pixel = 0xFF000000 | HamonColors.rgb(HamonColors.round(HamonColors.red(pixel) * g),
					HamonColors.round(HamonColors.green(pixel) * g), HamonColors.round(HamonColors.blue(pixel) * g));
		}
		return pixel;
	}
}
