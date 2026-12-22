package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.client.AttackIndicatorStatus;

/**
 * The default layout of one pass: each stack's members placed in order, each kept at its default box unless it comes
 * too close to one placed before it or covers one of the stack's vanilla boxes or a box an earlier stack placed; the boss
 * bars, with the rows under them (under the effect icons where a row would reach those) and the top-right stack keeping
 * off them, moved right, never down, off the top-left column, and what of the column they still lie on where they had to
 * stop moved down under them (all of it where the column then still ends above what lies under it, else what starts
 * within their span); a top-centre or top-right member that going down would reach the crosshair moved sideways the
 * least it can to stay above it, else beside it as high as it can, else on under it; a line over the action bar that the
 * crosshair holds on the top band moved sideways off it; and the XP slot given to one claimant.
 */
public final class HudPacker {
	/** Stand-ins for vanilla's own occupants of the XP slot. */
	public static final String VANILLA_JUMP_METER = "minecraft:jump_meter";
	public static final String VANILLA_EXPERIENCE = "minecraft:experience_bar";
	public static final int JUMP_METER_PRIORITY = 4;
	public static final int VANILLA_EXPERIENCE_PRIORITY = 9;
	/** A member that still collides after this many moves stays where the last move put it. */
	static final int MAX_MOVES = 8;
	/** What the boss-bar stack keeps between itself and the column it clears, and what stops it on the right. */
	static final int BOSS_BAR_CLEARANCE = 4;

	/**
	 * The order stacks pack in. A later stack keeps off the boxes the earlier ones placed, where it really covers one: the
	 * bottom-left corner moves up from the hotbar's side slots on a narrow screen, and the lines over the action bar from it.
	 */
	static final List<HudStack> PACK_ORDER = List.of(HudStack.HOTBAR_RIGHT, HudStack.HOTBAR_LEFT, HudStack.CROSSHAIR_RIGHT,
			HudStack.CROSSHAIR_LEFT, HudStack.CROSSHAIR_BELOW, HudStack.TOP_LEFT, HudStack.TOP_RIGHT, HudStack.TOP_CENTRE,
			HudStack.BOTTOM_LEFT, HudStack.MESSAGES);

	/**
	 * Members in placing order: tier, the core before add-ons, the one whose default box the stack reaches first (the upper
	 * one in a stack that goes down), then by id. {@code starts}: each member's reserved box at its default place.
	 */
	static Comparator<HudSpec> order(HudStack stack, Map<String, HudBox> starts) {
		return Comparator.comparing(HudSpec::tier)
				.thenComparing(spec -> !spec.isCore())
				.thenComparingInt(spec -> lead(starts.get(spec.id()), stack))
				.thenComparing(HudSpec::id);
	}

	/** Where a box starts along the stack's direction. */
	static int lead(HudBox box, HudStack stack) {
		return switch (stack.direction()) {
			case DOWN -> box.y();
			case UP -> -box.bottom();
			case RIGHT -> box.x();
			case LEFT -> -box.right();
		};
	}

	private HudPacker() {}

	/**
	 * {@code bossBarShift}: how far right the boss-bar stack is drawn ({@link #bossBarShift(HudBox, List, List, int)});
	 * {@code bossBars}: its box there, vanilla's bars and the members' boss-bar rows.
	 */
	public record Result(Map<String, HudBox> packed, Map<String, HudBox> defaults, Set<String> slotLosers,
			String slotWinner, boolean hidesVanillaExperience, boolean hidesJumpMeter, int bossBarShift, HudBox bossBars) {
		/** How far packing moved this member's box: 0, 0 for one it left alone or never saw. */
		public int[] shift(String id) {
			HudBox at = packed.get(id);
			HudBox from = defaults.get(id);
			if (at == null || from == null) {
				return new int[] {0, 0};
			}
			return new int[] {at.x() - from.x(), at.y() - from.y()};
		}

		public boolean pushed(String id) {
			int[] shift = shift(id);
			return shift[0] != 0 || shift[1] != 0;
		}
	}

