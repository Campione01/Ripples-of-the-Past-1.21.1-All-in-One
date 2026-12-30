package rotp.core.api.history;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * What a whole-world session is opened with.
 *
 * @param source              the ability it belongs to
 * @param owner               the player it belongs to, if any
 * @param closeOnOwnerLogout  the core closes it when that player logs out
 * @param keptSavedData       names of world saved data (as in the data folder, without ".dat") this session never
 *                            samples or rewinds: the opening add-on's own control records. A trailing "*" matches any
 *                            ending.
 * @param range               which chunks, with what stands in them, a rewind of this session puts back
 * @param square              the chunks of {@link Range#SQUARE}; null for every other range
 * @param survivesRewinds     whether somebody else's rewind leaves this mark standing
 */
public record WholeWorldRequest(
		ResourceLocation source,
		@Nullable UUID owner,
		boolean closeOnOwnerLogout,
		Set<String> keptSavedData,
		Range range,
		@Nullable Square square,
		boolean survivesRewinds) {

	/**
	 * How far a rewind reaches into the levels. Players, day time, weather, level attachments and world saved data
	 * belong to the world as a whole and go back under any but {@link #SQUARE}.
	 */
	public enum Range {
		/** Every chunk that was loaded at some time since the mark. */
		ALL_LOADED,
		/**
		 * Only chunks a player has had in his view at some time since the mark, the mark's tick included; nothing else
		 * is recorded. A chunk that was loaded with no player near (the spawn chunks, a forced chunk, a mod's chunk
		 * loader) is left as it is, with its blocks, block entities and entities. Once a player has it in view it is
		 * sampled, and from then on a rewind puts it back to what it held at that first sight, not at the mark.
		 */
		NEAR_PLAYERS,
		/**
		 * One {@link Square} of chunks and the players who were in it at some time since the mark
		 * ({@link WholeWorldSession#playersReached}); the rest of the world goes on. Such a player goes back whole, wherever
		 * he is by then. A creature or a thing that came in later goes back to where it crossed the border, or arrived.
		 *
		 * <p>It is not the world that is rewound, so nobody is told so: no {@code WorldRewindEvent}, and of a
		 * {@link HistoryParticipant} only {@link HistoryParticipant#captureAtMark} and
		 * {@link HistoryParticipant#afterPlayerRestored}. Day time, weather, level attachments and world saved data stay;
		 * the core keeps its records of Stands and discs true by itself. Whoever rewinds sets the day time if they want to
		 * and posts the {@link rotp.core.api.time.event.RewindAppliedEvent} for the square, right after the commit. A time
		 * stop keeps nobody out of it. Later marks of somebody who went back close unless they survive this rewind.</p>
		 *
		 * <p>Such a session does not count towards the server's limit of whole-world sessions, and the setting that turns
		 * the whole-world rewind off does not concern it; it shares their memory cap.</p>
		 */
		SQUARE
	}

	/** The chunks at most {@code chunkRadius} away from one of them, in one level. */
	public record Square(ResourceKey<Level> dimension, ChunkPos center, int chunkRadius) {
		public Square {
			Objects.requireNonNull(dimension, "dimension");
			Objects.requireNonNull(center, "center");
			if (chunkRadius < 0 || chunkRadius > RangedMarkRequest.MAX_CHUNK_RADIUS) {
				throw new IllegalArgumentException("chunkRadius must be in [0, " + RangedMarkRequest.MAX_CHUNK_RADIUS + "]");
			}
		}

		public boolean contains(ResourceKey<Level> level, ChunkPos chunk) {
			return dimension.equals(level) && center.getChessboardDistance(chunk) <= chunkRadius;
		}
	}

	public WholeWorldRequest {
		Objects.requireNonNull(source, "source");
		keptSavedData = Set.copyOf(Objects.requireNonNull(keptSavedData, "keptSavedData"));
		Objects.requireNonNull(range, "range");
		if ((range == Range.SQUARE) != (square != null)) {
			throw new IllegalArgumentException("A square belongs to the range SQUARE and to no other: " + range + ", " + square);
		}
	}

	public WholeWorldRequest(ResourceLocation source, @Nullable UUID owner, boolean closeOnOwnerLogout,
			Set<String> keptSavedData, Range range, @Nullable Square square) {
		this(source, owner, closeOnOwnerLogout, keptSavedData, range, square, false);
	}

	public WholeWorldRequest(ResourceLocation source, @Nullable UUID owner, boolean closeOnOwnerLogout,
			Set<String> keptSavedData, Range range) {
		this(source, owner, closeOnOwnerLogout, keptSavedData, range, null);
	}

	public static WholeWorldRequest of(ResourceLocation source, @Nullable UUID owner) {
		return new WholeWorldRequest(source, owner, owner != null, Set.of(), Range.ALL_LOADED);
	}

	/** Under {@link Range#SQUARE}. */
	public static WholeWorldRequest of(ResourceLocation source, @Nullable UUID owner, Square square) {
		return new WholeWorldRequest(source, owner, owner != null, Set.of(), Range.SQUARE, square);
	}

	public WholeWorldRequest keepSavedData(String... names) {
		Set<String> kept = new LinkedHashSet<>(keptSavedData);
		for (String name : names) {
			kept.add(Objects.requireNonNull(name, "name"));
		}
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, kept, range, square, survivesRewinds);
	}

	/** Keep the mark across another's rewind. All other reasons for closing it, including barriers, still apply. */
	public WholeWorldRequest surviveRewinds() {
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, keptSavedData, range, square, true);
	}

	public WholeWorldRequest withCloseOnOwnerLogout(boolean close) {
		return new WholeWorldRequest(source, owner, close, keptSavedData, range, square, survivesRewinds);
	}

	/** @param reach not {@link Range#SQUARE}, which needs its square */
	public WholeWorldRequest withRange(Range reach) {
		return new WholeWorldRequest(source, owner, closeOnOwnerLogout, keptSavedData, reach, null, survivesRewinds);
	}
}
