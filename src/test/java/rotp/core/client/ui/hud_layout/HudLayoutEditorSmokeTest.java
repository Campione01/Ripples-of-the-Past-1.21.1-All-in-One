package rotp.core.client.ui.hud_layout;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * The layout editor's pure helpers: snapping a dragged box onto the screen's lines, the other elements and its own default
 * place, within a reach that follows the GUI scale; and undo and redo over whole copies of the layout.
 */
public final class HudLayoutEditorSmokeTest {
	private static int checks;

	private HudLayoutEditorSmokeTest() {}

	public static void main(String[] args) {
		thresholdFollowsTheGuiScale();
		snapping();
		history();
		System.out.println("HUD layout editor smoke test passed (" + checks + " checks).");
	}

	private static void thresholdFollowsTheGuiScale() {
		int[] expected = {12, 6, 4, 3, 3, 2};
		for (int g = 1; g <= 6; g++) {
			check(HudSnapping.threshold(g) == expected[g - 1], "threshold at G" + g + " is " + HudSnapping.threshold(g));
		}
		check(HudSnapping.threshold(0) == 12 && HudSnapping.threshold(12) == 2, "never under 2, a broken scale counts as 1");
	}

	private static HudSnapping.Result snap(HudBox box, List<HudBox> others, HudBox home) {
		return HudSnapping.snap(box, 640, 400, List.of(), others, home, 6);
	}

	private static void snapping() {
		HudSnapping.Result margin = snap(new HudBox(3, 100, 20, 10), List.of(), null);
		check(margin.box().x() == 2 && margin.guideX() == 2, "the 2 px margin wins over the edge 3 px away: " + margin);
		check(margin.box().y() == 100 && margin.guideY() == -1, "the other axis stays: " + margin);
		HudSnapping.Result marginEnd = snap(new HudBox(640 - 23, 100, 20, 10), List.of(), null);
		check(marginEnd.box().right() == 638 && marginEnd.guideX() == 637, "end on the right margin: " + marginEnd);
		HudSnapping.Result edge = snap(new HudBox(640 - 20, 100, 20, 10), List.of(), null);
		check(edge.box().right() == 640 && edge.guideX() == 639, "end on the right edge: " + edge);
		HudSnapping.Result centre = snap(new HudBox(320 - 10 + 4, 200 - 5 + 1, 20, 10), List.of(), null);
		check(centre.box().x() == 310 && centre.box().y() == 195, "centred on the screen's centre: " + centre);
		HudSnapping.Result far = snap(new HudBox(100, 100, 20, 10), List.of(), null);
		check(far.box().equals(new HudBox(100, 100, 20, 10)) && far.guideX() == -1 && far.guideY() == -1, "nothing near: no snap");

		HudBox other = new HudBox(200, 50, 30, 10);
		HudSnapping.Result beside = snap(new HudBox(233, 150, 20, 10), List.of(other), null);
		check(beside.box().x() == 231 && beside.guideX() == 230, "1 px right of another element: " + beside);
		HudSnapping.Result before = snap(new HudBox(176, 150, 20, 10), List.of(other), null);
		check(before.box().right() == 199 && before.guideX() == 199, "1 px left of another element: " + before);
		HudSnapping.Result aligned = snap(new HudBox(198, 150, 20, 10), List.of(other), null);
		check(aligned.box().x() == 200 && aligned.guideX() == 200, "near another's left edge: " + aligned);
		check(snap(new HudBox(201, 150, 20, 10), List.of(other), null).box().x() == 200, "left edges line up");

		HudBox home = new HudBox(150, 300, 20, 10);
		HudSnapping.Result back = snap(new HudBox(153, 304, 20, 10), List.of(), home);
		check(back.box().equals(home), "back onto its own default place: " + back);

		HudSnapping.Result kept = HudSnapping.snap(new HudBox(1, 1, 20, 10), 640, 400, List.of(), List.of(new HudBox(0, 0, 0, 0)),
				null, 6);
		check(kept.box().x() >= 0 && kept.box().y() >= 0, "never snapped off the screen: " + kept);
		HudSnapping.Result offscreen = HudSnapping.snap(new HudBox(5, 100, 20, 10), 640, 400, List.of(),
				List.of(new HudBox(0, 300, 4, 10)), null, 6);
		check(offscreen.box().x() >= 0, "a place left of the screen is not offered: " + offscreen);
	}

	private static Map<String, HudPlacement> layout(int dx) {
		Map<String, HudPlacement> layout = new TreeMap<>();
		layout.put("a:b", new HudPlacement(dx, 0, 1));
		return layout;
	}

	private static void history() {
		HudLayoutHistory history = new HudLayoutHistory();
		check(!history.canUndo() && !history.canRedo() && history.undo(layout(0)) == null && history.redo(layout(0)) == null,
				"nothing to undo or redo at first");
		Map<String, HudPlacement> first = layout(1);
		history.record(first);
		first.get("a:b").dx = 99;
		Map<String, HudPlacement> undone = history.undo(layout(2));
		check(undone != null && undone.get("a:b").dx == 1, "undo gives the layout as recorded, not as changed after");
		check(history.canRedo(), "what was undone can be redone");
		Map<String, HudPlacement> redone = history.redo(undone);
		check(redone != null && redone.get("a:b").dx == 2, "redo gives back the layout undo replaced");
		history.undo(redone);
		history.record(layout(5));
		check(!history.canRedo(), "a new change drops what could be redone");
		HudLayoutHistory full = new HudLayoutHistory();
		for (int i = 0; i < HudLayoutHistory.LIMIT + 25; i++) {
			full.record(layout(i));
		}
		int undos = 0;
		while (full.undo(layout(-1)) != null) {
			undos++;
		}
		check(undos == HudLayoutHistory.LIMIT, "the history keeps " + HudLayoutHistory.LIMIT + " steps, kept " + undos);
		Map<String, HudPlacement> original = layout(7);
		Map<String, HudPlacement> copy = HudLayoutHistory.copy(original);
		copy.get("a:b").dy = 40;
		check(original.get("a:b").dy == 0, "copies are deep");
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
