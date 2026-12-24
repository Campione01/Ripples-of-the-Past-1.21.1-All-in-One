package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/**
 * Makes the held writes once more that a rewind of the whole world has taken back, the oldest first: at the end of that
 * rewind if their chunks are loaded, else as soon as they are. Until then they are not listed, for the world does not hold
 * them. One that cannot be made again has not happened: the world stays as the rewind has left it.
 */
final class WritesAgain {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int TICKS_BETWEEN_TIDYING = 20;

	/** A write that the rewind has reached. */
	private static final class Waiting {
		final AreaRecords.Stored write;
		/** Its chunks that were taken back, packed. */
		final LongSet reached = new LongOpenHashSet();
		SecondWriting.Rewound rewound;
		/** Null until its chunks were asked for. */
		@Nullable private AreaCompletion.Asked asked;

		Waiting(AreaRecords.Stored write) {
			this.write = write;
		}

		boolean isWhollyReached() {
			return write.header.chunks().stream().allMatch(chunk -> reached.contains(chunk.toLong()));
		}
	}

	private final HistoryRuntime runtime;
	private final AreaRuntime areas;
	private final AreaRecords records;
	private final List<Waiting> waiting = new ArrayList<>();
	private int ticks;

	WritesAgain(HistoryRuntime runtime, AreaRuntime areas, AreaRecords records) {
		this.runtime = runtime;
		this.areas = areas;
		this.records = records;
	}

	boolean isWaiting() {
		return !waiting.isEmpty();
	}

	boolean knows(UUID id) {
		return waiting.stream().anyMatch(one -> one.write.header.id().equals(id));
	}

	// ---- what a write leaves for it

	/** A write stands: from here on it is known who went back with it, and how it left them as long as a rewind may need that. */
	void remember(AreaRecords.Stored write, AreaChange change) {
		AreaChange.Rewind rewind = change.rewind();
		if (rewind == null || !HeldWrites.hasRule(write.header.entry())) {
			return;
		}
		boolean mayGo = mayGoBehind(write);
		Map<UUID, EntityImage> images = new LinkedHashMap<>();
		for (AreaChange.PlayerChange gone : rewind.players()) {
			ServerPlayer player = mayGo ? runtime.server.getPlayerList().getPlayer(gone.uuid()) : null;
			TrailMoment.Being being = player != null ? AreaCopies.takeForMoment(player) : null;
			if (being != null) {
				images.put(being.uuid(), being.image());
			}
		}
		records.remember(write, new AreaRecords.Memory(
				rewind.players().stream().map(AreaChange.PlayerChange::uuid).collect(Collectors.toUnmodifiableSet()), images,
				mayGo ? rewind.kept() : Map.of()));
	}

	/** Whether the world can still be taken back to a moment before the write. */
	private boolean mayGoBehind(AreaRecords.Stored write) {
		return runtime.wholeWorldSessions().stream().anyMatch(session -> session.state() == HistorySession.State.OPEN
				&& session.applySerialAtMark() < write.applySerial());
	}

	private void forgetImages() {
		for (AreaRecords.Stored write : records.withImages()) {
			if (!mayGoBehind(write)) {
				records.remember(write, new AreaRecords.Memory(write.memory().players(), Map.of(), Map.of()));
			}
		}
	}

	// ---- after a rewind of the whole world

	/** The rewind is over. Of the writes made since its mark those that are held are written once more. */
	void worldRewound(WholeWorldSessionImpl session, RewindRequest request, Rewinder rewinder) {
		int mark = session.applySerialAtMark();
		Map<UUID, Waiting> since = new HashMap<>();
		// those that an earlier rewind has taken back and that are not made yet
		waiting.stream().filter(one -> one.write.applySerial() > mark).forEach(one -> since.put(one.write.header.id(), one));
		waiting.removeAll(since.values());
		for (AreaRecords.Stored write : records.madeAfter(mark)) {
			if (HeldWrites.hasRule(write.header.entry())) {
				since.put(write.header.id(), new Waiting(write));
			}
		}
		if (since.isEmpty()) {
			return;
		}
		SecondWriting.Rewound rewound = new SecondWriting.Rewound(request.untouched(), Set.copyOf(session.players.keySet()),
				Set.copyOf(session.ledger.marked.keySet()));
		for (Waiting one : since.values()) {
			for (ChunkPos chunk : one.write.header.chunks()) {
				if (session.reaches(one.write.header.entry().dimension(), chunk)) {
					one.reached.add(chunk.toLong());
				}
			}
			one.rewound = rewound;
			one.asked = null;
		}
		List<AreaRecords.Stored> writes = since.values().stream().map(one -> one.write).toList();
		since.values().forEach(one -> decide(one, writes, rewinder));
		waiting.sort(Comparator.comparingLong(one -> one.write.header.number()));
		work();
	}

