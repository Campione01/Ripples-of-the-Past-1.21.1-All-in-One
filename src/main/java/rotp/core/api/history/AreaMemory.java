package rotp.core.api.history;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;

/**
 * How much of the recent past of the place around a player is kept, for {@link AreaHistory#planMoment}.
 *
 * @param radiusBlocks how far to the sides a place may reach around the block they stand on, from 1 to
 *                     {@link AreaShape#MAX_RADIUS_BLOCKS}; how far up and down makes no difference
 * @param ticks        how far back it may go, from {@link #MIN_TICKS} to {@link #MAX_TICKS}
 */
public record AreaMemory(int radiusBlocks, int ticks) {
	public static final int MIN_TICKS = 20;
	public static final int MAX_TICKS = 1_200;

	/** Says around whom the past is kept. */
	@FunctionalInterface
	public interface Need {
		/**
		 * Asked for each player about once a second, on the server thread. Must not change the world. A need that throws
		 * is logged once and names nobody from then on.
		 *
		 * @return null if nobody can ask for the past of the place around this player
		 */
		@Nullable
		AreaMemory of(ServerPlayer player);
	}

	public AreaMemory {
		if (radiusBlocks < 1 || radiusBlocks > AreaShape.MAX_RADIUS_BLOCKS) {
			throw new IllegalArgumentException("radiusBlocks must be 1 to " + AreaShape.MAX_RADIUS_BLOCKS + ": " + radiusBlocks);
		}
		if (ticks < MIN_TICKS || ticks > MAX_TICKS) {
			throw new IllegalArgumentException("ticks must be " + MIN_TICKS + " to " + MAX_TICKS + ": " + ticks);
		}
	}

	/** Enough for both. */
	public AreaMemory and(AreaMemory other) {
		return new AreaMemory(Math.max(radiusBlocks, other.radiusBlocks), Math.max(ticks, other.ticks));
	}
}
