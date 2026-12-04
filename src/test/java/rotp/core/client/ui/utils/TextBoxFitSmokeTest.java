package rotp.core.client.ui.utils;

import java.util.function.IntUnaryOperator;

/**
 * The skills screen's controls box (31 high) and description box (105 high) draw their text at its own size and scroll what
 * does not fit: a text drawn smaller loses the strokes of its glyphs (G6-D1), so no text is ever drawn below 1.
 */
public final class TextBoxFitSmokeTest {
	private static final int CONTROLS_HEIGHT = 31;
	private static final int DESC_HEIGHT = 105;
	private static final int LINE = 9;
	private static final int PADDING = 3;

	private TextBoxFitSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		require(TextBoxFit.SMALLEST_SCALE == 1.0F && TextBoxFit.SCALES.length == 1, "the only size is the text's own");
		for (int pixels : new int[] { 250, 340, 5000 }) {
			require(TextBoxFit.scaleToFit(text(pixels), 101, CONTROLS_HEIGHT, LINE, PADDING) == 1.0F,
					"a controls text of " + pixels + " pixels is drawn at full size, and scrolls if it does not fit");
		}
		require(!TextBoxFit.fitsWhole(4, 1.0F, CONTROLS_HEIGHT, LINE, PADDING),
				"four full-size lines do not fit the controls box, which scrolls");
		require(TextBoxFit.fitsWhole(11, 1.0F, DESC_HEIGHT, LINE, PADDING) && !TextBoxFit.fitsWhole(12, 1.0F, DESC_HEIGHT, LINE, PADDING),
				"the description box holds eleven full-size lines");
		require(TextBoxFit.scaleToFit(text(111 * 13), 111, DESC_HEIGHT, LINE, PADDING) == 1.0F,
				"a thirteen-line description is drawn at full size");
		for (int room = 20; room < 200; room += 7) {
			require(TextBoxFit.labelScale(room * 3, room) == 1.0F, "a label too wide for its room is cut or scrolled, not drawn smaller");
		}
		require(TextBoxFit.fitsWhole(0, 1.0F, CONTROLS_HEIGHT, LINE, PADDING), "an empty text fits");
	}

	// a text of the given width in pixels, split into full lines at a width
	private static IntUnaryOperator text(int pixels) {
		return width -> (pixels + width - 1) / width;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("TextBoxFitSmokeTest: " + message);
		}
	}
}
