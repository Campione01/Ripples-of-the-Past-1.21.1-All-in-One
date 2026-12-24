package rotp.core.api.history;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.AreaRuntime;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;

/**
 * Places that are remembered and written back, in one tick, wholly or not at all. Two ways lead there:
 *
 * <ul>
 * <li>A <b>note</b>: an ability notes a place, and any time later, after a restart too, the place can be made what it
 * was then. Blocks come back with their contents and what they were about to do, and so do the creatures and things
 * that lived there and are gone since. What is still there is left alone, and so is every container with something in
 * it; players are moved out of blocks that come back where they stand and otherwise not changed.</li>
 * <li>A <b>moment</b>: for players an ability names, the recent past of the place around them is kept in memory, and
 * the place can go back to it with everything that was in it then and has not left it since: contents, creatures,
 * things on their way, and players with all they carry.</li>
 * </ul>
 *
 * <p>Neither ever touches Stand-proof things or what a {@link rotp.core.api.time.TimeImmunities} rule exempts from a
 * rewind.</p>
 *
 * <p>What there is only once is not brought a second time: a disc with somebody's Stand on it, in whatever it lay, and
 * the Stand of a creature that comes back while a disc or a player has it. What the game or another mod does not take
 * stays as it is, and the rest is written all the same.</p>
 *
 * <p>Notes and writes are saved with the world, each in a file of its own, with the {@link AreaLabel} the add-on gave
 * them. A write that a crash interrupts before the world is saved is finished at the next start, but for containers the
 * crash has brought back with something in them where the write had changed none. A whole-world rewind to a moment before
 * a write forgets that write, unless its ability has it {@linkplain #hold held}; notes stay. The recent past lives in
 * this server process only, and a whole-world rewind or a {@link WorldHistory#barrier} ends it.</p>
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
	 *
	 * <p>After a write of {@link #planMoment} nothing comes back that has been handed to a player, and what somebody who
	 * went back had broken stays whole. Only the owner of the write's label pays such a block or thing out of their bag
	 * again: it stands where it stood as far as they are online and still have it, and not at all if
	 * {@link AreaRules#leavesOwnersBag} says so. Whatever was set down comes back empty.</p>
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

	/**
	 * From now on the recent past of the place around some players is kept, for {@link #planMoment}. Register once,
	 * during mod initialization. For everybody else, and while the need names nobody, nothing is kept and it costs
	 * nothing. The past begins when a player is first named; what comes near them as they walk is known from then on.
	 *
	 * @param source the ability that asks; one need for each
	 */
	public static void remember(ResourceLocation source, AreaMemory.Need need) {
		AreaRuntime.remember(Objects.requireNonNull(source, "source"), Objects.requireNonNull(need, "need"));
	}

	/**
	 * What an ability writes stands when others rewind, as far as the rule says so. Register once, during mod
	 * initialization. The writes of an ability without a rule go back like everything else.
	 *
	 * <p>A whole-world rewind to a moment before a held write takes the world back to that moment, and then the write is
	 * made once more: the blocks, contents, creatures and things it had changed are as it had left them, and so are the
	 * players who had gone back with it, if they go back now. What anybody has done to them since goes back with
	 * everything else, and what somebody has in their bag again because of that is not taken from them. Nothing the held
	 * places had at that moment is lost. The write keeps its label and can still be undone; that leads to the world as the
	 * rewind has made it. Where a chunk it needs is not loaded, it follows as soon as that is there.</p>
	 *
	 * <p>Every other rewind that asks {@link rotp.core.api.time.TimeImmunities} leaves what a held write has changed as it
	 * is now. But what was mined there goes with such a rewind, so at the end of that tick the blocks that were broken out
	 * since are put back, where it is still empty and nothing else was written since, unless the block still lies there. A
	 * container comes back without the items that were in it: whoever takes such items out of a bag or off the ground with
	 * their rewind has to count what the places they leave alone have lost, and give it back. A write that the rule does not
	 * hold against it is over as far as its region reaches: only what lies outside can still be undone.</p>
	 *
	 * @param source the ability, as its labels name it; one rule for each
	 */
	public static void hold(ResourceLocation source, AreaHold rule) {
		AreaRuntime.hold(Objects.requireNonNull(source, "source"), Objects.requireNonNull(rule, "rule"));
	}

	/** How far back a place can go now, in server ticks; 0 if not at all. It is asked cheaply enough for every tick. */
	public static int rememberedTicks(ServerLevel level, AreaShape shape) {
		Objects.requireNonNull(shape, "shape");
		HistoryRuntime runtime = runtime(level.getServer());
		return runtime != null ? runtime.areas.rememberedTicks(level, shape) : 0;
	}

	/**
	 * What making a place what it was a while ago would change now. It lands on the last moment at or before the asked
	 * one that is known of the whole place, usually less than a second earlier. Everybody and everything that is in the
	 * place now and was in it then goes back; what is gone since comes back, what was not there yet goes. Who has left
	 * the place stays where they are, and who came in stays where they stand.
	 *
	 * <p>Nobody loses anything that is not of the place. What a player who stays has put into something that goes back is
	 * handed to them, or lies at their feet if they have no room for it; what else came from elsewhere stays with the block
	 * or the player that has it, or lies where that was. Nothing is taken from a player who stays: what they have carried
	 * out is in the place again as well. A storage of another mod that nobody else can count stays as it is if what it
	 * holds has changed.</p>
	 *
	 * <p>After the write a {@link rotp.core.api.time.event.RewindAppliedEvent} ends the time abilities that began in the
	 * place after that moment. Its rewinder is the owner of the label the plan is written with.</p>
	 *
	 * @param ticksAgo in server ticks, from now; the moment is fixed when this returns, however much later it is written
	 */
	public static AreaPlan planMoment(ServerLevel level, AreaShape shape, int ticksAgo, AreaRules rules) {
		Objects.requireNonNull(shape, "shape");
		Objects.requireNonNull(rules, "rules");
		if (ticksAgo < 0) {
			throw new IllegalArgumentException("ticksAgo must not be negative: " + ticksAgo);
		}
		HistoryRuntime runtime = runtime(level.getServer());
		return runtime != null ? runtime.areas.planMoment(level, shape, ticksAgo, rules)
				: AreaRuntime.refused(refusalWithoutRuntime(level.getServer()));
	}

	/**
	 * Tells that a creature or thing went on as another one with an id of its own, so that a place that goes back does not
	 * put the old one beside the new one, and has the old one back when the new one has died. What the game itself turns
	 * into something else, and whatever posts {@link LivingConversionEvent.Post}, is known without this. It is for an
	 * ability that keeps the whole old body for its way back: on that event others empty the old body, and fate repeats the
	 * change without what the ability has kept.
	 *
	 * @param from in its level still, or just taken out of it
	 * @param into whether it is in its level yet does not matter
	 */
	public static void turnedInto(Entity from, Entity into) {
		Objects.requireNonNull(into, "into");
		HistoryRuntime runtime = from.level() instanceof ServerLevel level ? runtime(level.getServer()) : null;
		if (runtime != null) {
			runtime.areas.turnedInto(from, into);
		}
	}

	private static HistoryRuntime runtime(MinecraftServer server) {
		return HistoryRuntime.of(Objects.requireNonNull(server, "server"));
	}

	private static AreaRefusal refusalWithoutRuntime(MinecraftServer server) {
		return server.isSameThread() ? AreaRefusal.SERVER_UNAVAILABLE : AreaRefusal.NOT_SERVER_THREAD;
	}
}
