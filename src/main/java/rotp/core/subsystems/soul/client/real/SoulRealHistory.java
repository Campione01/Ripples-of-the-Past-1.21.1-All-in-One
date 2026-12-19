package rotp.core.subsystems.soul.client.real;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Which souls the last frame the pass drew held, slot by slot, so that the time blend takes the last frame's result only
 * into the frame right after it with the same souls in the same slots. Held by UUID, never by entity: an entity kept
 * here would keep its level alive after the player left it. No GL and no Minecraft class here, for the tests.
 */
final class SoulRealHistory {
	private final List<UUID> souls = new ArrayList<>();
	private int frame;
	private boolean held;

	/** The last frame's result may be blended into {@code frame}, drawn with {@code now}. */
	boolean continues(List<UUID> now, int frame) {
		return held && this.frame == frame - 1 && souls.equals(now);
	}

	/** {@code frame} was drawn with {@code now}. */
	void drawn(List<UUID> now, int frame) {
		souls.clear();
		souls.addAll(now);
		this.frame = frame;
		held = true;
	}

	/** The last frame's result is of no more use: new targets, a coarser or finer step, a reload, leaving the world. */
	void forget() {
		souls.clear();
		held = false;
	}

	/** Souls held. */
	int size() {
		return souls.size();
	}
}
