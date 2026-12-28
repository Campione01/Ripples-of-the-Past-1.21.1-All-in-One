package rotp.core.client.ui.hamonkit;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * Slots in groups under headings, row by row at a fixed pitch, as the Hamon window's grids lay them out; in a list, one
 * to a row. One strip may be open under the row of an item: a band of the item's own slots at the same pitch, its first
 * cells kept for a lead (a toggle). Places are counted from the grid's top left corner, the scrolled part included.
 * <p>
 * A place is a cell: an item, a slot of the open strip, or the strip's lead. The arrow keys move between cells as 1.16's
 * grid did: left and right along the row, wrapping round it; up and down to the row above or below, the column kept as
 * far as that row reaches, wrapping from the last row to the first; with Ctrl to the row's or the grid's edge.
 */
public final class HamonSlotGrid {
	public enum Move {
		LEFT, RIGHT, UP, DOWN
	}

	public enum Kind {
		ITEM, STRIP, LEAD
	}

	/** The open strip: under item {@code owner}, {@code count} slots after {@code lead} cells kept for its lead. */
	public record Strip(int owner, int count, int lead) {}

	/** The band around an open strip: its rows and a little room above and below. */
	public static final int STRIP_PAD = 3;

	private final int slot;
	private final int height;
	private final List<Integer> headingY = new ArrayList<>();
	private final List<Kind> kinds = new ArrayList<>();
	private final List<Integer> indices = new ArrayList<>();
	private final List<Integer> xs = new ArrayList<>();
	private final List<Integer> ys = new ArrayList<>();
	private final List<Integer> widths = new ArrayList<>();
	private final List<Integer> rowOf = new ArrayList<>();
	private final List<Integer> rowFirst = new ArrayList<>();
	private final List<Integer> rowY = new ArrayList<>();
	private final int stripTop;
	private final int stripBottom;
	private final int items;

	private HamonSlotGrid(int[] groupSizes, int heading, int columns, int pitchX, int pitchY, int slot,
			@Nullable Strip strip, int stripColumns) {
		this.slot = slot;
		int y = 0;
		int item = 0;
		int top = -1;
		int bottom = -1;
		for (int size : groupSizes) {
			headingY.add(y);
			y += heading;
			for (int first = 0; first < size; first += columns) {
				startRow(y);
				int end = Math.min(size, first + columns);
				for (int i = first; i < end; i++) {
					add(Kind.ITEM, item + i, (i - first) * pitchX, y, slot);
				}
				y += pitchY;
				if (strip != null && strip.owner() >= item + first && strip.owner() < item + end) {
					top = y;
					y += STRIP_PAD;
					y = addStrip(strip, stripColumns, pitchX, pitchY, y);
					y += STRIP_PAD;
					bottom = y;
				}
			}
			item += size;
		}
		this.items = item;
		this.stripTop = top;
		this.stripBottom = bottom;
		this.height = y;
	}

	private int addStrip(Strip strip, int columns, int pitchX, int pitchY, int y) {
		int cells = strip.lead() + strip.count();
		int column = 0;
		startRow(y);
		if (strip.lead() > 0) {
			add(Kind.LEAD, 0, 0, y, (strip.lead() - 1) * pitchX + slot);
			column = strip.lead();
		}
		for (int i = 0; i < strip.count(); i++) {
			if (column == columns) {
				y += pitchY;
				startRow(y);
				column = 0;
			}
			add(Kind.STRIP, i, column * pitchX, y, slot);
			column++;
		}
		return cells > 0 ? y + pitchY : y;
	}

	private void startRow(int y) {
		rowFirst.add(kinds.size());
		rowY.add(y);
	}

	private void add(Kind kind, int index, int x, int y, int width) {
		kinds.add(kind);
		indices.add(index);
		xs.add(x);
		ys.add(y);
		widths.add(width);
		rowOf.add(rowFirst.size() - 1);
	}

	/**
	 * {@code groupSizes}: the items of each group in order; {@code heading}: the height of each group's heading line, 0
	 * for none; {@code slot}: the side of a slot, centred in its pitch for the pointer.
	 */
	public static HamonSlotGrid of(int[] groupSizes, int heading, int columns, int pitchX, int pitchY, int slot,
			@Nullable Strip strip, int stripColumns) {
		if (columns < 1 || stripColumns < 1) {
			throw new IllegalArgumentException("no columns");
		}
		if (strip != null && (strip.lead() >= stripColumns || strip.lead() < 0)) {
			throw new IllegalArgumentException("a lead wider than the strip");
		}
		return new HamonSlotGrid(groupSizes, heading, columns, pitchX, pitchY, slot, strip, stripColumns);
	}