	private void decide(Waiting one, Collection<AreaRecords.Stored> since, Rewinder rewinder) {
		// one that was undone, and its undo: together they have changed nothing
		boolean stands = !AreaRecords.isUndoneAmong(since, one.write) && HeldWrites.holds(one.write.header.entry(), rewinder);
		if (stands && (!one.reached.isEmpty() || one.write.header.chunks().isEmpty())) {
			records.setAside(one.write);
			waiting.add(one);
		}
		else if (one.isWhollyReached()) {
			records.drop(one.write);
		}
		else {
			records.listAgain(one.write);
		}
	}

	/** At the end of a tick. */
	void tick() {
		if (++ticks % TICKS_BETWEEN_TIDYING == 0) {
			forgetImages();
		}
		work();
	}

	/** In their order, for a later one may have written over an earlier one. */
	private void work() {
		while (!waiting.isEmpty()) {
			Waiting next = waiting.getFirst();
			ServerLevel level = runtime.server.getLevel(next.write.header.entry().dimension());
			AreaChunks chunks = level != null ? areas.request(level, AreaRuntime.needed(next.write.header)) : null;
			if (chunks == null && level != null) {
				if (next.asked == null) {
					next.asked = AreaCompletion.Asked.at(ticks);
				}
				if (!next.asked.isTooLongAgo(ticks)) {
					return;
				}
			}
			waiting.removeFirst();
			if (chunks != null) {
				write(next, chunks);
			}
			else {
				giveUp(next.write, level == null ? "its dimension is not there"
						: "a chunk of its place, or the creatures in it, cannot be read", null);
			}
		}
	}

	private void write(Waiting one, AreaChunks chunks) {
		// at the safe point the rewind has seen to it already, and whoever runs the safe point ends it
		boolean isAlone = !runtime.atSafePoint();
		if (isAlone) {
			runtime.items.moves.goDeaf();
		}
		try {
			writeOnce(one, chunks);
		}
		finally {
			if (isAlone) {
				runtime.items.workDone();
			}
		}
	}

	private void writeOnce(Waiting one, AreaChunks chunks) {
		AreaRecords.Stored known = one.write;
		SecondWriting.Made made = null;
		AreaRecords.Prepared prepared = null;
		AreaWrite write = null;
		AreaRefusal result = AreaRefusal.FAILED;
		try {
			AreaDelta written = records.body(known);
			if (written == null) {
				giveUp(known, "its file cannot be used", null);
				return;
			}
			areas.closeMenus(chunks.level, known.header.entry().shape());
			NotTaken without = new NotTaken();
			do {
				made = SecondWriting.make(chunks, known, written, one.reached, one.rewound, without);
				prepared = records.prepareAgain(known, chunks, made.record());
				write = new AreaWrite(runtime, made.change(), prepared.step());
				result = write.apply();
			}
			while (result == AreaRefusal.FAILED && without.add(write));
		}
		catch (RuntimeException exception) {
			giveUp(known, "it broke", exception);
			return;
		}
		catch (Error error) {
			giveUp(known, "it broke", error);
			throw error;
		}
		if (result != AreaRefusal.NONE) {
			giveUp(known, "it was not taken, " + result, null);
			return;
		}
		// it stands from here on
		areas.stand(made.change(), write, prepared);
		if (one.isWhollyReached()) {
			records.stopKeeping(prepared.stored());
		}
		if (!made.offline().isEmpty()) {
			PendingStore store = PendingStore.global(runtime.server);
			made.offline().forEach(store::putPlayer);
		}
	}

	private void giveUp(AreaRecords.Stored write, String why, @Nullable Throwable failure) {
		records.drop(write);
		AreaEntry entry = write.header.entry();
		LOGGER.error("Area write {} of {} around {} in {} is held, but could not be made once more after the world was rewound:"
				+ " {}. The place stays as the rewind has left it", entry.label().id(), entry.label().source(),
				entry.shape().centre().toShortString(), entry.dimension().location(), why, failure);
	}

	/** The world was saved without those that are still waiting. */
	void stopped() {
		waiting.forEach(one -> giveUp(one.write, "the server has stopped", null));
		waiting.clear();
	}
}
