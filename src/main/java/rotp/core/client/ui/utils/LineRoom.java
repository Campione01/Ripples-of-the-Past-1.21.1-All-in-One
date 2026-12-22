package rotp.core.client.ui.utils;

import java.util.List;
import java.util.function.IntFunction;

/**
 * Where the lines of a wrapped text stand when a line holds a glyph taller than a line, as the large mouse icons of a
 * skill's controls (16 px in a 9 px line): that line gets the room its glyph reaches above and below the text, so the
 * glyph covers no other line's text; over the first line and under the last the box's own margin gives what it can. No
 * client classes here, so a smoke test can load it.
 */
public final class LineRoom {
	private LineRoom() {}

	/**
	 * Each line's text top under the top of the first line's room, and last the height of all the rooms. {@code reach}
	 * gives how far a code point's glyph reaches from its line's text top, {top, bottom}, or null for a letter;
	 * {@code margin} is the box's room over its first line and under its last.
	 */
	public static int[] textTops(List<int[]> lines, IntFunction<float[]> reach, int lineHeight, int margin) {
		int[] tops = new int[lines.size() + 1];
		int y = 0;
		for (int i = 0; i < lines.size(); i++) {
			float above = 0;
			float below = lineHeight;
			for (int codePoint : lines.get(i)) {
				float[] glyph = reach.apply(codePoint);
				if (glyph != null && glyph[1] - glyph[0] > lineHeight) {
					above = Math.min(above, glyph[0]);
					below = Math.max(below, glyph[1]);
				}
			}
			y += Math.max(0, (int) Math.ceil(-above) - (i == 0 ? margin : 0));
			tops[i] = y;
			y += lineHeight + Math.max(0, (int) Math.ceil(below) - lineHeight - (i + 1 == lines.size() ? margin : 0));
		}
		tops[lines.size()] = y;
		return tops;
	}
}
