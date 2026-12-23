package rotp.core.api.history;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.AreaRuntime;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Places that are remembered and written back: an ability notes a place, and any time later, after a restart too, the
 * place can be made what it was then, in one tick, wholly or not at all.
 *
 * <p>What a write changes: blocks with their contents and what they were about to do, and the creatures and things that
 * lived there and are gone since. What is still there is left alone. It never touches Stand-proof things, what a
 * {@link rotp.core.api.time.TimeImmunities} rule exempts from a rewind, or a container with something in it; players are
 * moved out of blocks that come back where they stand and otherwise not changed.</p>
 *
 * <p>What there is only once is not brought a second time: a disc with somebody's Stand on it, in whatever it lay, and
 * the Stand of a creature that comes back while a disc or a player has it. What the game or another mod does not take
 * stays as it is, and the rest is written all the same.</p>
 *
 * <p>Notes and writes are saved with the world, each in a file of its own, with the {@link AreaLabel} the add-on gave
 * them. A write that a crash interrupts before the world is saved is finished at the next start, but for containers the
 * crash has brought back with something in them. A whole-world rewind to a moment before a write forgets that write;
 * notes stay.</p>
 *
 * <p>Every method must be called on the server thread; on another thread, or for a server that is not running, a request
 * is refused, a list is empty and a question is answered with false. Advertised as
 * {@link rotp.core.api.RotpAddonApi#FEATURE_AREA_HISTORY_V1}.</p>
 */
public final class AreaHistory {
	private AreaHistory() {}

	/** Remembers the place as it is now, until {@link #forgetNote}. How many notes there may be is the add-on's rule. */
	public static AreaRefusal note(ServerLevel level, AreaShape shape, AreaLabel label) {
		Objects.requireNonNull(shape, "shape");
		Objects.requireNonNull(label, "label");
		HistoryRuntime runtime = runtime(level.getServer());
		return runtime != null ? runtime.areas.note(level, shape, label) : refusalWithoutRuntime(level.getServer());
	}

	/** The noted places of this world, of every add-on, the oldest first. */
	public static List<AreaEntry> notes(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.areas.notes() : List.of();
	}

	/** @return false if there is no such note, or if its file could not be deleted; then it is still there */
	public static boolean forgetNote(MinecraftServer server, UUID id) {
		Objects.requireNonNull(id, "id");
		HistoryRuntime runtime = runtime(server);
		return runtime != null && runtime.areas.forgetNote(id);
	}

	/** What making a noted place what it was would change now. A note may be written back any number of times. */
	public static AreaPlan planNote(MinecraftServer server, UUID id, AreaRules rules) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(rules, "rules");
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.areas.planNote(id, rules) : AreaRuntime.refused(refusalWithoutRuntime(server));
	}

	/** The writes of this world that can still be undone, of every add-on, the oldest first. */
	public static List<AreaEntry> writes(MinecraftServer server) {
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.areas.writes() : List.of();
	}

	/**
	 * Gives up the undo of a write; the place stays as it is.
	 *
	 * @return false if there is no such write to undo, or if its file could not be marked; then it is still there
	 */
	public static boolean forgetWrite(MinecraftServer server, UUID id) {
		Objects.requireNonNull(id, "id");
		HistoryRuntime runtime = runtime(server);
		return runtime != null && runtime.areas.forgetWrite(id);
	}

	/**
	 * What undoing a write would change now. It gives back what the write took and takes back only what is still the
	 * write's: where somebody has built since, and in a container with something in it, nothing changes. Creatures the
	 * write brought back stay. A write can be undone once; the undo itself cannot be undone.
	 */
	public static AreaPlan planUndo(MinecraftServer server, UUID id, AreaRules rules) {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(rules, "rules");
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.areas.planUndo(id, rules) : AreaRuntime.refused(refusalWithoutRuntime(server));
	}

	/**
	 * Takes a write back exactly, as if it had not happened, for a caller whose own work beside it failed. Only within
	 * the piece of safe-point work that made the write, and only while nothing else has been written or rewound since.
	 *
	 * @return whether the world is as it was before the write; the log says why not
	 */
	public static boolean takeBack(MinecraftServer server, UUID id) {
		Objects.requireNonNull(id, "id");
		HistoryRuntime runtime = runtime(server);
		return runtime != null && runtime.areas.takeBack(id);
	}

	/**
	 * Asks for the chunks a plan of this note or write needs, and keeps those that are there for five seconds. Ask again
	 * every second or so until the answer is {@link AreaRefusal#NONE}, then plan.
	 *
	 * @return {@link AreaRefusal#NONE} if all of them are loaded with their creatures, {@link AreaRefusal#NOT_LOADED}
	 *         while some are still on their way, or why there is nothing to load
	 */
	public static AreaRefusal fetch(MinecraftServer server, UUID id) {
		Objects.requireNonNull(id, "id");
		HistoryRuntime runtime = runtime(server);
		return runtime != null ? runtime.areas.fetch(id) : refusalWithoutRuntime(server);
	}

	private static HistoryRuntime runtime(MinecraftServer server) {
		return HistoryRuntime.of(Objects.requireNonNull(server, "server"));
	}

	private static AreaRefusal refusalWithoutRuntime(MinecraftServer server) {
		return server.isSameThread() ? AreaRefusal.SERVER_UNAVAILABLE : AreaRefusal.NOT_SERVER_THREAD;
	}
}
