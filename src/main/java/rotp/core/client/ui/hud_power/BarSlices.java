package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a HUD bar texture of one length is drawn at another: its ends keep their pixels and only the middle stretches,
 * so the shading at both ends looks the same on a bar of any length.
 */
public final class BarSlices {
	/** One quad: {@code width} pixels from {@code x} along the bar, showing {@code uWidth} texels from {@code u}. */
	public record Slice(float x, float width, float u, float uWidth) {}

	private BarSlices() {}

	/**
	 * The quads that draw the part {@code from}..{@code to} (pixels along the bar) of a bar {@code length} long from a
	 * texture {@code textureLength} long whose first and last {@code end} texels must not stretch.
	 */
	public static List<Slice> of(float length, float textureLength, float end, float from, float to) {
		List<Slice> slices = new ArrayList<>(3);
		float start = Math.max(0, from);
		float stop = Math.min(length, to);
		if (length <= 0 || stop <= start) {
			return slices;
		}
		if (length < 2 * end) {
			add(slices, start, stop, length, textureLength, end);
			return slices;
		}
		float middle = Math.max(start, Math.min(stop, end));
		float last = Math.max(middle, Math.min(stop, length - end));
		add(slices, start, middle, length, textureLength, end);
		add(slices, middle, last, length, textureLength, end);
		add(slices, last, stop, length, textureLength, end);
		return slices;
	}

	private static void add(List<Slice> slices, float from, float to, float length, float textureLength, float end) {
		if (to > from) {
			float u = u(from, length, textureLength, end);
			slices.add(new Slice(from, to - from, u, u(to, length, textureLength, end) - u));
		}
	}

	/** The texel shown at {@code position} pixels along the bar. */
	public static float u(float position, float length, float textureLength, float end) {
		if (length < 2 * end) {
			return position * textureLength / length;
		}
		if (position <= end) {
			return position;
		}
		if (position >= length - end) {
			return textureLength - (length - position);
		}
		return end + (position - end) * (textureLength - 2 * end) / (length - 2 * end);
	}

	/**
	 * Where a fill of {@code fill} (0..1) ends on a bar {@code length} long: the HUD bars fill the pixels between their
	 * one-pixel ends ({@link Bars} draws {@code (length - 2) * fill + 1} of the fill texture), and a full bar shows the
	 * fill's own right end too.
	 */
	public static float fillEnd(float length, float fill) {
		if (fill <= 0) {
			return 0;
		}
		if (fill >= 1) {
			return length;
		}
		return 1 + (length - 2) * fill;
	}
}
