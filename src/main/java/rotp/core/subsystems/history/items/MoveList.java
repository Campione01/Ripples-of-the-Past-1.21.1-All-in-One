package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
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
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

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

	sealed interface Entry permits Move, Change, Box, TurnedBack, Born, Poured, Crafted {}

	/**
	 * A throw that changed its item is paid back in the form it left the hand, unlike a drop that can stay. What a creature
	 * has on it as it turns is TURNED from the old body to the new one.
	 */
	enum How { TRANSFER, SET, DROP, BARTER, REWIND, HOPPER, THROWN, TURNED }

	/** @param time the game time */
	record Move(Side from, Side to, ItemForm form, long count, long time, How how) implements Entry {
		Move(Side from, Side to, ItemForm form, long count, long time) {
			this(from, to, form, count, time, How.TRANSFER);
		}
	}

	/** Extra origins are read only by a square that asks for them. */
	record Born(Move move) implements Entry {}
	record Poured(Side who, Fluid emptied, Fluid filled) implements Entry {}
	record Crafted(Side who, ItemForm result, long count, Map<ItemForm, Long> used) implements Entry {}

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
	public record Parted(Side owner, GlobalPos at, ItemStack stack, int entry) {
		public Parted(Side owner, GlobalPos at, ItemStack stack) {
			this(owner, at, stack, -1);
		}
	}

	private final List<Entry> entries = new ArrayList<>();
	/** Only where another rewind cut the shared list. New transfers still go into the same tail for everybody. */
	private final Map<WholeWorldSessionImpl, List<Entry>> beforeCut = new IdentityHashMap<>();
	/** The number of the first entry that is still kept. They are numbered through while the server runs. */
	private long first;
	private long bytes;
	private boolean kept;
	private boolean deaf;
	private boolean notesOrigins;
	private final Map<GlobalPos, GlobalPos> halves = new HashMap<>();
	/**
	 * Which entry a thing of somebody last changed in, by what it became: if it changes again, that is still one
	 * change.
	 */
	private final Map<Object, Map<ItemForm, Long>> lastChanges = new HashMap<>();
	/** Each machine route keeps its count between marks, even when several machines share one chest. */
	private record Route(Side from, Side to, ItemForm form) {}
	private final Map<Route, Integer> routes = new HashMap<>();

	private void endRuns() {
		routes.clear();
		lastChanges.clear();
	}

	// ---- for the sessions

	/** Let go of entries older than the oldest mark. Return whether any mark needs origins, even during a rewind. */
	boolean keepFor(Collection<WholeWorldSessionImpl> sessions) {
		beforeCut.keySet().removeIf(mark -> !sessions.contains(mark));
		kept = !sessions.isEmpty();
		notesOrigins = sessions.stream().anyMatch(WholeWorldSessionImpl::ofSquare);
		if (!notesOrigins) {
			halves.clear();
		}
		long oldest = end();
		for (WholeWorldSessionImpl session : sessions) {
			oldest = Math.min(oldest, session.movesAtMark());
		}
		List<Entry> older = entries.subList(0, (int) (oldest - first));
		if (!older.isEmpty()) {
			older.forEach(entry -> bytes -= bytesOf(entry));
			older.clear();
			first = oldest;
			endRuns();
		}
		if (!ItemWatcher.surviving) {
			routes.clear();
		}
		return notesOrigins;
	}

	boolean isKept() {
		return kept;
	}

	/** The number of the first entry that comes after a mark taken now. */
	public long mark() {
		endRuns();
		return end();
	}

	private long end() {
		return first + entries.size();
	}

	public long bytes() {
		// One route key, index and map entry per active run.
		return bytes + 96L * routes.size();
	}

	/** A private prefix and the still shared entries, in insertion order even in the tick of the mark. */
	public MoveList forMark(WholeWorldSessionImpl mark) {
		List<Entry> prefix = beforeCut.get(mark);
		if (prefix == null) return this;
		MoveList view = new MoveList();
		view.first = mark.movesAtMark();
		view.entries.addAll(prefix);
		view.entries.addAll(since(view.first));
		view.halves.putAll(halves);
		return view;
	}

	private void prefix(WholeWorldSessionImpl mark, List<Entry> held) {
		List<Entry> old = held.isEmpty() ? beforeCut.remove(mark) : beforeCut.put(mark, held);
		long was = old == null ? 0L : old.stream().mapToLong(MoveList::bytesOf).sum();
		mark.grow(held.stream().mapToLong(MoveList::bytesOf).sum() - was);
	}

	/** Provisioned with the transaction. No cursor or entry is changed until commit. */
	public record Cut(List<Parted> parted, Runnable commit) {}

	public Cut prepareCut(WholeWorldSessionImpl target, Collection<WholeWorldSessionImpl> sessions, long now,
			Predicate<Side> stays, HolderLookup.Provider registries, @Nullable Origins origins, @Nullable ReturnedItems returned,
			@Nullable MachineReturns machines) {
		long at = target.movesAtMark();
		List<Entry> changes = forMark(target).since(at);
		Settlement settlement = origins != null ? origins.settlement()
				: new Settlement(changes, target.markGameTime(), stays, registries, false);
		settlement.settle();
		List<Entry> earlier = machines == null ? List.of() : machines.reversed(changes, now);
		Map<WholeWorldSessionImpl, List<Entry>> holding = new IdentityHashMap<>();
		for (WholeWorldSessionImpl mark : sessions) {
			if (mark == target || !mark.recording() || !mark.request().survivesRewinds()
					&& !target.request().survivesRewinds() && !beforeCut.containsKey(mark)) continue;
			List<Entry> own = forMark(mark).since(mark.movesAtMark());
			List<Entry> after = afterReturn(own, changes, stays, now);
			after.addAll(earlier);
			// GiveBack pays those who stayed. Put the return before any further transfer to a bag or the ground.
			for (Parted paid : settlement.parted()) {
				Entry entry = changes.get(paid.entry());
				if (entry instanceof Move move) {
					HeldItems.counted(paid.stack(), registries).forEach((form, count) ->
							after.add(new Move(move.to(), move.from(), form, count, now, How.REWIND)));
				}
			}
			if (returned != null) after.addAll(returned.transfers());
			holding.put(mark, after);
		}
		return new Cut(settlement.parted(), () -> {
			List<Entry> cut = since(at);
			cut.forEach(entry -> bytes -= bytesOf(entry));
			cut.clear();
			endRuns();
			settlement.remains().forEach(this::add);
			if (beforeCut.containsKey(target)) prefix(target, List.of());
			holding.forEach((mark, held) -> {
				if (mark.recording()) {
					mark.movesAtMark(end());
					prefix(mark, held);
				}
			});
		});
	}

	/** A transfer after both marks cancels in place. One before this mark now runs the other way. */
	private static List<Entry> afterReturn(List<Entry> own, List<Entry> changes, Predicate<Side> stays, long now) {
		Set<Entry> common = Collections.newSetFromMap(new IdentityHashMap<>());
		common.addAll(own);
		List<Entry> reverse = new ArrayList<>();
		for (Entry entry : changes.reversed()) {
			Entry actual = entry instanceof Born born ? born.move() : entry;
			if (actual instanceof Move move && !stays.test(move.from()) && !stays.test(move.to())) {
				if (!common.remove(entry)) {
					reverse.add(new Move(move.to(), move.from(), move.form(), move.count(), now, How.REWIND));
				}
			}
			else if (actual instanceof Change change && !stays.test(change.who())) {
				if (!common.remove(entry)) {
					reverse.add(new Change(change.who(), change.to(), change.from(), change.count()));
				}
			}
			else if (actual instanceof Box box && !stays.test(box.who())
					|| actual instanceof Crafted craft && !stays.test(craft.who())
					|| actual instanceof Poured poured && !stays.test(poured.who())
					|| actual instanceof TurnedBack back && !stays.test(back.who())) {
				common.remove(entry);
			}
		}
		List<Entry> kept = new ArrayList<>(common.size() + reverse.size());
		own.stream().filter(common::contains).forEach(kept::add);
		kept.addAll(reverse);
		return kept;
	}

	public void reclaim(WholeWorldSessionImpl session, Predicate<Side> stays, HolderLookup.Provider registries,
			ReturnedItems returned) {
		new Settlement(since(session.movesAtMark()), session.markGameTime(), stays, registries, false).reclaim(returned);
	}

	public boolean hasOwnHistory(WholeWorldSessionImpl mark) {
		return mark.request().survivesRewinds() || beforeCut.containsKey(mark);
	}

	private static long bytesOf(Entry entry) {
		if (entry instanceof Crafted craft) return BYTES_PER_ENTRY * (1 + craft.used().size());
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
		return placesSince(mark, false);
	}

	public Set<GlobalPos> placesSince(long mark, boolean origins) {
		Set<GlobalPos> places = new HashSet<>();
		for (Entry entry : since(mark)) {
			if (origins && entry instanceof Born born) entry = born.move();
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

	boolean notesOrigins() {
		return notesOrigins && !deaf;
	}

	@Nullable
	GlobalPos otherHalf(GlobalPos place) {
		return halves.get(place);
	}

	List<Entry> since(long mark) {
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
		return takeBack(mark, markTime, stays, registries, null);
	}

	public List<Parted> takeBack(long mark, long markTime, Predicate<Side> stays, HolderLookup.Provider registries,
			@Nullable Origins origins) {
		List<Entry> undone = since(mark);
		Settlement settlement = origins != null ? origins.settlement() : new Settlement(undone, markTime, stays, registries, false);
		settlement.settle();
		undone.forEach(entry -> bytes -= bytesOf(entry));
		undone.clear();
		endRuns();
		settlement.remains().forEach(this::add);
		return settlement.parted();
	}

	/**
	 * Puts the entries since a mark into the order of time: after {@link #takeBack} what those who stay have from there
	 * stands last, whenever they got it. A change or a box stays behind what came before it.
	 */
	public void sortSince(long mark) {
		endRuns();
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
			case Born born -> ifNone;
			case Poured poured -> ifNone;
			case Crafted craft -> ifNone;
		};
	}

	/** What was given back lies on the ground. It is still theirs, for another rewind may take it away. */
	void laid(Side owner, Holder item, ItemStack stack, HolderLookup.Provider registries) {
		putBack(owner, sideOf(item), stack, registries, item.level().getGameTime());
	}

	public void putBack(Side owner, Side there, ItemStack stack, HolderLookup.Provider registries, long time) {
		Map<ItemForm, Long> forms = HeldItems.counted(stack, registries);
		if (forms.size() > 1) {
			add(new Box(owner, stack.copy()));
		}
		forms.forEach((form, count) -> add(new Move(owner, there, form, count, time)));
	}

	// ---- for the watcher

	/** @return whether it is noted */
	boolean moved(Holder from, Holder to, ItemForm form, long count) {
		return moved(from, to, form, count, How.TRANSFER);
	}

	boolean moved(Holder from, Holder to, ItemForm form, long count, How how) {
		if (!kept || deaf) {
			return false;
		}
		Side giver = sideOf(from);
		Side taker = sideOf(to);
		if (giver.equals(taker)) {
			return false;
		}
		add(new Move(giver, taker, form, count, from.level().getGameTime(), how));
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
		else if (notesOrigins && less.getKey().item() instanceof BucketItem emptied
				&& more.getKey().item() instanceof BucketItem filled && emptied.content != filled.content) {
			add(new Poured(sideOf(player), emptied.content, filled.content));
		}
	}

	void crafted(Holder player, ItemForm result, long count, Map<ItemForm, Long> used) {
		add(new Crafted(sideOf(player), result, count, used));
	}

	void born(Holder from, Holder to, ItemForm form, long count, How how) {
		add(new Born(new Move(sideOf(from), sideOf(to), form, count, from.level().getGameTime(), how)));
	}

	void changed(Side who, ItemForm from, ItemForm to, long count) {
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
		if (entry instanceof Move move && move.how() == How.HOPPER) {
			Route route = new Route(move.from(), move.to(), move.form());
			Integer index = routes.get(route);
			if (index != null) {
				Move old = (Move) entries.get(index);
				if (old.from().at().equals(move.from().at()) && old.to().at().equals(move.to().at())) {
					entries.set(index, new Move(old.from(), old.to(), old.form(), old.count() + move.count(),
							old.time(), How.HOPPER));
					return;
				}
			}
			routes.put(route, entries.size());
		}
		else if (!routes.isEmpty()) {
			switch (entry) {
				case Move move -> {
					endRun(move.from(), move.form());
					endRun(move.to(), move.form());
				}
				case Born born -> {
					endRun(born.move().from(), born.move().form());
					endRun(born.move().to(), born.move().form());
				}
				case Change change -> {
					endRun(change.who(), change.from());
					endRun(change.who(), change.to());
				}
				case TurnedBack back -> endRun(back.who(), back.form());
				case Box box -> {}
				case Crafted craft -> {}
				case Poured poured -> {}
			}
		}
		entries.add(entry);
		bytes += bytesOf(entry);
	}

	private void endRun(Side holder, ItemForm form) {
		if (holder.kind() == Kind.PLACE || holder.kind() == Kind.BEING || holder.kind() == Kind.ITEM) {
			routes.keySet().removeIf(route -> route.form().equals(form)
					&& (route.from().equals(holder) || route.to().equals(holder)));
		}
	}

	Side sideOf(Holder holder) {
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
	private BlockPos oneOfTwo(ServerLevel level, BlockPos pos) {
		BlockPos other = level.isLoaded(pos) ? Halves.other(pos, level.getBlockState(pos)) : null;
		if (notesOrigins && other != null) {
			halves.put(GlobalPos.of(level.dimension(), pos), GlobalPos.of(level.dimension(), other));
			halves.put(GlobalPos.of(level.dimension(), other), GlobalPos.of(level.dimension(), pos));
		}
		return other != null && other.compareTo(pos) < 0 ? other : pos;
	}
}
