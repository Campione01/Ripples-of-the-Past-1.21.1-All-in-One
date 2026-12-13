package rotp.core.client.ui.hamonkit;

/**
 * The colour arithmetic of the Hamon window kit on 0xRRGGBB ints: WCAG contrast, HSV, and the steps that move a colour
 * until it reads. Rounding is half to even, as the concept sheets were drawn.
 */
public final class HamonColors {
	private HamonColors() {}

	public static int red(int rgb) {
		return rgb >> 16 & 0xFF;
	}

	public static int green(int rgb) {
		return rgb >> 8 & 0xFF;
	}

	public static int blue(int rgb) {
		return rgb & 0xFF;
	}

	public static int rgb(int red, int green, int blue) {
		return clamp(red) << 16 | clamp(green) << 8 | clamp(blue);
	}

	static int clamp(int channel) {
		return channel < 0 ? 0 : Math.min(255, channel);
	}

	static int round(double value) {
		return (int) Math.rint(value);
	}

	private static double linear(int channel) {
		double c = channel / 255.0;
		return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	public static double luminance(int rgb) {
		return 0.2126 * linear(red(rgb)) + 0.7152 * linear(green(rgb)) + 0.0722 * linear(blue(rgb));
	}

	public static double contrast(int a, int b) {
		return contrast(luminance(a), luminance(b));
	}

	private static double contrast(double la, double lb) {
		return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
	}

	private static double linear(double channel) {
		double c = channel / 255;
		return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	/**
	 * The contrast of {@code text} on a frame tinted {@code frame} where the window's body pixel (198 grey) is darkest
	 * under its grain ({@code worst}, 1 without grain).
	 */
	public static double contrastOnBody(int text, int frame, double worst) {
		double r = red(frame) * 198 * worst / 255;
		double g = green(frame) * 198 * worst / 255;
		double b = blue(frame) * 198 * worst / 255;
		return contrast(luminance(text), 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b));
	}

	/** Hue, saturation and value, each 0 to 1. */
	public static double[] toHsv(int rgb) {
		double r = red(rgb) / 255.0;
		double g = green(rgb) / 255.0;
		double b = blue(rgb) / 255.0;
		double max = Math.max(r, Math.max(g, b));
		double min = Math.min(r, Math.min(g, b));
		if (max == min) {
			return new double[] {0, 0, max};
		}
		double range = max - min;
		double rc = (max - r) / range;
		double gc = (max - g) / range;
		double bc = (max - b) / range;
		double h = r == max ? bc - gc : g == max ? 2 + rc - bc : 4 + gc - rc;
		h /= 6;
		h -= Math.floor(h);
		return new double[] {h, range / max, max};
	}

	public static int hsv(double h, double s, double v) {
		s = Math.max(0, Math.min(1, s));
		v = Math.max(0, Math.min(1, v));
		double r;
		double g;
		double b;
		if (s == 0) {
			r = g = b = v;
		}
		else {
			int i = (int) (h * 6);
			double f = h * 6 - i;
			double p = v * (1 - s);
			double q = v * (1 - s * f);
			double t = v * (1 - s * (1 - f));
			switch (Math.floorMod(i, 6)) {
			case 0 -> { r = v; g = t; b = p; }
			case 1 -> { r = q; g = v; b = p; }
			case 2 -> { r = p; g = v; b = t; }
			case 3 -> { r = p; g = q; b = v; }
			case 4 -> { r = t; g = p; b = v; }
			default -> { r = v; g = p; b = q; }
			}
		}
		return rgb(round(r * 255), round(g * 255), round(b * 255));
	}

	/** Every channel times {@code factor}. */
	public static int scaled(int rgb, double factor) {
		return rgb(round(red(rgb) * factor), round(green(rgb) * factor), round(blue(rgb) * factor));
	}

	/** Every channel moved {@code share} of the way to white. */
	public static int lightened(int rgb, double share) {
		return rgb(round(red(rgb) + (255 - red(rgb)) * share), round(green(rgb) + (255 - green(rgb)) * share),
				round(blue(rgb) + (255 - blue(rgb)) * share));
	}

	/** {@code a} weighted {@code share}, {@code b} the rest. */
	public static int mixed(int a, int b, double share) {
		return rgb(round(red(a) * share + red(b) * (1 - share)), round(green(a) * share + green(b) * (1 - share)),
				round(blue(a) * share + blue(b) * (1 - share)));
	}

	/** Each channel of {@code image} times the tint's, rounded down, as a texture drawn in that colour is. */
	public static int multiplied(int argb, int tint) {
		return argb & 0xFF000000 | red(argb) * red(tint) / 255 << 16 | green(argb) * green(tint) / 255 << 8
				| blue(argb) * blue(tint) / 255;
	}

	public static double worstContrast(int color, int[] backgrounds) {
		double worst = Double.MAX_VALUE;
		for (int background : backgrounds) {
			worst = Math.min(worst, contrast(color, background));
		}
		return worst;
	}

	/**
	 * The colour moved toward black ({@code darker}) or white in steps of 2.5 % until it has {@code need} against every
	 * background, at most 40 steps.
	 */
	public static int reach(int color, int[] backgrounds, double need, boolean darker) {
		int out = color;
		for (int step = 1; step <= 40 && worstContrast(out, backgrounds) < need; step++) {
			out = darker ? scaled(color, 1 - 0.025 * step) : towardWhite(color, step);
		}
		return out;
	}

	private static int towardWhite(int rgb, int step) {
		return rgb(round(red(rgb) + (255 - red(rgb)) * 0.025 * step), round(green(rgb) + (255 - green(rgb)) * 0.025 * step),
				round(blue(rgb) + (255 - blue(rgb)) * 0.025 * step));
	}
}