	/**
	 * {@code shown}: whether a spec shows this pass (asked once each); {@code moved}: whether the player placed it, which
	 * takes it out of its stack and out of the XP slot's choice.
	 */
	public static Result pack(HudFrame frame, Collection<HudSpec> specs, Predicate<HudSpec> shown, Predicate<String> moved) {
		Map<HudStack, List<HudSpec>> members = new EnumMap<>(HudStack.class);
		List<HudSpec> claimants = new ArrayList<>();
		Set<String> movedShownClaimants = new HashSet<>();
		int movedBest = Integer.MAX_VALUE;
		for (HudSpec spec : specs) {
			boolean isShown = shown.test(spec);
			if (!isShown) {
				continue;
			}
			boolean isMoved = moved.test(spec.id());
			if (spec.xpSlot() > 0) {
				if (isMoved) {
					movedShownClaimants.add(spec.id());
					movedBest = Math.min(movedBest, spec.xpSlot());
				}
				else {
					claimants.add(spec);
				}
			}
			if (spec.stack() != null && !isMoved) {
				members.computeIfAbsent(spec.stack().resolve(frame.mainArmRight()), stack -> new ArrayList<>()).add(spec);
			}
		}

		Map<String, HudBox> starts = new HashMap<>();
		for (List<HudSpec> stack : members.values()) {
			for (HudSpec spec : stack) {
				starts.put(spec.id(), spec.reserved(frame));
			}
		}
		Stacks stacks = packStacks(frame, members, starts, FIND_SHIFT, Map.of(), true);
		if (stacks.barsOnColumn()) {
			// the bars went as far right as they may and still lie on the column: what they lie on goes down under them,
			// the whole column where it then still ends above what lies under it, else what starts within the bars' span
			Stacks whole = packStacks(frame, members, starts, stacks.bossShift(), stacks.packed(), true);
			List<HudSpec> column = members.getOrDefault(HudStack.TOP_LEFT, List.of());
			stacks = columnFits(column, starts, whole.packed(), under(frame, members, stacks.packed())) ? whole
					: packStacks(frame, members, starts, stacks.bossShift(), stacks.packed(), false);
		}

		claimants.sort(Comparator.comparingInt(HudSpec::xpSlot).thenComparing(HudSpec::id));
		int vanillaPriority = frame.jumpableVehicle() ? JUMP_METER_PRIORITY : VANILLA_EXPERIENCE_PRIORITY;
		HudSpec best = claimants.isEmpty() ? null : claimants.get(0);
		boolean modWins = best != null && best.xpSlot() < vanillaPriority;
		String winner = modWins ? best.id() : frame.jumpableVehicle() ? VANILLA_JUMP_METER : VANILLA_EXPERIENCE;
		Set<String> losers = new HashSet<>();
		for (HudSpec claimant : claimants) {
			if (!claimant.id().equals(winner)) {
				losers.add(claimant.id());
			}
		}
		boolean hidesExperience = modWins || !movedShownClaimants.isEmpty();
		int hidingPriority = Math.min(modWins ? best.xpSlot() : Integer.MAX_VALUE, movedBest);
		boolean hidesJump = frame.jumpableVehicle() && hidingPriority < JUMP_METER_PRIORITY;
		return new Result(stacks.packed(), stacks.defaults(), losers, winner, hidesExperience, hidesJump, stacks.bossShift(),
				stacks.bossBars());
	}

