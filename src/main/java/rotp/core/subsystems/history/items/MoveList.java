package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch.Holder;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Which items went from whom to whom while whole-world sessions are open: one list for all of them, in which each knows
 * where its mark lies. A rewind leaves some as they are, and what those had given since to what goes back would be
 * gone; {@link #takeBack} tells what that was. Nobody knows beforehand who will stay, so every move is noted. Server
 * thread.
 */
public final class MoveList {
	/** What an entry takes in memory with its two sides, their places and the form of the item. */
	private static final long BYTES_PER_ENTRY = 256L;
	/** What a box takes with all that is in it. */
	private static final long BYTES_PER_BOX = 4096L;

	/**
	 * Who has items, without holding the level or the being. Two are the same if they have the same {@code who}: what a
	 * player wears is the player's.
	 *
	 * @param who the UUID; for a place the place itself, one of the two of a double chest; {@link Kind#ELSEWHERE} for
	 *            all that is kept there
	 * @param at  where they are at that moment
	 */
	public record Side(Kind kind, Object who, GlobalPos at) {
		@Override
		public boolean equals(Object other) {
			return other instanceof Side side && who.equals(side.who);
		}

		@Override
		public int hashCode() {
			return who.hashCode();
		}
	}

	sealed interface Entry permits Move, Change, Box, TurnedBack {}

	/** @param time the game time */
	record Move(Side from, Side to, ItemForm form, long count, long time) implements Entry {}

	/** Things in somebody's hands became another form: worn, enchanted, renamed. */
	record Change(Side who, ItemForm from, ItemForm to, long count) implements Entry {}

	/** A stack with something in it left somebody's bag: so it goes back to them, and not in pieces. */
	record Box(Side who, ItemStack stack) implements Entry {}

	/**
	 * A rewind of another kind put something back into somebody's hands, or took it out of them.
	 *
	 * @param more  below zero for less
	 * @param point the game time it went back to
	 * @param time  the game time at which it did
	 */
	record TurnedBack(Side who, ItemForm form, long more, long point, long time) implements Entry {}

	/**
	 * What somebody gave away.
	 *
	 * @param at    where it went
	 * @param stack of any size
	 */
	public record Parted(Side owner, GlobalPos at, ItemStack stack) {}

	private final List<Entry> entries = new ArrayList<>();
	/** The number of the first entry that is still kept. They are numbered through while the server runs. */
	private long first;
	private long bytes;
	private boolean kept;
	private boolean deaf;
	/**
	 * Which entry a thing of somebody last changed in, by what it became: if it changes again, that is still one
	 * change.
	 */
	private final Map<Object, Map<ItemForm, Long>> lastChanges = new HashMap<>();

	// ---- for the sessions

	/** What is older than the oldest mark is let go of. */
	void keepFor(Collection<WholeWorldSessionImpl> sessions) {
		kept = !sessions.isEmpty();
		long oldest = end();
		for (WholeWorldSessionImpl session : sessions) {
			oldest = Math.min(oldest, session.movesAtMark());
		}
		List<Entry> older = entries.subList(0, (int) (oldest - first));
		if (!older.isEmpty()) {
			older.forEach(entry -> bytes -= bytesOf(entry));
			older.clear();
			first = oldest;
			lastChanges.clear();
		}
	}

	boolean isKept() {
		return kept;
	}

	/** The number of the first entry that comes after a mark taken now. */
	public long mark() {
		lastChanges.clear();
		return end();
	}

	private long end() {
		return first + entries.size();
	}

	public long bytes() {
		return bytes;
	}

	private static long bytesOf(Entry entry) {
		return entry instanceof Box ? BYTES_PER_BOX : BYTES_PER_ENTRY;
	}

	/** From now on until {@link #hearAgain} a rewind moves things, and nobody else. */
	public void goDeaf() {
		deaf = true;
	}

	boolean isDeaf() {
		return deaf;
	}

	void hearAgain() {
		deaf = false;
	}

	/** The places where something went or came from since a mark. */
	public Set<GlobalPos> placesSince(long mark) {
		Set<GlobalPos> places = new HashSet<>();
		for (Entry entry : since(mark)) {
			if (entry instanceof Move move) {
				for (Side side : List.of(move.from(), move.to())) {
					if (side.kind() == Kind.PLACE) {
						places.add(side.at());
					}
				}
			}
		}
		return places;
	}

	/** Who was the first to part with such a thing since a mark; null if nobody did. For what there is only one of. */
	@Nullable
	public Side firstGiver(long mark, Predicate<ItemForm> which) {
		for (Entry entry : since(mark)) {
			if (entry instanceof Move move && which.test(move.form())) {
				return move.from();
			}
		}
		return null;
	}

	private List<Entry> since(long mark) {
		return entries.subList((int) (mark - first), entries.size());
	}

	/**
	 * What those who stay have parted with since a mark that the rest of the world has just been taken back to. The
	 * list ends at the mark again after it, but for what still holds: what those who stay did among themselves, and
	 * what they have from there.
	 *
	 * @param markTime the game time of the mark
	 */
	public List<Parted> takeBack(long mark, long markTime, Predicate<Side> stays, HolderLookup.Provider registries) {
		List<Entry> undone = since(mark);
		Settlement settlement = new Settlement(undone, markTime, stays, registries);
		undone.forEach(entry -> bytes -= bytesOf(entry));
		undone.clear();
		lastChanges.clear();
		settlement.remains().forEach(this::add);
		return settlement.parted();
	}

	/**
	 * Puts the entries since a mark into the order of time: after {@link #takeBack} what those who stay have from there
	 * stands last, whenever they got it. A change or a box stays behind what came before it.
	 */
	public void sortSince(long mark) {
		record Timed(Entry entry, long time) {}
		List<Entry> since = since(mark);
		List<Timed> timed = new ArrayList<>(since.size());
		long time = Long.MIN_VALUE;
		for (Entry entry : since) {
			time = timeOf(entry, time);
			timed.add(new Timed(entry, time));
		}
		timed.sort(Comparator.comparingLong(Timed::time));
		for (int index = 0; index < timed.size(); index++) {
			since.set(index, timed.get(index).entry());
		}
	}

	/** The number of the first entry that came later than a game time, among those since a mark that lie in the order of time. */
	public long firstAfter(long mark, long time) {
		List<Entry> since = since(mark);
		int index = since.size();
		while (index > 0 && timeOf(since.get(index - 1), Long.MAX_VALUE) > time) {
			index--;
		}
		return mark + index;
	}

	private static long timeOf(Entry entry, long ifNone) {
		return switch (entry) {
			case Move move -> move.time();
			case TurnedBack turned -> turned.time();
			case Change change -> ifNone;
			case Box box -> ifNone;
		};
	}

	/** What was given back lies on the ground. It is still theirs, for another rewind may take it away. */
	void laid(Side owner, Holder item, ItemStack stack, HolderLookup.Provider registries) {
		Side there = sideOf(item);
		Map<ItemForm, Long> forms = HeldItems.counted(stack, registries);
		if (forms.size() > 1) {
			add(new Box(owner, stack.copy()));
		}
		forms.forEach((form, count) -> add(new Move(owner, there, form, count, item.level().getGameTime())));
	}

	// ---- for the watcher

	/** @return whether it is noted */
	boolean moved(Holder from, Holder to, ItemForm form, long count) {
		if (!kept || deaf) {
			return false;
		}
		Side giver = sideOf(from);
		Side taker = sideOf(to);
		if (giver.equals(taker)) {
			return false;
		}
		add(new Move(giver, taker, form, count, from.level().getGameTime()));
		lastChanges.remove(giver.who());
		lastChanges.remove(taker.who());
		return true;
	}

	/** Of all that a player makes only what stays the same thing concerns the list. */
	void made(Holder player, Map<ItemForm, Long> used, Map<ItemForm, Long> made) {
		if (!kept || deaf || used.size() != 1 || made.size() != 1) {
			return;
		}
		Map.Entry<ItemForm, Long> less = used.entrySet().iterator().next();
		Map.Entry<ItemForm, Long> more = made.entrySet().iterator().next();
		if (less.getKey().item() == more.getKey().item() && less.getValue().equals(more.getValue())) {
			changed(sideOf(player), less.getKey(), more.getKey(), less.getValue());
		}
	}

	private void changed(Side who, ItemForm from, ItemForm to, long count) {
		Map<ItemForm, Long> last = lastChanges.computeIfAbsent(who.who(), key -> new HashMap<>());
		Long number = last.remove(from);
		if (number != null && entries.get((int) (number - first)) instanceof Change before && before.count() == count) {
			entries.set((int) (number - first), new Change(who, before.from(), to, count));
			last.put(to, number);
		}
		else {
			last.put(to, end());
			add(new Change(who, from, to, count));
		}
	}

	void turnedBack(Holder player, ItemForm form, long more, long point) {
		if (kept && !deaf) {
			add(new TurnedBack(sideOf(player), form, more, point, player.level().getGameTime()));
			lastChanges.remove(player.being());
		}
	}

	void parted(Holder player, ItemStack box) {
		if (!kept || deaf) {
			return;
		}
		// an item proof against Stands in it stays where the box is now
		ItemStack rest = StandProofHistory.withoutProof(box, player.level().registryAccess());
		if (!rest.isEmpty()) {
			add(new Box(sideOf(player), rest));
		}
	}

	private void add(Entry entry) {
		entries.add(entry);
		bytes += bytesOf(entry);
	}

	private static Side sideOf(Holder holder) {
		Kind kind = holder.kind();
		BlockPos pos = kind == Kind.PLACE ? oneOfTwo(holder.level(), holder.pos()) : holder.pos();
		GlobalPos at = GlobalPos.of(holder.level().dimension(), pos);
		return new Side(kind, switch (kind) {
			case PLACE -> at;
			case ELSEWHERE -> kind;
			case PLAYER, WORN, BEING, ITEM -> holder.being();
		}, at);
	}

	/** A double chest is opened now by the one half, now by the other. */
	private static BlockPos oneOfTwo(ServerLevel level, BlockPos pos) {
		BlockPos other = level.isLoaded(pos) ? Halves.other(pos, level.getBlockState(pos)) : null;
		return other != null && other.compareTo(pos) < 0 ? other : pos;
	}
}
