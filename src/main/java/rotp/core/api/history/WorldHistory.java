package rotp.core.api.history;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.subsystems.history.HistoryRuntime;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The core's world-history service: sessions that remember the world from a mark on and can put it back.
 *
 * <ul>
 * <li>A <b>whole-world</b> session samples every level and player at its mark and can rewind all of it: blocks, block
 * entities, entities, players, chunk and level attachments, day time and weather, and world saved data.</li>
 * <li>A <b>ranged mark</b> session journals the blocks of a square of chunks; entities are its add-on's business.</li>
 * </ul>
 *
 * <p>A session lives in memory and in this server process only. With no session open the service costs one flag read
 * per block change, entity join and chunk load. Every method must be called on the server thread; on another thread,
 * or for a server that is not running, an open is refused and the other methods do nothing.</p>
 *
 * <p>Advertised as {@link rotp.core.api.RotpAddonApi#FEATURE_WORLD_HISTORY_V1}.</p>
 */
public final class WorldHistory {
	private WorldHistory() {}

	/**
	 * Opens a whole-world session. Its mark is the end of the present server tick: the sample is taken then, and
	 * until then the session is {@link HistorySession.State#OPENING}.
	 */
	public static OpenResult<WholeWorldSession> openWholeWorld(MinecraftServer server, WholeWorldRequest request) {
		Objects.requireNonNull(request, "request");
		HistoryRuntime runtime = runtime(server);
		if (runtime == null) {
			return OpenResult.refused(refusalWithoutRuntime(server));
		}
		return runtime.openWholeWorld(request);
	}

	/** Whether a whole-world session could be opened now, and if not, why. */
	public static HistoryRefusal canOpenWholeWorld(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.canOpenWholeWorld() : refusalWithoutRuntime(server);
	}

	/**
	 * Opens a chain of checkpoints: a whole-world mark every step, kept as long as a rewind of the chain's depth needs
	 * it. For an ability that goes back a fixed time with no mark set beforehand. The chain takes checkpoints only
	 * while a player its request accepts is online; a server keeps at most two chains.
	 */
	public static OpenResult<ChainSession> openChain(MinecraftServer server, ChainRequest request) {
		Objects.requireNonNull(request, "request");
		HistoryRuntime runtime = runtime(server);
		if (runtime == null) {
			return OpenResult.refused(refusalWithoutRuntime(server));
		}
		return runtime.openChain(request);
	}

	/** Opens a ranged mark session. Its mark is now. */
	public static OpenResult<RangedMarkSession> openRangedMark(ServerLevel level, RangedMarkRequest request) {
		Objects.requireNonNull(request, "request");
		HistoryRuntime runtime = runtime(level.getServer());
		if (runtime == null) {
			return OpenResult.refused(refusalWithoutRuntime(level.getServer()));
		}
		return runtime.openRangedMark(level, request);
	}

	public static Optional<HistorySession> find(MinecraftServer server, UUID sessionId) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.find(sessionId) : Optional.empty();
	}

	public static List<HistorySession> sessions(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.openSessions() : List.of();
	}

	/**
	 * Tells an account from now on which items go from whom to whom; what happened before is not told. The caller
	 * closes the watch when nobody needs it any more, for while one is open everybody's bag is looked at once a tick.
	 *
	 * @throws IllegalStateException if the server is not running or this is not its thread
	 */
	public static ItemWatch watchItems(MinecraftServer server, ItemWatch.Account account) {
		Objects.requireNonNull(account, "account");
		HistoryRuntime runtime = runtime(server);
		if (runtime == null) {
			throw new IllegalStateException("No watch of items: " + refusalWithoutRuntime(server));
		}
		return runtime.items.watch(account);
	}

	/**
	 * For an add-on that gives places back what they held at an earlier moment by a write of its own, not by
	 * {@link AreaHistory}: every account hears of it, see {@link ItemWatch.Account#written}. Called right after, when
	 * all they hold is there, and once for all of a tick together, for each call looks at everybody's bag.
	 *
	 * @param places each half of a double chest by itself; one that holds nothing may be among them
	 * @param point  the game time of that moment; for the undo of a write, when that was made
	 */
	public static void tellWritten(ServerLevel level, Collection<BlockPos> places, long point) {
		HistoryRuntime runtime = runtime(level.getServer());
		if (runtime != null) {
			LongSet packed = new LongOpenHashSet(places.size());
			places.forEach(pos -> packed.add(pos.asLong()));
			runtime.items.written(level, packed, point);
		}
	}

	/**
	 * Queues work for the safe point: the end of the present server tick, after every level, player and listener has
	 * finished it. A whole-world rewind replaces player and entity objects and may only run there. Work queued from
	 * inside the safe point runs in the same one.
	 *
	 * @return false if the server is not running or this is not its thread; the work is dropped then
	 */
	public static boolean runAtSafePoint(MinecraftServer server, Runnable work) {
		Objects.requireNonNull(work, "work");
		HistoryRuntime runtime = runtime(server);
		if (runtime == null) {
			return false;
		}
		runtime.runAtSafePoint(work);
		return true;
	}

	public static boolean atSafePoint(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null && runtime.atSafePoint();
	}

	/**
	 * Closes every whole-world session with {@link HistoryCloseReason#BARRIER}: the world has passed a point no rewind
	 * may cross (Made in Heaven's universe cut, its completion, its second reset).
	 *
	 * @return how many sessions were closed
	 */
	public static int barrier(MinecraftServer server, ResourceLocation cause) {
		Objects.requireNonNull(cause, "cause");
		HistoryRuntime runtime = runtime(server);
		int closed = runtime != null ? runtime.barrier(cause) : 0;
		// a fate that does not reach across a timeline's end (ApplyRequest.voidAtBarrier) ends with it
		rotp.core.subsystems.fate.FateRuntime fate = rotp.core.subsystems.fate.FateRuntime.of(server);
		if (fate != null) {
			fate.barrier(cause);
		}
		return closed;
	}

	/** Whether a whole-world rewind or a write of {@link AreaHistory} is being applied or taken back right now. */
	public static boolean isApplying(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null && runtime.applying();
	}

	private static HistoryRuntime runtime(MinecraftServer server) {
		return HistoryRuntime.of(Objects.requireNonNull(server, "server"));
	}

	private static HistoryRefusal refusalWithoutRuntime(MinecraftServer server) {
		return server.isSameThread() ? HistoryRefusal.SERVER_UNAVAILABLE : HistoryRefusal.NOT_SERVER_THREAD;
	}
}