	/**
	 * Whether the top-left column as packed still ends above what lies under it ({@link #under}): no box of what stays in
	 * it goes down past the top of one of those boxes it crosses (at 480 wide the bars' band crosses the crosshair's).
	 * Neither a member that comes and goes nor a last row that hangs under another one (the classic toggles under the
	 * skill bar) decides it.
	 */
	static boolean columnFits(List<HudSpec> column, Map<String, HudBox> starts, Map<String, HudBox> packed,
			List<HudBox> under) {
		for (HudSpec spec : column) {
			if (spec.tier() == HudTier.TRANSIENT || hangsUnderLastRow(spec, column, starts)) {
				continue;
			}
			HudBox start = starts.get(spec.id());
			HudBox box = packed.get(spec.id());
			for (HudBox floor : under) {
				if (!box.isEmpty() && !floor.isEmpty() && crossesX(box, floor) && box.bottom() > start.bottom()
						&& box.bottom() > floor.y()) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * What the top-left column going down under the boss bars must not reach: the crosshair's area, the action bar, the
	 * status rows with the hotbar under them, and the bottom-left corner and the lines over the action bar where they were
	 * packed with the column still in its place ({@code packed}).
	 */
	static List<HudBox> under(HudFrame frame, Map<HudStack, List<HudSpec>> members, Map<String, HudBox> packed) {
		HudBox hotbar = frame.ref(HudRef.HOTBAR);
		List<HudBox> boxes = new ArrayList<>(List.of(crosshairArea(frame), frame.ref(HudRef.ACTION_BAR), HudBox.ofEdges(
				hotbar.x(), Math.min(hotbar.y(), frame.ref(HudRef.STATUS_TOP).y()), hotbar.right(), hotbar.bottom())));
		for (HudStack stack : List.of(HudStack.BOTTOM_LEFT, HudStack.MESSAGES)) {
			for (HudSpec spec : members.getOrDefault(stack, List.of())) {
				boxes.add(packed.get(spec.id()));
			}
		}
		return boxes;
	}

	private static boolean hangsUnderLastRow(HudSpec spec, List<HudSpec> column, Map<String, HudBox> starts) {
		if (spec.tier() != HudTier.LAST) {
			return false;
		}
		HudBox box = starts.get(spec.id());
		for (HudSpec other : column) {
			HudBox row = starts.get(other.id());
			if (other != spec && other.tier() == HudTier.LAST && crossesX(box, row) && box.y() >= row.bottom()) {
				return true;
			}
		}
		return false;
	}

	/** {@link #packStacks}: no move given, it finds the boss bars' own. */
	private static final int FIND_SHIFT = -1;

	/** The stacks packed: {@code barsOnColumn}, whether the boss bars where they are drawn lie on a top-left box. */
	private record Stacks(Map<String, HudBox> packed, Map<String, HudBox> defaults, int bossShift, HudBox bossBars,
			boolean barsOnColumn) {}

	/**
	 * Every stack in {@link #PACK_ORDER}. {@code heldShift}: the boss bars' move an earlier packing found, which they keep,
	 * the top-left column packing under them where they are drawn; {@link #FIND_SHIFT} to find the move. {@code before}:
	 * that packing's boxes: what lay under a column member the bars take down stays under it, as the room it leaves
	 * stays clear for the members placed after it. {@code wholeColumn}: every column member keeps off the held bars, else
	 * only one whose default box starts within their span, where vanilla draws them.
	 */
	private static Stacks packStacks(HudFrame frame, Map<HudStack, List<HudSpec>> members, Map<String, HudBox> starts,
			int heldShift, Map<String, HudBox> before, boolean wholeColumn) {
		Map<String, HudBox> packed = new HashMap<>();
		Map<String, HudBox> defaults = new HashMap<>();
		Map<HudStack, List<HudBox>> placedIn = new EnumMap<>(HudStack.class);
		List<HudBox> earlier = new ArrayList<>();
		// vanilla's bars and the boss-bar rows under them (and under the effect icons a row would reach) move right as one,
		// then the other members pack under them
		HudBox vanilla = frame.ref(HudRef.BOSS_BARS);
		List<HudSpec> centre = new ArrayList<>(members.getOrDefault(HudStack.TOP_CENTRE, List.of()));
		centre.sort(order(HudStack.TOP_CENTRE, starts));
		List<HudSpec> rowSpecs = new ArrayList<>();
		List<HudBox> rows = new ArrayList<>();
		HudBox stackBox = vanilla;
		for (HudSpec spec : centre) {
			if (spec.bossBarRows()) {
				HudBox row = place(starts.get(spec.id()), List.of(vanilla, frame.ref(HudRef.EFFECTS)), rows, HudStack.TOP_CENTRE);
				rowSpecs.add(spec);
				rows.add(row);
				stackBox = stackBox.union(row);
			}
		}
		int bossShift = 0;
		HudBox bossBars = HudBox.EMPTY;
		HudBox heldBars = heldShift != FIND_SHIFT ? stackBox.moved(heldShift, 0) : HudBox.EMPTY;
		for (HudStack stack : PACK_ORDER) {
			List<HudSpec> inOrder = new ArrayList<>(stack == HudStack.TOP_CENTRE ? centre : members.getOrDefault(stack, List.of()));
			if (inOrder.isEmpty() && stack != HudStack.TOP_CENTRE) {
				continue;
			}
			inOrder.sort(order(stack, starts));
			List<HudBox> obstacles;
			List<HudBox> placed = new ArrayList<>();
			if (stack == HudStack.TOP_CENTRE) {
				List<HudBox> ahead = new ArrayList<>(placedIn.getOrDefault(HudStack.TOP_RIGHT, List.of()));
				ahead.add(frame.ref(HudRef.EFFECTS));
				bossShift = heldShift != FIND_SHIFT ? heldShift
						: bossBarShift(stackBox, placedIn.getOrDefault(HudStack.TOP_LEFT, List.of()), ahead, frame.width());
				bossBars = stackBox.moved(bossShift, 0);
				// the other members go under the rows both where vanilla puts them and where they are drawn: a move never lifts one;
				// they keep off the effect icons as the rows do
				obstacles = new ArrayList<>();
				obstacles.add(vanilla.union(vanilla.moved(bossShift, 0)));
				obstacles.add(frame.ref(HudRef.EFFECTS));
				for (int i = 0; i < rowSpecs.size(); i++) {
					String id = rowSpecs.get(i).id();
					HudBox row = rows.get(i).moved(bossShift, 0);
					defaults.put(id, starts.get(id));
					packed.put(id, row);
					placed.add(row);
					obstacles.add(rows.get(i).union(row));
				}
				inOrder.removeAll(rowSpecs);
			}
			else {
				obstacles = obstacles(stack, frame);
				if (stack == HudStack.TOP_RIGHT && !heldBars.isEmpty()) {
					// the column moved under the bars may leave the top-right stack room in their rows,
					// which it no longer sees
					obstacles.add(heldBars);
				}
				else if (stack == HudStack.TOP_RIGHT) {
					// the bars and their rows where vanilla puts them: they move only right, as far as what this stack
					// places beside them lets them
					obstacles.add(vanilla);
					obstacles.addAll(rows);
				}
			}
			obstacles.addAll(earlier);
			for (HudSpec spec : inOrder) {
				HudBox start = starts.get(spec.id());
				List<HudBox> against = obstacles;
				if (stack == HudStack.TOP_LEFT && !heldBars.isEmpty() && (wholeColumn || start.x() >= stackBox.x())) {
					against = new ArrayList<>(obstacles);
					against.add(heldBars);
				}
				HudBox box = place(start, against, placed, stack, reach(stack, frame));
				if (ROUND_CROSSHAIR.contains(stack) && !box.equals(start) && reachesCrosshair(box, crosshairArea(frame))) {
					box = aside(start, box, against, placed, stack, frame);
				}
				else if (stack == HudStack.MESSAGES) {
					box = lineAside(start, box, against, placed, topBand(placedIn), frame);
				}
				HudBox was = stack == HudStack.TOP_LEFT ? before.get(spec.id()) : null;
				if (was != null && box.y() > was.y()) {
					obstacles.add(HudBox.ofEdges(was.x(), was.y(), was.right(), box.y()));
				}
				defaults.put(spec.id(), start);
				packed.put(spec.id(), box);
				placed.add(box);
			}
			placedIn.put(stack, placed);
			earlier.addAll(placed);
		}
		boolean barsOnColumn = false;
		for (HudBox box : placedIn.getOrDefault(HudStack.TOP_LEFT, List.of())) {
			barsOnColumn |= box.overlaps(bossBars);
		}
		return new Stacks(packed, defaults, bossShift, bossBars, barsOnColumn);
	}

	/**
	 * How far right the boss-bar stack moves this pass ({@code stack}: its box where vanilla draws it, its rows under it
	 * included): just far enough to clear by {@link #BOSS_BAR_CLEARANCE} each top-left {@code column} box that reaches into
	 * its rows, and no farther than the screen's edge and, on its rows, what lies ahead of it allow: the {@code ahead}
	 * boxes (vanilla's effect icons, the top-right stack) and a column box that starts past its right end. Never left and
	 * never down: 0 when no column box is in its way, or when something ahead already touches it.
	 */
	static int bossBarShift(HudBox stack, List<HudBox> column, List<HudBox> ahead, int screenWidth) {
		if (stack.isEmpty()) {
			return 0;
		}
		int wanted = 0;
		int room = screenWidth - stack.right();
		for (HudBox box : column) {
			if (box.isEmpty() || !crossesY(box, stack)) {
				continue;
			}
			if (box.x() < stack.right()) {
				wanted = Math.max(wanted, box.right() + BOSS_BAR_CLEARANCE - stack.x());
			}
			else {
				room = Math.min(room, box.x() - BOSS_BAR_CLEARANCE - stack.right());
			}
		}
		if (wanted == 0) {
			return 0;
		}
		for (HudBox box : ahead) {
			if (!box.isEmpty() && crossesY(box, stack)) {
				room = Math.min(room, box.x() - BOSS_BAR_CLEARANCE - stack.right());
			}
		}
		return Math.max(0, Math.min(wanted, room));
	}

	static HudBox place(HudBox start, List<HudBox> obstacles, List<HudBox> placed, HudStack stack) {
		return place(start, obstacles, placed, stack, NO_REACH);
	}

	/** The top stacks whose members may pile down to the crosshair; the top-left column follows {@link #columnFits}. */
	static final Set<HudStack> ROUND_CROSSHAIR = Set.of(HudStack.TOP_CENTRE, HudStack.TOP_RIGHT);

	/** Whether a box over the crosshair's {@code area} goes down onto it or past its top. */
	static boolean reachesCrosshair(HudBox box, HudBox area) {
		return crossesX(box, area) && box.bottom() > area.y();
	}

	/**
	 * Where a top-centre or top-right member goes whose move down from {@code start} ends on or past the crosshair
	 * ({@code down}): the fewest pixels sideways, the right first, to where its move down from its default height ends
	 * above the crosshair's area, clear of what it keeps off (the effect icons among them); where none does, to where it
	 * ends beside the area highest, still above the action bar and the hotbar with the status rows where it is over them;
	 * where neither is, on under the crosshair.
	 */
	private static HudBox aside(HudBox start, HudBox down, List<HudBox> against, List<HudBox> placed, HudStack stack,
			HudFrame frame) {
		HudBox area = crosshairArea(frame);
		HudBox hotbar = frame.ref(HudRef.HOTBAR);
		List<HudBox> floors = List.of(frame.ref(HudRef.ACTION_BAR), HudBox.ofEdges(hotbar.x(),
				Math.min(hotbar.y(), frame.ref(HudRef.STATUS_TOP).y()), hotbar.right(), hotbar.bottom()));
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		edges.add(area);
		HudBox beside = null;
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < 0 || x + start.w() > frame.width() || x == start.x()) {
				continue;
			}
			HudBox box = place(start.at(x, start.y()), against, placed, stack);
			if (!clearOf(box, against, placed, stack)) {
				continue;
			}
			if (box.bottom() <= area.y()) {
				return box;
			}
			if (!reachesCrosshair(box, area) && above(box, floors, stack.gap(), frame.height())
					&& (beside == null || box.bottom() < beside.bottom())) {
				beside = box;
			}
		}
		if (beside != null) {
			return beside;
		}
		List<HudBox> under = new ArrayList<>(against);
		under.add(area);
		return place(down, under, placed, stack, reach(stack, frame));
	}

	/**
	 * Where a line over the action bar goes that its reach holds on the top band reaching down to it ({@code held}: the
	 * top-left column on a 480x270 screen): the fewest pixels sideways, the right first, to where its move up from its
	 * default place covers none of the {@code top} band's boxes and nothing the held place does not; where none does, where
	 * it is held.
	 */
	private static HudBox lineAside(HudBox start, HudBox held, List<HudBox> against, List<HudBox> placed, List<HudBox> top,
			HudFrame frame) {
		if (!coversAny(held, top)) {
			return held;
		}
		HudStack stack = HudStack.MESSAGES;
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < 0 || x + start.w() > frame.width() || x == start.x()) {
				continue;
			}
			HudBox box = place(start.at(x, start.y()), against, placed, stack, reach(stack, frame));
			if (!coversAny(box, top) && coversNoMore(box, held, against, placed, stack)) {
				return box;
			}
		}
		return held;
	}

	/** The boxes the top stacks placed. */
	private static List<HudBox> topBand(Map<HudStack, List<HudBox>> placedIn) {
		List<HudBox> boxes = new ArrayList<>();
		for (HudStack stack : List.of(HudStack.TOP_LEFT, HudStack.TOP_CENTRE, HudStack.TOP_RIGHT)) {
			boxes.addAll(placedIn.getOrDefault(stack, List.of()));
		}
		return boxes;
	}

	/**
	 * The x of each place beside one of the {@code edges} by the gap, for a box at {@code start}: the fewest pixels from
	 * it first, the right first.
	 */
	private static Set<Integer> sideways(HudBox start, List<HudBox> edges, int gap) {
		List<Integer> xs = new ArrayList<>();
		for (HudBox edge : edges) {
			if (!edge.isEmpty()) {
				xs.add(edge.right() + gap);
				xs.add(edge.x() - gap - start.w());
			}
		}
		xs.sort(Comparator.comparingInt((Integer x) -> Math.abs(x - start.x())).thenComparing(x -> -x));
		return new LinkedHashSet<>(xs);
	}

	private static boolean coversAny(HudBox box, List<HudBox> boxes) {
		for (HudBox other : boxes) {
			if (box.overlaps(other)) {
				return true;
			}
		}
		return false;
	}

	/** Whether the box covers, or comes within the gap of, only what {@code held} does. */
	private static boolean coversNoMore(HudBox box, HudBox held, List<HudBox> obstacles, List<HudBox> placed, HudStack stack) {
		for (HudBox obstacle : obstacles) {
			if (box.overlaps(obstacle) && !held.overlaps(obstacle)) {
				return false;
			}
		}
		for (HudBox other : placed) {
			if (hits(box, other, stack) && !hits(held, other, stack)) {
				return false;
			}
		}
		return true;
	}

	/** Whether the box ends on the screen, by the gap above each of {@code floors} it is over. */
	private static boolean above(HudBox box, List<HudBox> floors, int gap, int screenHeight) {
		for (HudBox floor : floors) {
			if (!floor.isEmpty() && crossesX(box, floor) && box.bottom() + gap > floor.y()) {
				return false;
			}
		}
		return box.bottom() <= screenHeight;
	}

	private static boolean clearOf(HudBox box, List<HudBox> obstacles, List<HudBox> placed, HudStack stack) {
		for (HudBox obstacle : obstacles) {
			if (box.overlaps(obstacle)) {
				return false;
			}
		}
		for (HudBox other : placed) {
			if (hits(box, other, stack)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The crosshair with what is drawn on and round it: the finisher ring and the charge, the out-of-breath burst (32 px
	 * at the screen's centre) and vanilla's attack indicator when it shows under the crosshair. A top-centre or top-right
	 * member pushed down onto it goes aside, above it where it can ({@link #aside}); one whose own place lies on it stays
	 * there.
	 */
	static HudBox crosshairArea(HudFrame frame) {
		HudBox area = new HudBox(frame.width() / 2 - 16, frame.height() / 2 - 16, 32, 32).union(frame.ref(HudRef.CROSSHAIR));
		if (frame.attackIndicator() == AttackIndicatorStatus.CROSSHAIR) {
			area = area.union(HudRefs.crosshairIndicator(frame));
		}
		return area;
	}

	/** No limit to how far a member may be moved. */
	static final int NO_REACH = Integer.MIN_VALUE;

	/**
	 * How far along its direction a member of the stack may be moved, as the farthest top (or left) of its box: the lines
	 * over the action bar stay under the crosshair and its attack indicator, where a raised action bar or a tall bottom-left
	 * corner leaves them no room below it.
	 */
	static int reach(HudStack stack, HudFrame frame) {
		if (stack != HudStack.MESSAGES) {
			return NO_REACH;
		}
		int foot = frame.ref(HudRef.CROSSHAIR).bottom();
		if (frame.attackIndicator() == AttackIndicatorStatus.CROSSHAIR) {
			foot = Math.max(foot, HudRefs.crosshairIndicator(frame).bottom());
		}
		return foot;
	}

	/**
	 * The box moved along the stack's direction, at most {@link #MAX_MOVES} times, until it lies on no vanilla box and
	 * nothing placed before it is within the gap. A vanilla box only counts where it is really covered: vanilla's own
	 * offhand frame touches the hotbar, and a member at that place must stay there. A move past {@code reach} is not made:
	 * the member stays where it was.
	 */
	static HudBox place(HudBox start, List<HudBox> obstacles, List<HudBox> placed, HudStack stack, int reach) {
		HudBox box = start;
		for (int move = 0; move < MAX_MOVES && !box.isEmpty(); move++) {
			Integer to = null;
			for (HudBox obstacle : obstacles) {
				if (box.overlaps(obstacle)) {
					to = farther(to, past(box, obstacle, stack), stack);
				}
			}
			for (HudBox other : placed) {
				if (hits(box, other, stack)) {
					to = farther(to, past(box, other, stack), stack);
				}
			}
			if (to == null) {
				break;
			}
			if (reach != NO_REACH && beyond(to, reach, stack)) {
				break;
			}
			box = switch (stack.direction()) {
				case DOWN, UP -> box.at(box.x(), to);
				case RIGHT, LEFT -> box.at(to, box.y());
			};
		}
		return box;
	}

	private static boolean beyond(int to, int reach, HudStack stack) {
		return switch (stack.direction()) {
			case DOWN, RIGHT -> to > reach;
			case UP, LEFT -> to < reach;
		};
	}

	private static int farther(@Nullable Integer to, int past, HudStack stack) {
		if (to == null) {
			return past;
		}
		return switch (stack.direction()) {
			case DOWN, RIGHT -> Math.max(to, past);
			case UP, LEFT -> Math.min(to, past);
		};
	}

	/** Whether {@code box} lies on {@code other} or within the gap after it, along the stack's direction. */
	static boolean hits(HudBox box, HudBox other, HudStack stack) {
		if (box.isEmpty() || other.isEmpty()) {
			return false;
		}
		int gap = stack.gap();
		return switch (stack.direction()) {
			case DOWN -> crossesX(box, other) && box.y() < other.bottom() + gap && box.bottom() > other.y();
			case UP -> crossesX(box, other) && box.bottom() > other.y() - gap && box.y() < other.bottom();
			case RIGHT -> crossesY(box, other) && box.x() < other.right() + gap && box.right() > other.x();
			case LEFT -> crossesY(box, other) && box.right() > other.x() - gap && box.x() < other.right();
		};
	}

	/** Where the box's top (or left) goes to clear {@code other} by the gap. */
	private static int past(HudBox box, HudBox other, HudStack stack) {
		int gap = stack.gap();
		return switch (stack.direction()) {
			case DOWN -> other.bottom() + gap;
			case UP -> other.y() - gap - box.h();
			case RIGHT -> other.right() + gap;
			case LEFT -> other.x() - gap - box.w();
		};
	}

	private static boolean crossesX(HudBox a, HudBox b) {
		return a.x() < b.right() && b.x() < a.right();
	}

	private static boolean crossesY(HudBox a, HudBox b) {
		return a.y() < b.bottom() && b.y() < a.bottom();
	}

	/** What a status-row member adds to vanilla's column height: its row while unmoved, nothing once the player moved it. */
	public static int statusRowReserve(int rowHeight, boolean moved) {
		return moved ? 0 : rowHeight;
	}

	/**
	 * The vanilla boxes a stack keeps clear of this frame. {@link HudStack#TOP_CENTRE}'s are the boss bars where the pass
	 * draws them ({@link Result#bossBars}), so {@link #pack} gives them.
	 */
	public static List<HudBox> obstacles(HudStack stack, HudFrame frame) {
		List<HudBox> boxes = new ArrayList<>();
		switch (stack) {
			case TOP_LEFT, TOP_RIGHT -> boxes.add(frame.ref(HudRef.EFFECTS));
			case MESSAGES -> boxes.add(frame.ref(HudRef.ACTION_BAR));
			case HOTBAR_RIGHT, HOTBAR_LEFT -> {
				boxes.add(frame.ref(HudRef.HOTBAR));
				boolean mainSide = (stack == HudStack.HOTBAR_RIGHT) == frame.mainArmRight();
				if (mainSide && frame.attackIndicator() == AttackIndicatorStatus.HOTBAR) {
					boxes.add(frame.ref(HudRef.HOTBAR_MAIN));
				}
				if (!mainSide && frame.offhandHeld()) {
					boxes.add(frame.ref(HudRef.HOTBAR_OFF));
				}
			}
			case BOTTOM_LEFT -> {
				// on a narrow screen the corner reaches the hotbar's side slots, or the hotbar and the status column over it
				HudBox hotbar = frame.ref(HudRef.HOTBAR);
				boxes.add(HudBox.ofEdges(hotbar.x(), Math.min(hotbar.y(), frame.ref(HudRef.STATUS_TOP).y()), hotbar.right(),
						hotbar.bottom()));
				if (frame.attackIndicator() == AttackIndicatorStatus.HOTBAR) {
					boxes.add(frame.ref(HudRef.HOTBAR_MAIN));
				}
				if (frame.offhandHeld()) {
					boxes.add(frame.ref(HudRef.HOTBAR_OFF));
				}
			}
			case CROSSHAIR_RIGHT, CROSSHAIR_LEFT -> boxes.add(frame.ref(HudRef.CROSSHAIR));
			case CROSSHAIR_BELOW -> {
				boxes.add(frame.ref(HudRef.CROSSHAIR));
				if (frame.attackIndicator() == AttackIndicatorStatus.CROSSHAIR) {
					boxes.add(HudRefs.crosshairIndicator(frame));
				}
			}
			default -> {}
		}
		return boxes;
	}
}
