package rotp.core.client.hitfeel;

import java.util.HashMap;
import java.util.Map;

/**
 * The entities whose picture a hit holds (HitFeel), by entity id, on real time. A held entity keeps the model pose of the
 * frame before the hold (PreFrameEntityAnimCalc skips it) and is drawn at the moment of its first held frame
 * ({@link #partialTick}); where it stands goes on, so nothing jumps when the hold ends. Render thread only.
 */
public final class HitStop {
	private static final Map<Integer, Hold> HOLDS = new HashMap<>();
	private static long frameNanos;

	private HitStop() {}

	private static final class Hold {
		long endNanos;
		boolean captured;
		int tickCount;
		float partialTick;

		Hold(long endNanos) {
			this.endNanos = endNanos;
		}
	}

	/** Holds the entity's picture for this long from now; a hold already running ends at the later end of the two. */
	public static void hold(int entityId, long durationNanos, long nowNanos) {
		if (durationNanos <= 0) {
			return;
		}
		long end = nowNanos + durationNanos;
		Hold hold = HOLDS.get(entityId);
		if (hold == null || hold.endNanos <= nowNanos) {
			HOLDS.put(entityId, new Hold(end));
		}
		else {
			hold.endNanos = Math.max(hold.endNanos, end);
		}
	}

	/** Once per frame, before the entities are posed and drawn: every check of this frame reads this time. */
	public static void frame(long nowNanos) {
		frameNanos = nowNanos;
		if (!HOLDS.isEmpty()) {
			HOLDS.values().removeIf(hold -> hold.endNanos <= nowNanos);
		}
	}

	public static boolean holds(int entityId) {
		Hold hold = HOLDS.get(entityId);
		return hold != null && hold.endNanos > frameNanos;
	}

	/**
	 * The partial tick a held entity is drawn with: the moment of its first held frame (its tick count plus that frame's
	 * partial tick), within the tick it is in now. An entity that has ticked since is drawn at the start of its tick.
	 */
	public static float partialTick(int entityId, int tickCount, float partialTick) {
		Hold hold = HOLDS.get(entityId);
		if (hold == null || hold.endNanos <= frameNanos) {
			return partialTick;
		}
		if (!hold.captured) {
			hold.captured = true;
			hold.tickCount = tickCount;
			hold.partialTick = partialTick;
			return partialTick;
		}
		return Math.max(0.0F, Math.min(1.0F, hold.partialTick - (tickCount - hold.tickCount)));
	}

	public static boolean isEmpty() {
		return HOLDS.isEmpty();
	}

	public static void clear() {
		HOLDS.clear();
	}
}
