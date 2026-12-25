package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHold;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.RewindBlockRuleByRewinder;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * The writes that stand when others rewind, because their abilities say so with an {@link AreaHold}. A rewind of one place
 * or of single beings asks {@link TimeImmunities} what it has to leave alone, and hears of these writes here: every block
 * and everybody they have changed stays as they are now, and {@link BrokenOut} puts back what was mined there. A rewind
 * of the whole world hears nothing of them and takes everything back; {@link WritesAgain} then makes them once more.
 */
final class HeldWrites {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final ResourceLocation ID = JojoMod.resLoc("area_writes");
	private static final Map<ResourceLocation, AreaHold> RULES = new ConcurrentHashMap<>();

	private record Question(ResourceKey<Level> dimension, long rewindPoint, Rewinder rewinder) {
		boolean is(ServerLevel level, long point, Rewinder who) {
			return dimension == level.dimension() && rewindPoint == point && rewinder.equals(who);
		}
	}

	/** What a write has changed. Its file is read when it is first asked about something near. */
	private final class Reach {
		private final AreaRecords.Stored write;
		private final LongSet chunks = new LongOpenHashSet();
		private boolean isRead;
		@Nullable private CellSet cells;
		private LongSet contents = LongSets.emptySet();
		private Set<UUID> beings = Set.of();

		private Reach(AreaRecords.Stored write) {
			this.write = write;
			write.header.chunks().forEach(chunk -> chunks.add(chunk.toLong()));
		}

		private boolean holds(ServerLevel level, BlockPos pos) {
			if (!chunks.contains(ChunkPos.asLong(pos))) {
				return false;
			}
			read(level);
			return cells != null && cells.contains(pos.getX(), pos.getY(), pos.getZ()) || contents.contains(pos.asLong());
		}

		private boolean holds(ServerLevel level, UUID being) {
			read(level);
			return beings.contains(being);
		}

		private void read(ServerLevel level) {
			if (isRead) {
				return;
			}
			isRead = true;
			beings = new HashSet<>(write.memory().players());
			AreaDelta written = records.body(write);
			if (written != null) {
				cells = new CellSet(written, level.getMinBuildHeight());
				contents = new LongOpenHashSet(written.dataAfter().keySet());
				beings.addAll(written.beingsBefore().keySet());
				beings.addAll(written.beingsAfter().keySet());
			}
		}
	}

	private final MinecraftServer server;
	private final AreaRecords records;
	private final Map<UUID, Reach> reaches = new HashMap<>();
	/** The last question and its answer: a rewind asks the same one for block after block. */
	@Nullable private Question asked;
	private List<Reach> answer = List.of();
	private int askedAtTick;
	private int listedChanges;

	HeldWrites(MinecraftServer server, AreaRecords records) {
		this.server = server;
		this.records = records;
	}

	// ---- the rules

	static synchronized void register(ResourceLocation source, AreaHold rule) {
		if (RULES.putIfAbsent(source, rule) != null) {
			throw new IllegalStateException("There is a rule for the writes of " + source + " already");
		}
		if (RULES.size() == 1) {
			TimeImmunities.registerRewindEntities(ID, HeldWrites::exemptsEntity);
			TimeImmunities.registerRewindBlocks(ID, new BlockRule());
		}
	}

	static boolean hasRule(AreaEntry write) {
		return RULES.containsKey(write.label().source());
	}

	/** Whether this write stands when they rewind. */
	static boolean holds(AreaEntry write, Rewinder rewinder) {
		ResourceLocation source = write.label().source();
		AreaHold rule = RULES.get(source);
		if (rule == null || source.equals(rewinder.source())) {
			return false;
		}
		try {
			return rule.holds(write, rewinder);
		}
		catch (RuntimeException failure) {
			LogOnce.error(LOGGER, rule, "Area history: {} could not say whether its writes stand against {}, so they do not;"
					+ " this is logged once", source, rewinder.source(), failure);
			return false;
		}
	}

