package rotp.core.api.history;

import javax.annotation.Nullable;

import rotp.core.api.rollback.AtomicRollbackJournal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * An add-on's part in whole-world sessions, for state the core cannot see or must not decide: state kept in memory
 * that has to agree with rewound data, and state that has to survive a rewind (the rewinding ability's own record).
 * Saved data on entities, players, block entities, chunks and levels, and world saved data, need no participant.
 *
 * <p>Every method runs on the server thread. A participant is asked for every whole-world session and tells by the
 * session's source whether it is concerned. A session of {@link WholeWorldRequest.Range#SQUARE} asks only
 * {@link #captureAtMark} and {@link #afterPlayerRestored}: the state of a whole server does not go back with it.</p>
 */
public interface HistoryParticipant {

	ResourceLocation id();

	/** At the mark, after the core's sample. What it returns is kept with the session and handed back at a rewind. */
	@Nullable
	default CompoundTag captureAtMark(MinecraftServer server, HistorySession session) {
		return null;
	}

	/**
	 * Prepare both directions without changing state. The inverse is registered before the apply runs, so it must
	 * also undo an apply that threw partway through. Return null for a session this participant leaves alone.
	 *
	 * <p>The compatibility adapter calls {@link #restore} once. If that call throws before returning its inverse,
	 * the core cannot prove the participant was restored and reports an inverse failure. New participants should
	 * override this method instead.</p>
	 */
	@Nullable
	default AtomicRollbackJournal.Entry prepareRestore(MinecraftServer server, HistorySession session,
			@Nullable CompoundTag marked, RewindRequest request) {
		Runnable[] inverse = { () -> {
			throw new IllegalStateException("History participant " + id() + " did not return its inverse");
		} };
		return AtomicRollbackJournal.entry("world_history.legacy_participant",
				() -> inverse[0] = restore(server, session, marked, request), () -> {
					if (inverse[0] != null) {
						inverse[0].run();
					}
				});
	}

	/**
	 * At the start of a rewind's apply, before the core changes anything: the place to put back state of its own and to
	 * read what it wants to carry over the rewind.
	 *
	 * @param marked what {@link #captureAtMark} returned for this session
	 * @return the inverse of what it did, run if the rewind is rolled back; null if it changed nothing
	 */
	@Nullable
	default Runnable restore(MinecraftServer server, HistorySession session, @Nullable CompoundTag marked,
			RewindRequest request) {
		return null;
	}

	/**
	 * After a player was restored: he is a new player object holding the mark's saved data. The place to write back
	 * what must survive the rewind. Runs before the other add-ons sync their state from him.
	 */
	default void afterPlayerRestored(ServerPlayer player, HistorySession session, RewindRequest request) {}
}
