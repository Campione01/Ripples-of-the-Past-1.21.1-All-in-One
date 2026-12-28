package rotp.core.client.ui.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Where a line of Chinese, Japanese or mixed text may end. A line breaks between Han characters and kana, but not inside a
 * number, a unit or an English word, not between a number and its unit, not inside an ordinal ({@code 第}, its number in digits
 * or Chinese numerals and the measure word after it, spaces between them or not: {@code 第 5 课}, {@code 第三次}, which goes down
 * whole when it does not fit), and not where the kinsoku rules forbid: no line starts with a closing mark
 * ({@code 』」）。，、！？；：…}) or ends with an opening one ({@code 『「（}). A mark that would be left
 * alone at the start of a line takes the character before it down with it. Spaces next to Han text are not places to break:
 * a line is filled to the edge and breaks there, not at an earlier space. No client classes here, so a smoke test can load it.
 */
public final class CjkWrap {
	private static final String NO_START = "』」）)】〉》〕］｝”’。，、．！？；：…‥％・ー々,.;:!?";
	private static final String NO_END = "『「（(【〈《〔［｛“‘";
	// the characters a number is not parted from
	private static final String UNITS = "秒格個个級级次下把倍點点分米天日%％";
	private static final int ORDINAL = '第';
	private static final String NUMERALS = "零〇一二三四五六七八九十百千万萬两兩";

	private CjkWrap() {}

	/** The lines of a text as [start, end) ranges of its code points; {@code widthOf} gives the width of the code point at an index. A newline ends a line and is in none. */
	public static List<int[]> lines(int[] codePoints, IntUnaryOperator widthOf, int maxWidth) {
		List<int[]> lines = new ArrayList<>();
		int start = 0;
		int count = codePoints.length;
		while (start <= count) {
			int paragraphEnd = start;
			while (paragraphEnd < count && codePoints[paragraphEnd] != '\n') {
				paragraphEnd++;
			}
			paragraph(codePoints, widthOf, Math.max(1, maxWidth), start, paragraphEnd, lines);
			start = paragraphEnd + 1;
		}
		return lines;
	}

	private static void paragraph(int[] c, IntUnaryOperator widthOf, int maxWidth, int from, int to, List<int[]> lines) {
		if (from >= to) {
			lines.add(new int[] { from, from });
			return;
		}
		int start = from;
		while (start < to) {
			int width = 0;
			int i = start;
			int lastBreak = -1;
			int end = to;
			while (i < to) {
				boolean allowed = i > start && allowedBreak(c, i, start);
				if (allowed) {
					lastBreak = i;
				}
				int w = widthOf.applyAsInt(i);
				if (width + w > maxWidth && i > start) {
					end = allowed ? i : lastBreak > start ? lastBreak : i;
					break;
				}
				width += w;
				i++;
			}
			lines.add(new int[] { start, end });
			start = end;
			// a space the line broke at starts nothing, after Chinese or after a word that filled the line
			while (start < to && c[start] == ' ' && end < to) {
				start++;
			}
		}
	}

	/** Whether a line may end before {@code c[i]}, the line starting at {@code lineStart}. */
	static boolean allowedBreak(int[] c, int i, int lineStart) {
		int before = c[i - 1];
		int next = c[i];
		if (NO_START.indexOf(next) >= 0 || NO_END.indexOf(before) >= 0 || insideOrdinal(c, i)) {
			return false;
		}
		if (next == ' ') {
			int after = i;
			while (after < c.length && c[after] == ' ') {
				after++;
			}
			// the spaces a line breaks at start nothing: what follows them must be able to start a line
			return !(after < c.length && NO_START.indexOf(c[after]) >= 0) && isCjk(before);
		}
		if (before == ' ') {
			boolean afterCjk = i - 2 >= lineStart ? isCjk(c[i - 2]) : true;
			return afterCjk || !isCjk(next);
		}
		boolean wordBefore = !isCjk(before);
		boolean wordNext = !isCjk(next);
		if (wordBefore && wordNext) {
			return false;
		}
		return !(Character.isDigit(before) && UNITS.indexOf(next) >= 0);
	}

	// whether c[i] is inside an ordinal that starts before it: only spaces and numerals lie between its 第 and c[i]
	private static boolean insideOrdinal(int[] c, int i) {
		int p = i - 1;
		while (p >= 0 && (c[p] == ' ' || isNumeral(c[p]))) {
			p--;
		}
		return p >= 0 && c[p] == ORDINAL && i < ordinalEnd(c, p);
	}

	/**
	 * Where the ordinal whose {@code 第} is at {@code p} ends: after its measure word, else after its number; just after the
	 * {@code 第} when no number follows it ({@code 门第}, {@code 落第}).
	 */
	static int ordinalEnd(int[] c, int p) {
		int j = p + 1;
		while (j < c.length && c[j] == ' ') {
			j++;
		}
		if (j >= c.length || !isNumeral(c[j])) {
			return p + 1;
		}
		while (j < c.length && isNumeral(c[j])) {
			j++;
		}
		int k = j;
		while (k < c.length && c[k] == ' ') {
			k++;
		}
		return k < c.length && Character.UnicodeScript.of(c[k]) == Character.UnicodeScript.HAN ? k + 1 : j;
	}

	private static boolean isNumeral(int cp) {
		return Character.isDigit(cp) || NUMERALS.indexOf(cp) >= 0;
	}

	public static boolean isCjk(int cp) {
		if (cp == ' ' || cp == '\n') {
			return false;
		}
		Character.UnicodeBlock block = Character.UnicodeBlock.of(cp);
		Character.UnicodeScript script = Character.UnicodeScript.of(cp);
		return script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
				|| script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL
				|| block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION
				|| block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS || block == Character.UnicodeBlock.GENERAL_PUNCTUATION;
	}
}