	// ---- when a place or single beings go back

	private static final class BlockRule implements RewindBlockRuleByRewinder {
		@Override
		public boolean exempts(ServerLevel level, BlockPos pos, long rewindPoint, Rewinder rewinder) {
			return against(level, rewindPoint, rewinder).stream().anyMatch(write -> write.holds(level, pos));
		}

		@Override
		public boolean exemptsNoneIn(ServerLevel level, ChunkPos chunk, long rewindPoint, Rewinder rewinder) {
			return against(level, rewindPoint, rewinder).stream().noneMatch(write -> write.chunks.contains(chunk.toLong()));
		}
	}

	private static boolean exemptsEntity(ServerLevel level, UUID being, long rewindPoint, Rewinder rewinder) {
		return against(level, rewindPoint, rewinder).stream().anyMatch(write -> write.holds(level, being));
	}

	private static List<Reach> against(ServerLevel level, long rewindPoint, Rewinder rewinder) {
		HistoryRuntime runtime = HistoryRuntime.of(level.getServer());
		return runtime == null || runtime.rewindingWorld() ? List.of()
				: runtime.areas.held.of(level, rewindPoint, rewinder);
	}

	/** The writes made in this level since the rewind point that stand when they rewind. */
	private List<Reach> of(ServerLevel level, long rewindPoint, Rewinder rewinder) {
		int tick = server.getTickCount();
		followList();
		if (asked == null || askedAtTick != tick || !asked.is(level, rewindPoint, rewinder)) {
			List<AreaRecords.Stored> since = records.since(level.dimension(), rewindPoint);
			// one that was undone, and its undo: together they have changed nothing
			List<Reach> held = since.stream()
					.filter(write -> !AreaRecords.isUndoneAmong(since, write) && holds(write.header.entry(), rewinder))
					.map(this::reachOf).toList();
			asked = new Question(level.dimension(), rewindPoint, rewinder);
			askedAtTick = tick;
			answer = held;
		}
		return answer;
	}

	private void followList() {
		if (listedChanges != records.changes()) {
			listedChanges = records.changes();
			reaches.clear();
			asked = null;
		}
	}

	private Reach reachOf(AreaRecords.Stored write) {
		return reaches.computeIfAbsent(write.header.id(), id -> new Reach(write));
	}

	/** Whether a listed write has changed this block or what it holds. */
	boolean hasChanged(AreaRecords.Stored write, ServerLevel level, BlockPos pos) {
		followList();
		return reachOf(write).holds(level, pos);
	}

	/**
	 * Somebody has taken a place back. A write that stands against them has stayed as it was: see
	 * {@link AreaRecords#keepBlocks}. One that does not is over as far as they have reached: see
	 * {@link AreaRecords#takenBack}.
	 *
	 * @param isWrite whether they did it with an area write: that can be undone, and then the older one is there again
	 * @return the writes in their region that have stood
	 */
	List<AreaRecords.Stored> rewoundElsewhere(RewindAppliedEvent event, boolean isWrite) {
		ServerLevel level = event.getLevel();
		List<Reach> held = of(level, event.getRewindPoint(), event.asRewinder());
		List<AreaRecords.Stored> since = records.since(level.dimension(), event.getRewindPoint());
		List<AreaRecords.Stored> stood = new ArrayList<>();
		for (AreaRecords.Stored write : since) {
			AreaEntry entry = write.header.entry();
			if (!entry.shape().bounds().intersects(event.getRegion())) {
				continue;
			}
			// one of an earlier run of the server is older than any moment somebody can go back to
			boolean isOfThisRun = write.applySerial() > 0;
			if (held.stream().anyMatch(reach -> reach.write == write)) {
				records.keepBlocks(write);
				stood.add(write);
			}
			else if (!isWrite && isOfThisRun && hasRule(entry) && !AreaRecords.isUndoneAmong(since, write)) {
				records.takenBack(write, level, event.getRegion());
			}
		}
		return stood;
	}
}
