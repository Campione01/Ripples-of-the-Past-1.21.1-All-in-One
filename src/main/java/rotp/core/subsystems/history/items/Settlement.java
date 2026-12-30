package rotp.core.subsystems.history.items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.subsystems.history.items.MoveList.Born;
import rotp.core.subsystems.history.items.MoveList.Box;
import rotp.core.subsystems.history.items.MoveList.Change;
import rotp.core.subsystems.history.items.MoveList.Crafted;
import rotp.core.subsystems.history.items.MoveList.Entry;
import rotp.core.subsystems.history.items.MoveList.Move;
import rotp.core.subsystems.history.items.MoveList.Parted;
import rotp.core.subsystems.history.items.MoveList.Poured;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.items.MoveList.TurnedBack;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.Item;

/**
 * Reads the end of a {@link MoveList} through once it is known who stays, and finds what is theirs among what goes
 * back.
 *
 * <p>What one who stays takes from there and puts back is not theirs, and what they put there and somebody who stays
 * takes out again is not missing. Used up or destroyed among what goes back, it is still theirs: they had it at the
 * mark.</p>
 */
final class Settlement {
	/**
	 * Things of one form that went over from one side to the other.
	 *
	 * @param from  who gave them
	 * @param form  as they were given; by now they may be worn or named
	 * @param at    where they went
	 * @param since the game time at which they went there
	 * @param swept the loose item swept up on the way here, if any
	 */
	record Piece(Side from, ItemForm form, GlobalPos at, long count, long since, int entry, @Nullable Side swept) {
		private Piece(Side from, ItemForm form, GlobalPos at, long count, long since, int entry) {
			this(from, form, at, count, since, entry, null);
		}

		private Piece of(long part) {
			return new Piece(from, form, at, part, since, entry, swept);
		}

		private Piece movedAt(long time) {
			return new Piece(from, form, at, count, time, entry);
		}

		private Piece movedAlong(Move move) {
			Side item = move.from().kind() == Kind.ITEM && (move.to().kind() == Kind.PLACE
					|| move.to().kind() == Kind.BEING) ? move.from() : swept;
			return item == swept ? this : new Piece(from, form, at, count, since, entry, item);
		}
	}

	@FunctionalInterface
	private interface Visitor {
		void visit(Side who, ItemForm form, Piece piece);
	}

	/** Who has what of the other side, by the form it has now. */
	private static final class Pieces {
		private final Map<Side, Map<ItemForm, List<Piece>>> has = new LinkedHashMap<>();

		private void add(Side who, ItemForm form, Piece piece) {
			has.computeIfAbsent(who, key -> new LinkedHashMap<>()).computeIfAbsent(form, key -> new ArrayList<>())
					.add(piece);
		}

		private List<Piece> of(Side who, ItemForm form) {
			return has.getOrDefault(who, Map.of()).getOrDefault(form, List.of());
		}

		private List<Piece> take(Side who, ItemForm form, long most) {
			return take(who, form, most, piece -> true);
		}

		private List<Piece> take(Side who, ItemForm form, long most, Predicate<Piece> which) {
			return taken(of(who, form), most, which);
		}

		/** What somebody gave after a moment, wherever it is and whatever it looks like now. */
		private List<Piece> takeGivenBy(Side giver, ItemForm form, long most, long after) {
			return takeAnywhere(who -> true, most, piece -> piece.from().equals(giver) && piece.form().equals(form)
					&& piece.since() > after);
		}

		private List<Piece> takeAnywhere(Predicate<Side> holder, long most, Predicate<Piece> which) {
			List<Piece> taken = new ArrayList<>();
			has.forEach((who, forms) -> {
				if (holder.test(who)) {
					forms.values().forEach(pieces -> taken.addAll(taken(pieces, most - total(taken), which)));
				}
			});
			return taken;
		}

		private static List<Piece> taken(List<Piece> pieces, long most, Predicate<Piece> which) {
			List<Piece> taken = new ArrayList<>();
			long left = most;
			for (ListIterator<Piece> each = pieces.listIterator(); left > 0L && each.hasNext();) {
				Piece piece = each.next();
				if (!which.test(piece)) {
					continue;
				}
				if (piece.count() > left) {
					each.set(piece.of(piece.count() - left));
					piece = piece.of(left);
				}
				else {
					each.remove();
				}
				taken.add(piece);
				left -= piece.count();
			}
			return taken;
		}

		private void forEach(Visitor visitor) {
			has.forEach((who, forms) -> forms.forEach(
					(form, pieces) -> pieces.forEach(piece -> visitor.visit(who, form, piece))));
		}
	}

