package rotp.core.subsystems.outside;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerPlayer;

/** How often it is shown that something was kept from a player. What is kept from them is never limited by it. */
public final class OutsideShow {
	private static final int SPACING_TICKS = 20;
	/** Two that come closer than this belong to one stream, as from a function that runs each tick. */
	private static final int STREAM_GAP_TICKS = 10;
	private static final int STREAM_SPACING_TICKS = 200;

	private static final class Last {
		private long keptAt;
		private long shownAt;
	}

	// Server thread only.
	private static final Map<ServerPlayer, Last> LAST = new WeakHashMap<>();

	private OutsideShow() {}

	/** Called each time something is kept from them. */
	public static boolean mayShow(ServerPlayer player) {
		long now = player.server.getTickCount();
		Last last = LAST.get(player);
		if (last == null) {
			last = new Last();
			last.keptAt = now;
			last.shownAt = now;
			LAST.put(player, last);
			return true;
		}
		boolean stream = now - last.keptAt < STREAM_GAP_TICKS;
		last.keptAt = now;
		if (now - last.shownAt < (stream ? STREAM_SPACING_TICKS : SPACING_TICKS)) {
			return false;
		}
		last.shownAt = now;
		return true;
	}
}