	public int height() {
		return height;
	}

	public int items() {
		return items;
	}

	public int groups() {
		return headingY.size();
	}

	public int headingY(int group) {
		return headingY.get(group);
	}

	/** Every cell in reading order, row by row: an open strip's lead and slots come after its owner's row. */
	public int cells() {
		return kinds.size();
	}

	public Kind kind(int cell) {
		return kinds.get(cell);
	}

	/** The item's, the strip slot's, or 0 for the lead. */
	public int index(int cell) {
		return indices.get(cell);
	}

	public int x(int cell) {
		return xs.get(cell);
	}

	public int y(int cell) {
		return ys.get(cell);
	}

	public int width(int cell) {
		return widths.get(cell);
	}

	/** The cell of this item, strip slot or the lead; -1 when there is none. */
	public int cell(Kind kind, int index) {
		for (int i = 0; i < kinds.size(); i++) {
			if (kinds.get(i) == kind && indices.get(i) == index) {
				return i;
			}
		}
		return -1;
	}

	public boolean stripOpen() {
		return stripTop >= 0;
	}

	/** The open strip's band, from under its owner's row; both -1 without one. */
	public int stripTop() {
		return stripTop;
	}

	public int stripBottom() {
		return stripBottom;
	}

	public int rows() {
		return rowY.size();
	}

	public int rowY(int row) {
		return rowY.get(row);
	}

	public int row(int cell) {
		return rowOf.get(cell);
	}

	/** The cells of a row, from its first. */
	public int rowFirst(int row) {
		return rowFirst.get(row);
	}

	public int rowEnd(int row) {
		return row + 1 < rowFirst.size() ? rowFirst.get(row + 1) : kinds.size();
	}

	/** The first row reaching below {@code top}, for drawing only what is in sight; {@link #rows()} when none does. */
	public int firstRowBelow(double top) {
		int low = 0;
		int high = rowY.size();
		while (low < high) {
			int mid = (low + high) >>> 1;
			if (rowY.get(mid) + slot <= top) {
				low = mid + 1;
			}
			else {
				high = mid;
			}
		}
		return low;
	}

	/** The cell under a point, its pitch's room around the slot counting; -1 for none. */
	public int at(double x, double y, int pitchX, int pitchY) {
		double marginX = (pitchX - slot) / 2.0;
		double marginY = (pitchY - slot) / 2.0;
		for (int row = Math.max(0, firstRowBelow(y - marginY) - 1); row < rowY.size(); row++) {
			if (rowY.get(row) - marginY > y) {
				break;
			}
			for (int cell = rowFirst(row); cell < rowEnd(row); cell++) {
				if (x >= xs.get(cell) - marginX && x < xs.get(cell) + widths.get(cell) + marginX
						&& y >= ys.get(cell) - marginY && y < ys.get(cell) + slot + marginY) {
					return cell;
				}
			}
		}
		return -1;
	}

	/** Where an arrow key takes the cursor from {@code cell} (-1: none yet, which starts at the first cell). */
	public int move(int cell, Move move, boolean edge) {
		if (kinds.isEmpty()) {
			return -1;
		}
		if (cell < 0 || cell >= kinds.size()) {
			return 0;
		}
		int row = rowOf.get(cell);
		int first = rowFirst(row);
		int count = rowEnd(row) - first;
		int column = cell - first;
		switch (move) {
		case LEFT:
			return first + (edge ? 0 : Math.floorMod(column - 1, count));
		case RIGHT:
			return first + (edge ? count - 1 : Math.floorMod(column + 1, count));
		default:
			int rows = rowY.size();
			int to = edge ? (move == Move.UP ? 0 : rows - 1) : Math.floorMod(row + (move == Move.UP ? -1 : 1), rows);
			return closest(to, xs.get(cell) + widths.get(cell) / 2);
		}
	}

	// in a row of another width (the strip's lead is two cells), the cell nearest the same x
	private int closest(int row, int centre) {
		int best = rowFirst(row);
		int bestDistance = Integer.MAX_VALUE;
		for (int cell = rowFirst(row); cell < rowEnd(row); cell++) {
			int distance = Math.abs(xs.get(cell) + widths.get(cell) / 2 - centre);
			if (distance < bestDistance) {
				best = cell;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** The scroll that brings {@code top} to {@code bottom} into a view {@code viewport} high, moving as little as it can. */
	public static double reveal(int top, int bottom, double scroll, int viewport) {
		if (bottom - top >= viewport || top < scroll) {
			return top;
		}
		if (bottom > scroll + viewport) {
			return bottom - viewport;
		}
		return scroll;
	}
}