	private final long markTime;
	private final List<Entry> entries;
	private final boolean theirsForGood;
	private int index;
	private final Predicate<Side> stays;
	private final HolderLookup.Provider registries;
	/** What those who go have of those who stay. */
	private final Pieces lent = new Pieces();
	/** What those who stay had lent and have again. */
	private final Pieces home = new Pieces();
	/** What those who stay have of those who go: that is there twice after the rewind. */
	private final Pieces got = new Pieces();
	private final List<Box> boxes = new ArrayList<>();
	private final List<Parted> parted = new ArrayList<>();
	private final List<Entry> remains = new ArrayList<>();

	/** @param markTime the game time of the mark, after which the entries begin */
	Settlement(List<Entry> entries, long markTime, Predicate<Side> stays, HolderLookup.Provider registries, boolean theirsForGood) {
		this.entries = entries;
		this.theirsForGood = theirsForGood;
		this.markTime = markTime;
		this.stays = stays;
		this.registries = registries;
		for (Entry entry : entries) {
			switch (entry) {
				case Move move -> read(move);
				case Change change -> read(change);
				case Box box -> read(box);
				case TurnedBack turned -> read(turned);
				case Born born -> {}
				case Poured poured -> {}
				case Crafted craft -> {}
			}
			index++;
		}
	}

	private boolean reversed(Piece piece) {
		return entries.get(piece.entry()) instanceof Move move && move.how() == MoveList.How.REWIND;
	}

	void reclaim(ReturnedItems returned) {
		returned.clear();
		got.has.forEach((holder, forms) -> {
			Map<ItemForm, Long> wanted = new LinkedHashMap<>();
			forms.forEach((form, pieces) -> pieces.stream().filter(this::reversed)
					.forEach(piece -> HeldItems.add(wanted, form, piece.count())));
			if (wanted.isEmpty()) return;
			Map<ItemForm, Long> left = new LinkedHashMap<>(wanted);
			returned.find(holder, left);
			wanted.forEach((form, count) -> got.take(holder, form, count - left.getOrDefault(form, 0L), this::reversed)
					.forEach(piece -> returned.received(holder, form, piece)));
		});
	}

	List<Piece> got() {
		List<Piece> pieces = new ArrayList<>();
		got.forEach((who, form, piece) -> pieces.add(piece));
		pieces.sort(Comparator.comparingInt(Piece::entry));
		return pieces;
	}

	void refilled(Side place, ItemForm form, long count) {
		if (count > 0L) lent.takeGivenBy(place, form, count, Long.MIN_VALUE);
	}

	/** Spend what was lent before tracing a maker's or builder's own materials. */
	long afterLoans(Side holder, ItemForm form, long count, int before) {
		return count - total(lent.take(holder, form, count, piece -> piece.entry() < before));
	}

	long takeLent(Predicate<Side> holder, Predicate<ItemForm> form, long most) {
		return total(lent.takeAnywhere(holder, most, piece -> form.test(piece.form())));
	}

	/** A hopper empties the item. The watch can then name just the cell where it disappeared. */
	long takeSwept(Predicate<Object> gone, ItemForm form, long most) {
		long taken = takeLent(side -> side.kind() == Kind.ITEM && gone.test(side.who()), form::equals, most);
		return taken + total(lent.takeAnywhere(side -> side.kind() == Kind.PLACE || side.kind() == Kind.BEING, most - taken,
				piece -> piece.form().equals(form) && piece.swept() != null && gone.test(piece.swept().who())));
	}

	void takePlaced(List<Entry> entries, Item item, long count) {
		lent.takeAnywhere(side -> side.kind() == Kind.PLACE, count, piece -> piece.form().item() == item
				&& entries.get(piece.entry()) instanceof Move move && move.how() == MoveList.How.SET);
	}

	void takePlaced(Move move, int entry) {
		lent.take(move.to(), move.form(), 1L, piece -> piece.entry() == entry);
	}

	List<Parted> parted() {
		return parted;
	}

	/** What still holds after the rewind, for the marks that are older than the one it went to. */
	List<Entry> remains() {
		return remains;
	}

	private static long total(List<Piece> pieces) {
		return pieces.stream().mapToLong(Piece::count).sum();
	}

