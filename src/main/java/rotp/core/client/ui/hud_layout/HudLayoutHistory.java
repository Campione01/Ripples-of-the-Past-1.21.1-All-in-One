package rotp.core.client.ui.hud_layout;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;

import javax.annotation.Nullable;

import rotp.core.config.client.ClientModSettings.HudPlacement;

/** The layout editor's undo and redo: whole copies of the layout, taken before each change, for the whole session. */
public final class HudLayoutHistory {
	public static final int LIMIT = 200;

	private final Deque<Map<String, HudPlacement>> undo = new ArrayDeque<>();
	private final Deque<Map<String, HudPlacement>> redo = new ArrayDeque<>();

	/** Before a change: the layout as it was. A new change drops what could be redone. */
	public void record(Map<String, HudPlacement> before) {
		undo.push(copy(before));
		while (undo.size() > LIMIT) {
			undo.removeLast();
		}
		redo.clear();
	}

	public boolean canUndo() {
		return !undo.isEmpty();
	}

	public boolean canRedo() {
		return !redo.isEmpty();
	}

	/** The layout before the last change, or null when there is none; {@code current} can then be redone. */
	@Nullable
	public Map<String, HudPlacement> undo(Map<String, HudPlacement> current) {
		if (undo.isEmpty()) {
			return null;
		}
		redo.push(copy(current));
		return undo.pop();
	}

	@Nullable
	public Map<String, HudPlacement> redo(Map<String, HudPlacement> current) {
		if (redo.isEmpty()) {
			return null;
		}
		undo.push(copy(current));
		return redo.pop();
	}

	public static Map<String, HudPlacement> copy(Map<String, HudPlacement> layout) {
		Map<String, HudPlacement> copy = new TreeMap<>();
		layout.forEach((id, placement) -> copy.put(id, placement.copy()));
		return copy;
	}
}
