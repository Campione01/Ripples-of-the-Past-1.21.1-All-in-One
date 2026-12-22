package rotp.core.client.ui.hud_power;

import java.io.StringReader;
import java.util.List;

/**
 * The bars and rows of a HUD look are drawn by its table alone (LookAtlas, LookBars): the shaft for the screen, the fill cut at
 * the value, the ends in the bar's state, a row of any number of slots. Drawn here from a made up picture whose every texel is
 * its own place, so that each pixel says where it came from. Run by HudBarsSmokeTest.
 */
public final class LookBarsSmokeTest {
	private static final int WIDTH = 40;
	private static final int HEIGHT = 40;
	private static final String TABLE = """
			{"width": 40, "height": 40,
			 "pieces": {
			  "start": {"u": 34, "v": 0, "width": 3, "height": 5, "x": -2, "y": -1, "states": 4},
			  "end": {"u": 37, "v": 0, "width": 2, "height": 5, "x": 0, "y": 0, "states": 4},
			  "slot": {"u": 0, "v": 30, "width": 6, "height": 6},
			  "row": {"u": 7, "v": 30, "width": 14, "height": 6}},
			 "strips": {
			  "rails": {"v": 0, "rows": 2, "states": 4},
			  "ground": {"v": 8, "rows": 3}, "locked": {"v": 11, "rows": 3}, "ghost": {"v": 14, "rows": 3},
			  "fill": {"v": 17, "rows": 3}, "edge": {"v": 20, "rows": 3}, "shade": {"v": 23, "rows": 3}},
			 "sizes": {"thin": {"y": 1, "rails": 1, "rows": 3, "slant": %SLANT%, "cells": 2, "shimmer_width": 2, "sheen_width": 1,
			  "shafts": [{"length": 20, "u": 0, "from_screen_width": 640}, {"length": 12, "u": 21, "from_screen_width": 0}],
			  "rail_strip": "rails", "ground": "ground", "ground_locked": "locked", "ghost": "ghost", "shade": "shade"}},
			 "bars": {"test": {"size": "thin", "fill": "%FILL%", "edge": "edge", "start": "start", "end": "end"}},
			 "row": {"piece": "row", "alone": "slot", "first": 5, "step": 4}}
			""";
	/** Where the bar's shaft starts on the canvas of the test. */
	private static final int X = 4;
	private static final int Y = 3;

	private LookBarsSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Look bars smoke test passed");
	}

	public static void run() {
		LookAtlas atlas = atlas("0", "fill");
		verifyFill(atlas, 640, 20, 0);
		verifyFill(atlas, 480, 12, 21);
		verifySlant();
		verifyStates(atlas);
		verifyRows(atlas);
		verifyWrongTable();
	}

	private static LookAtlas atlas(String slant, String fill) {
		return LookAtlas.read(new StringReader(TABLE.replace("%SLANT%", slant).replace("%FILL%", fill)), "the test");
	}

	private static int[][] draw(LookAtlas atlas, int screenWidth, BarLook look) {
		int[][] canvas = new int[12][30];
		LookBars.paint((x, y, width, height, u, v, uWidth, vHeight, tint) -> {
			for (int row = 0; row < Math.round(height); row++) {
				for (int column = 0; column < Math.round(width); column++) {
					canvas[Math.round(y) + row][Math.round(x) + column] =
							texel((int) (u + (uWidth == 0 ? 0 : column)), (int) (v + (vHeight == 0 ? 0 : row)));
				}
			}
		}, atlas, X, Y, atlas.bar("test"), screenWidth, look);
		return canvas;
	}

	private static int texel(int u, int v) {
		HudBarsSmokeTest.require(u >= 0 && u < WIDTH && v >= 0 && v < HEIGHT, "a look's bar draws outside its picture: " + u + ", " + v);
		return v * 100 + u + 1;
	}

	private static void verifyFill(LookAtlas atlas, int screenWidth, int length, int u) {
		int[][] canvas = draw(atlas, screenWidth, new BarLook(null, 0.5F));
		int top = Y + 1;
		for (int column = 2; column < length; column++) {
			int filled = length / 2;
			int strip = column < filled - 1 ? 17 : column == filled - 1 ? 20 : column == filled ? 23 : 8;
			for (int row = 0; row < 3; row++) {
				HudBarsSmokeTest.require(canvas[top + 1 + row][X + column] == texel(u + column, strip + row),
						"half full at " + screenWidth + ": column " + column + ", row " + row + " is " + canvas[top + 1 + row][X + column]);
			}
			HudBarsSmokeTest.require(canvas[top][X + column] == texel(u + column, 0) && canvas[top + 4][X + column] == texel(u + column, 1),
					"the rails lie over and under the fill at column " + column);
		}
		HudBarsSmokeTest.require(canvas[top][X + length] == texel(37, 0) && canvas[top - 1][X - 2] == texel(34, 0),
				"the ends sit where the table puts them, at " + screenWidth);
	}

	private static void verifySlant() {
		int[][] canvas = draw(atlas("1", "fill"), 640, new BarLook(null, 0.5F));
		for (int row = 0; row < 3; row++) {
			int end = X + 10 + 1 - row;
			int y = Y + 2 + row;
			HudBarsSmokeTest.require(canvas[y][end - 1] == texel(end - 1 - X, 20 + row) && canvas[y][end] == texel(end - X, 23 + row),
					"each row of a slanted fill ends a pixel left of the one above it: row " + row);
		}
	}

	private static void verifyStates(LookAtlas atlas) {
		int[][] locked = draw(atlas, 640, new BarLook(null, 0.5F).locked(true));
		HudBarsSmokeTest.require(locked[Y + 2][X + 5] == texel(5, 11) && locked[Y + 1][X + 20] == texel(37, 15) && locked[Y + 1][X + 5] == texel(5, 6),
				"a locked bar has its own ground, rails and ends, and no fill");
		int[][] alert = draw(atlas, 640, new BarLook(null, 0.5F).alert(1));
		HudBarsSmokeTest.require(alert[Y + 1][X + 20] == texel(37, 5) && alert[Y + 1][X + 5] == texel(5, 2), "the alarm lies over rails and ends");
	}

	private static void verifyRows(LookAtlas atlas) {
		for (int slots = 1; slots <= 10; slots++) {
			int at = 0;
			List<LookAtlas.Cut> cuts = atlas.rowCuts(slots);
			for (LookAtlas.Cut cut : cuts) {
				HudBarsSmokeTest.require(cut.x() == at && cut.width() > 0, slots + " slots: the cuts leave a gap at " + at);
				at += cut.width();
			}
			HudBarsSmokeTest.require(cuts.size() == slots && at == atlas.rowWidth(slots) && at == 6 + (slots - 1) * 4,
					slots + " slots are " + at + " pixels wide in " + cuts.size() + " cuts");
		}
	}

	private static void verifyWrongTable() {
		String said = "nothing";
		try {
			atlas("0", "gone");
		}
		catch (IllegalStateException e) {
			said = e.getMessage();
		}
		HudBarsSmokeTest.require(said.contains("the test") && said.contains("no strip gone"), "a table that names a missing strip says so: " + said);
	}
}
