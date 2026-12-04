package rotp.core.client.ui.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** {@link Font#split} with the line breaks of {@link CjkWrap}: what a text box of Chinese text wraps with. */
public final class CjkText {
	private CjkText() {}

	public static List<FormattedCharSequence> split(Font font, FormattedText text, int maxWidth) {
		List<Integer> points = new ArrayList<>();
		List<Style> styles = new ArrayList<>();
		text.visit((style, string) -> {
			string.codePoints().forEach(point -> {
				points.add(point);
				styles.add(style);
			});
			return Optional.empty();
		}, Style.EMPTY);
		int[] codePoints = points.stream().mapToInt(Integer::intValue).toArray();
		int[] widths = new int[codePoints.length];
		for (int i = 0; i < codePoints.length; i++) {
			widths[i] = (int) Math.ceil(font.getSplitter().stringWidth(FormattedText.of(new String(Character.toChars(codePoints[i])), styles.get(i))));
		}
		List<FormattedCharSequence> lines = new ArrayList<>();
		for (int[] range : CjkWrap.lines(codePoints, index -> widths[index], maxWidth)) {
			List<FormattedCharSequence> pieces = new ArrayList<>();
			int runStart = range[0];
			for (int i = range[0]; i <= range[1]; i++) {
				if (i == range[1] || !styles.get(i).equals(styles.get(runStart))) {
					if (i > runStart) {
						pieces.add(FormattedCharSequence.forward(new String(codePoints, runStart, i - runStart), styles.get(runStart)));
					}
					runStart = i;
				}
			}
			lines.add(FormattedCharSequence.composite(pieces));
		}
		return lines;
	}
}