	private void read(Move move) {
		Side from = move.from();
		Side to = move.to();
		ItemForm form = move.form();
		boolean giverStays = stays.test(from);
		boolean takerStays = stays.test(to);
		if (giverStays) {
			home.take(from, form, move.count());
		}
		if (giverStays && takerStays) {
			got.take(from, form, move.count()).forEach(piece -> got.add(to, form, piece.movedAt(move.time())));
			remains.add(move);
		}
		else if (giverStays) {
			long own = move.count() - total(got.take(from, form, move.count(),
					piece -> !theirsForGood || piece.from().equals(to) || reversed(piece)));
			if (own > 0L) {
				lent.add(to, form, new Piece(from, form, to.at(), own, move.time(), index));
			}
		}
		else if (takerStays) {
			// their own first
			List<Piece> back = lent.take(from, form, move.count(), piece -> piece.from().equals(to));
			back.forEach(piece -> home.add(to, form, piece.movedAt(move.time())));
			long left = move.count() - total(back);
			for (Piece piece : lent.take(from, form, left)) {
				// one who stays has got it from another, by way of what goes back
				left -= piece.count();
				remains.add(new Move(piece.from(), to, piece.form(), piece.count(), move.time()));
				if (!piece.form().equals(form)) {
					remains.add(new Change(to, piece.form(), form, piece.count()));
				}
			}
			if (left > 0L) {
				got.add(to, form, new Piece(from, form, to.at(), left, move.time(), index));
			}
		}
		else {
			lent.take(from, form, move.count()).forEach(piece -> lent.add(to, form, theirsForGood ? piece.movedAlong(move) : piece));
		}
	}

	private void read(Change change) {
		if (stays.test(change.who())) {
			convert(got, change);
			convert(home, change);
			remains.add(change);
		}
		else {
			convert(lent, change);
		}
	}

	private static void convert(Pieces pieces, Change change) {
		pieces.take(change.who(), change.from(), change.count())
				.forEach(piece -> pieces.add(change.who(), change.to(), piece));
	}

	private void read(Box box) {
		if (stays.test(box.who())) {
			boxes.add(box);
			remains.add(box);
		}
	}

	private void read(TurnedBack turned) {
		Side who = turned.who();
		ItemForm form = turned.form();
		if (!stays.test(who)) {
			return;
		}
		if (turned.more() > 0L) {
			// what they had given away after that point is with them again; the rest they had used up, and it is theirs
			List<Piece> back = lent.takeGivenBy(who, form, turned.more(), turned.point());
			back.forEach(piece -> home.add(who, form, piece.movedAt(turned.time())));
			long left = turned.more() - total(back);
			if (left > 0L) {
				remains.add(new TurnedBack(who, form, left, turned.point(), turned.time()));
			}
			return;
		}
		Predicate<Piece> cameLater = piece -> piece.since() > turned.point();
		long left = -turned.more();
		left -= total(got.take(who, form, left, cameLater));
		List<Piece> away = home.take(who, form, left, cameLater);
		away.forEach(piece -> lent.add(who, form, piece.movedAt(turned.time())));
		left -= total(away);
		// the rest came out of nothing after that point and went there again, but at a later mark they had it
		if (left > 0L && turned.point() < markTime) {
			lent.add(who, form, new Piece(who, form, who.at(), left, turned.time(), index));
		}
	}

	void settle() {
		Pieces owed = new Pieces();
		lent.forEach((who, form, piece) -> {
			// whoever has as many from there is even
			long even = theirsForGood ? 0L : total(got.take(piece.from(), piece.form(), piece.count()));
			if (piece.count() > even) {
				owed.add(piece.from(), piece.form(), piece.of(piece.count() - even));
			}
		});
		got.forEach((who, form, piece) -> remains.add(new Move(piece.from(), who, form, piece.count(), piece.since())));

		// the last first: what is in a box may be another than when it was given away the time before
		for (Box box : boxes.reversed()) {
			Map<ItemForm, Long> forms = HeldItems.counted(box.stack(), registries);
			if (forms.entrySet().stream()
					.allMatch(form -> total(owed.of(box.who(), form.getKey())) >= form.getValue())) {
				List<Piece> pieces = new ArrayList<>();
				forms.forEach((form, count) -> pieces.addAll(owed.take(box.who(), form, count)));
				parted.add(new Parted(box.who(), pieces.getFirst().at(), box.stack(), pieces.getFirst().entry()));
			}
		}
		owed.forEach((who, form, piece) -> {
			for (long left = piece.count(); left > 0L; left -= Integer.MAX_VALUE) {
				parted.add(new Parted(who, piece.at(), form.stack((int) Math.min(left, Integer.MAX_VALUE)), piece.entry()));
			}
		});
	}
}
