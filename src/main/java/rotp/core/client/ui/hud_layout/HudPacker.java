package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

/**
 * The default layout of one pass: each stack's members placed in order, each kept at its default box unless it comes
 * too close to one placed before it or covers a vanilla box or a box an earlier stack placed. Vanilla's boss bars never
 * move: what they would lie on goes under them. The members that come and go in seconds are placed after all that stay,
 * so none of these moves when one shows. In a stack that goes down a member that stands under another by default stays under
 * it when that one is moved. A top member that going down would reach the crosshair or the action bar moves
 * sideways the least it can to stay above them, else beside the crosshair as high as it can. The boss-bar rows stand under
 * vanilla's bars, unless they would take the bars' column onto what lies under it: then they go aside like that. A member
 * under the crosshair that would go down onto the action bar moves sideways, as does a line over the action bar that the
 * crosshair holds on something; a bottom-left member that would climb onto the top band goes beside it, and the XP slot is
 * given to one claimant. A member with a compact shape takes it where it then ends higher.
 */
public final class HudPacker {
	/** Stand-ins for vanilla's own occupants of the XP slot. */
	public static final String VANILLA_JUMP_METER = "minecraft:jump_meter";
	public static final String VANILLA_EXPERIENCE = "minecraft:experience_bar";
	public static final int JUMP_METER_PRIORITY = 4;
	public static final int VANILLA_EXPERIENCE_PRIORITY = 9;
	/** A member that still collides after this many moves stays where the last move put it. */
	static final int MAX_MOVES = 8;
	/** Where the bars' column ends (the stamina and energy bars, the skill bar): what starts right of it may go aside. */
	static final int COLUMN_END = CoreHudLayout.SKILL_BAR_X + CoreHudLayout.SKILL_BAR_BAND;

	/**
	 * The order stacks pack in. A later stack keeps off the boxes the earlier ones placed, where it really covers one: the
	 * bottom-left corner moves up from the hotbar's side slots on a narrow screen, and the lines over the action bar from it.
	 * What stands left of the crosshair comes after the bars' column, which it may reach at 427 wide: it never moves the
	 * skill bar.
	 */
	static final List<HudStack> PACK_ORDER = List.of(HudStack.HOTBAR_RIGHT, HudStack.HOTBAR_LEFT, HudStack.CROSSHAIR_RIGHT,
			HudStack.CROSSHAIR_BELOW, HudStack.TOP_LEFT, HudStack.CROSSHAIR_LEFT, HudStack.TOP_RIGHT, HudStack.TOP_CENTRE,
			HudStack.BOTTOM_LEFT, HudStack.MESSAGES);
	private static final Set<HudStack> TOP = EnumSet.of(HudStack.TOP_LEFT, HudStack.TOP_CENTRE, HudStack.TOP_RIGHT);
	private static final Set<HudStack> BESIDE_HOTBAR = EnumSet.of(HudStack.HOTBAR_RIGHT, HudStack.HOTBAR_LEFT);
	private static final Set<HudStack> ROUND_CROSSHAIR = EnumSet.of(HudStack.CROSSHAIR_RIGHT, HudStack.CROSSHAIR_LEFT,
			HudStack.CROSSHAIR_BELOW);

	/**
	 * Members in placing order: tier, the core before add-ons, the one whose default box the stack reaches first (the upper
	 * one in a stack that goes down), the left one, then by id. {@code starts}: each member's reserved box at its default
	 * place.
	 */
	static Comparator<HudSpec> order(HudStack stack, Map<String, HudBox> starts) {
		return Comparator.comparing(HudSpec::tier)
				.thenComparing(spec -> !spec.isCore())
				.thenComparingInt(spec -> lead(starts.get(spec.id()), stack))
				.thenComparingInt(spec -> starts.get(spec.id()).x())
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

	/** {@code compacted}: the members packed in their compact shape, their default box that shape's. */
	public record Result(Map<String, HudBox> packed, Map<String, HudBox> defaults, Set<String> compacted, Set<String> slotLosers,
			String slotWinner, boolean hidesVanillaExperience, boolean hidesJumpMeter) {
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
		Stacks stacks = packStacks(frame, members, starts, false);
		boolean rows = members.getOrDefault(HudStack.TOP_CENTRE, List.of()).stream().anyMatch(HudSpec::bossBarRows);
		if (rows && !columnFits(frame, members, stacks)) {
			Stacks aside = packStacks(frame, members, starts, true);
			if (aside.rowsClear()) {
				stacks = aside;
			}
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
		return new Result(stacks.packed(), stacks.defaults(), stacks.compacted(), losers, winner, hidesExperience, hidesJump);
	}

	/** The stacks packed; {@code rowsClear}: whether the boss-bar rows found a free place. */
	private record Stacks(Map<String, HudBox> packed, Map<String, HudBox> defaults, Set<String> compacted, boolean rowsClear) {}

	/**
	 * Every stack in {@link #PACK_ORDER}: the members that stay, then those that come and go ({@link HudTier#TRANSIENT}).
	 * The boss-bar rows come before them all, right under vanilla's boss bars; with {@code rowsAside} in their stack's own
	 * turn, after the top-left column. At the top right what stands over the action bar comes before what stands beside it:
	 * pushed down that far, the pair then ends beside the action bar and not on it.
	 */
	private static Stacks packStacks(HudFrame frame, Map<HudStack, List<HudSpec>> members, Map<String, HudBox> starts,
			boolean rowsAside) {
		Map<String, HudBox> packed = new HashMap<>();
		Map<String, HudBox> defaults = new HashMap<>();
		Set<String> compacted = new HashSet<>();
		Map<HudStack, List<HudBox>> placedIn = new EnumMap<>(HudStack.class);
		Map<HudStack, List<HudBox>> drawnIn = new EnumMap<>(HudStack.class);
		Map<HudStack, List<HudBox>> homesIn = new EnumMap<>(HudStack.class);
		List<HudSpec> order = new ArrayList<>();
		for (HudStack stack : PACK_ORDER) {
			List<HudSpec> inOrder = new ArrayList<>(members.getOrDefault(stack, List.of()));
			inOrder.sort(order(stack, starts));
			if (stack == HudStack.TOP_RIGHT) {
				inOrder.sort(Comparator.comparing((HudSpec spec) -> !crossesX(starts.get(spec.id()), frame.ref(HudRef.ACTION_BAR))));
			}
			order.addAll(inOrder);
		}
		// stable sorts: all else stays in the stacks' order
		order.sort(Comparator.comparing((HudSpec spec) -> spec.tier() == HudTier.TRANSIENT));
		if (!rowsAside) {
			order.sort(Comparator.comparing((HudSpec spec) -> !spec.bossBarRows()));
		}
		boolean rowsClear = true;
		for (HudSpec spec : order) {
			HudStack stack = spec.stack().resolve(frame.mainArmRight());
			HudBox start = starts.get(spec.id());
			List<HudBox> against = obstacles(stack, frame);
			// the skill bar reserves its whole band: against the other stacks' boxes, and for what stands round the crosshair,
			// only what it draws of it counts
			HudBox drawn = spec.tier() == HudTier.LAST ? spec.box(frame) : null;
			Map<HudStack, List<HudBox>> before = ROUND_CROSSHAIR.contains(stack) ? drawnIn : placedIn;
			before.forEach((other, boxes) -> {
				// a top stack too long for the screen ends on what stands beside the hotbar, not under it
				if (other != stack && !(TOP.contains(stack) && BESIDE_HOTBAR.contains(other))) {
					boxes.stream().filter(box -> drawn == null || crossesX(drawn, box)).forEach(against::add);
				}
			});
			List<HudBox> placed = placedIn.computeIfAbsent(stack, key -> new ArrayList<>());
			List<HudBox> homes = homesIn.computeIfAbsent(stack, key -> new ArrayList<>());
			HudBox box = settle(start, against, underUpper(start, placed, homes, stack), boxesOf(TOP, before), stack, frame);
			HudBox compact = spec.compact(frame);
			if (compact != null) {
				HudBox compactBox = settle(compact, against, underUpper(compact, placed, homes, stack), boxesOf(TOP, before), stack, frame);
				if (compactBox.bottom() < box.bottom()) {
					start = compact;
					box = compactBox;
					compacted.add(spec.id());
				}
			}
			if (spec.bossBarRows()) {
				rowsClear &= clearOf(box, against, placed, stack) && isAboveOrBesideCrosshair(box, frame, stack);
			}
			defaults.put(spec.id(), start);
			packed.put(spec.id(), box);
			homes.add(place(start, List.of(), homes, stack));
			placed.add(box);
			drawnIn.computeIfAbsent(stack, key -> new ArrayList<>()).add(drawn == null ? box : drawn.moved(0, box.y() - start.y()));
		}
		return new Stacks(packed, defaults, compacted, rowsClear);
	}

	/**
	 * What a member at {@code start} keeps off of those {@code placed} before it in its stack. In a stack that goes down, one it
	 * stands under with nothing else on the screen ({@code homes}: where each of them stands then) counts from the member's own
	 * top on: a wide one goes under the boss bars, and a narrow one that touches nothing there would stay over it.
	 */
	private static List<HudBox> underUpper(HudBox start, List<HudBox> placed, List<HudBox> homes, HudStack stack) {
		if (stack.direction() != HudStack.Direction.DOWN) {
			return placed;
		}
		HudBox home = place(start, List.of(), homes, stack);
		List<HudBox> boxes = new ArrayList<>(placed);
		for (int i = 0; i < boxes.size(); i++) {
			HudBox upper = boxes.get(i);
			HudBox upperHome = homes.get(i);
			if (!upper.isEmpty() && upper.y() > start.y() && crossesX(home, upperHome) && upperHome.bottom() <= home.y()) {
				boxes.set(i, HudBox.ofEdges(upper.x(), start.y(), upper.right(), upper.bottom()));
			}
		}
		return boxes;
	}

	/** Where a member of the stack goes from {@code start}: along the stack's direction, else aside by its band's rule. */
	private static HudBox settle(HudBox start, List<HudBox> against, List<HudBox> placed, List<HudBox> top, HudStack stack,
			HudFrame frame) {
		HudBox moved = place(start, against, placed, stack, reach(stack, frame));
		return switch (stack) {
			case TOP_CENTRE, TOP_RIGHT, TOP_LEFT -> !moved.equals(start) && (reachesCrosshair(moved, crosshairArea(frame))
					|| !above(moved, frame, 0)) ? aside(start, moved, against, placed, stack, frame) : moved;
			case CROSSHAIR_LEFT -> coversAny(start, top) ? underTop(start, top, frame) : moved;
			case CROSSHAIR_BELOW -> underAside(start, moved, against, placed, frame);
			case BOTTOM_LEFT -> cornerAside(start, moved, against, placed, top, frame);
			case MESSAGES -> lineAside(start, against, placed, top, frame);
			default -> moved;
		};
	}

	/** The boxes the {@code stacks} placed so far. */
	private static List<HudBox> boxesOf(Set<HudStack> stacks, Map<HudStack, List<HudBox>> placedIn) {
		List<HudBox> boxes = new ArrayList<>();
		for (HudStack stack : stacks) {
			boxes.addAll(placedIn.getOrDefault(stack, List.of()));
		}
		return boxes;
	}

	/**
	 * Whether the bars' column as packed ends above what lies under it where it is drawn: the crosshair's area, the action
	 * bar, and the hotbar with the status rows. Members that come and go do not decide it, nor does the skill bar, whose
	 * height changes with the Stand, a warning or an add-on's row: the bars over it would jump each time.
	 */
	private static boolean columnFits(HudFrame frame, Map<HudStack, List<HudSpec>> members, Stacks stacks) {
		for (HudSpec spec : members.getOrDefault(HudStack.TOP_LEFT, List.of())) {
			HudBox start = stacks.defaults().get(spec.id());
			if (spec.tier() == HudTier.TRANSIENT || spec.tier() == HudTier.LAST || start.x() >= COLUMN_END) {
				continue;
			}
			HudBox drawn = (stacks.compacted().contains(spec.id()) ? start : spec.box(frame))
					.moved(0, stacks.packed().get(spec.id()).y() - start.y());
			if (reachesCrosshair(drawn, crosshairArea(frame)) || !above(drawn, frame, 0)) {
				return false;
			}
		}
		return true;
	}

	static HudBox place(HudBox start, List<HudBox> obstacles, List<HudBox> placed, HudStack stack) {
		return place(start, obstacles, placed, stack, NO_REACH);
	}

	/** Whether a box over the crosshair's {@code area} goes down onto it or past its top. */
	static boolean reachesCrosshair(HudBox box, HudBox area) {
		return crossesX(box, area) && box.bottom() > area.y();
	}

	private static boolean isAboveOrBesideCrosshair(HudBox box, HudFrame frame, HudStack stack) {
		return !reachesCrosshair(box, crosshairArea(frame)) && above(box, frame, stack.gap());
	}

	/**
	 * Where a top member goes whose move down from {@code start} ends on or past the crosshair, or on the action bar
	 * ({@code down}): the fewest pixels sideways, the right first, to where its move down from its default height ends above
	 * the crosshair's area, clear of what it keeps off; where none does, to where it ends beside the area highest, still
	 * above the action bar where it is over it; where neither is, on under the crosshair (a top-left member stays where it
	 * went down to).
	 */
	private static HudBox aside(HudBox start, HudBox down, List<HudBox> against, List<HudBox> placed, HudStack stack,
			HudFrame frame) {
		HudBox area = crosshairArea(frame);
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		edges.add(area);
		// what stands in the bars' column stays in it, and what stands right of it out of it
		int leftmost = stack == HudStack.TOP_LEFT && start.x() >= COLUMN_END ? COLUMN_END : 0;
		int rightmost = stack == HudStack.TOP_LEFT && start.x() < COLUMN_END ? start.x() : frame.width() - start.w();
		HudBox beside = null;
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < leftmost || x > rightmost || x == start.x()) {
				continue;
			}
			HudBox box = place(start.at(x, start.y()), against, placed, stack);
			if (!clearOf(box, against, placed, stack)) {
				continue;
			}
			if (box.bottom() <= area.y()) {
				return box;
			}
			if (isAboveOrBesideCrosshair(box, frame, stack) && (beside == null || box.bottom() < beside.bottom())) {
				beside = box;
			}
		}
		if (beside != null || stack == HudStack.TOP_LEFT) {
			return beside != null ? beside : down;
		}
		List<HudBox> under = new ArrayList<>(against);
		under.add(area);
		return place(down, under, placed, stack, reach(stack, frame));
	}

	/**
	 * Where a member left of the crosshair goes that lies on what the {@code top} band draws (the skill bar's end at 427
	 * wide): under it, as long as that is beside the crosshair's area; else it stays, its end on the bar's.
	 */
	private static HudBox underTop(HudBox start, List<HudBox> top, HudFrame frame) {
		int foot = top.stream().filter(start::overlaps).mapToInt(HudBox::bottom).max().orElse(start.y());
		HudBox under = start.at(start.x(), foot + HudStack.CROSSHAIR_LEFT.gap());
		return under.bottom() <= crosshairArea(frame).bottom() && !coversAny(under, top) ? under : start;
	}

	/**
	 * Where a member under the crosshair goes that ends on the action bar or the hotbar with the status rows, moved down
	 * ({@code down}) or in its own place under a raised action bar: the fewest pixels sideways, the right first, to where it
	 * ends above or beside them, clear of what it keeps off; where none does, to where it went down to.
	 */
	private static HudBox underAside(HudBox start, HudBox down, List<HudBox> against, List<HudBox> placed, HudFrame frame) {
		if (above(down, frame, 0)) {
			return down;
		}
		HudStack stack = HudStack.CROSSHAIR_BELOW;
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		edges.add(frame.ref(HudRef.ACTION_BAR));
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < 0 || x + start.w() > frame.width()) {
				continue;
			}
			HudBox box = place(start.at(x, start.y()), against, placed, stack);
			if (clearOf(box, against, placed, stack) && above(box, frame, 0)) {
				return box;
			}
		}
		return down;
	}

	/**
	 * Where a line over the action bar goes: up from its default place, under what is drawn round the crosshair
	 * ({@link #reach}), else beside; only where neither is clear, up to the crosshair's own foot ({@link #lastReach}), else
	 * beside by that limit.
	 */
	private static HudBox lineAside(HudBox start, List<HudBox> against, List<HudBox> placed, List<HudBox> top, HudFrame frame) {
		HudStack stack = HudStack.MESSAGES;
		HudBox line = lineAside(start, reach(stack, frame), against, placed, top, frame);
		return clearOf(line, against, placed, stack) ? line : lineAside(start, lastReach(frame), against, placed, top, frame);
	}

	/**
	 * The same with one {@code reach}. A line that it holds on something it keeps off (the action bar, a tall one on a 480x270
	 * screen; the top band reaching down to it; a line before it) goes the fewest pixels sideways, the right first, to where
	 * its move up from its default place, beside the crosshair as high as that, ends clear; where none does and it is held on
	 * the action bar or on one of the {@code top} band, to where it covers neither and nothing the held place does not; else
	 * where it is held.
	 */
	private static HudBox lineAside(HudBox start, int reach, List<HudBox> against, List<HudBox> placed, List<HudBox> top,
			HudFrame frame) {
		HudStack stack = HudStack.MESSAGES;
		HudBox held = place(start, against, placed, stack, reach);
		if (clearOf(held, against, placed, stack)) {
			return held;
		}
		List<HudBox> off = new ArrayList<>(top);
		off.addAll(obstacles(stack, frame));
		HudBox area = crosshairArea(frame);
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		edges.add(area);
		HudBox lesser = null;
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < 0 || x + start.w() > frame.width() || x == start.x()) {
				continue;
			}
			HudBox beside = start.at(x, start.y());
			HudBox box = place(beside, against, placed, stack, crossesX(beside, area) ? reach : area.y());
			if (clearOf(box, against, placed, stack)) {
				return box;
			}
			if (lesser == null && coversAny(held, off) && !coversAny(box, off) && coversNoMore(box, held, against, placed, stack)) {
				lesser = box;
			}
		}
		return lesser != null ? lesser : held;
	}

	/**
	 * Where a bottom-left member goes that the top band leaves no room over the corner ({@code up}: past a box of it, or off
	 * the screen): beside, the fewest pixels up and then sideways, to where it is clear and under the band; where no such
	 * place is, it stays in its corner, moved up by what else is there.
	 */
	private static HudBox cornerAside(HudBox start, HudBox up, List<HudBox> against, List<HudBox> placed, List<HudBox> top,
			HudFrame frame) {
		if (isUnder(up, top)) {
			return up;
		}
		HudStack stack = HudStack.BOTTOM_LEFT;
		List<HudBox> edges = new ArrayList<>(against);
		edges.addAll(placed);
		HudBox best = null;
		for (int x : sideways(start, edges, stack.gap())) {
			if (x < 0 || x + start.w() > frame.width()) {
				continue;
			}
			HudBox box = place(start.at(x, start.y()), against, placed, stack);
			if (isUnder(box, top) && clearOf(box, against, placed, stack) && !box.overlaps(crosshairArea(frame))
					&& (best == null || box.y() > best.y())) {
				best = box;
			}
		}
		if (best != null) {
			return best;
		}
		List<HudBox> corner = new ArrayList<>(against);
		corner.removeAll(top);
		return place(start, corner, placed, stack);
	}

	/** Whether the box lies on the screen under each of the {@code top} band's boxes it crosses. */
	private static boolean isUnder(HudBox box, List<HudBox> top) {
		for (HudBox other : top) {
			if (!other.isEmpty() && crossesX(box, other) && box.y() < other.bottom()) {
				return false;
			}
		}
		return box.y() >= 0;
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

	/**
	 * Whether the box ends on the screen and, over the action bar, by the gap above it: that bar stands over the hotbar and
	 * the status rows, as wide as they are.
	 */
	private static boolean above(HudBox box, HudFrame frame, int gap) {
		HudBox actionBar = frame.ref(HudRef.ACTION_BAR);
		return box.bottom() <= frame.height() && !(crossesX(box, actionBar) && box.bottom() + gap > actionBar.y());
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
		if (frame.attackIndicatorAt() == HudRef.CROSSHAIR) {
			area = area.union(HudRefs.crosshairIndicator(frame));
		}
		return area;
	}

	/** No limit to how far a member may be moved. */
	static final int NO_REACH = Integer.MIN_VALUE;

	/**
	 * How far along its direction a member of the stack may be moved, as the farthest top (or left) of its box: the lines
	 * over the action bar stay under the crosshair with what is drawn round it ({@link #crosshairArea}), where a raised action
	 * bar or a tall bottom-left corner leaves them no room below it.
	 */
	static int reach(HudStack stack, HudFrame frame) {
		return stack == HudStack.MESSAGES ? crosshairArea(frame).bottom() : NO_REACH;
	}

	/**
	 * The last limit of the lines over the action bar, for those with no place under or beside the crosshair's area: the foot
	 * of the crosshair itself and of its attack indicator. What is drawn round it (the out-of-breath burst, the charge) comes
	 * and goes.
	 */
	static int lastReach(HudFrame frame) {
		int foot = frame.ref(HudRef.CROSSHAIR).bottom();
		if (frame.attackIndicatorAt() == HudRef.CROSSHAIR) {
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

	/** The vanilla boxes a stack keeps clear of this frame. */
	public static List<HudBox> obstacles(HudStack stack, HudFrame frame) {
		List<HudBox> boxes = new ArrayList<>();
		switch (stack) {
			case TOP_LEFT, TOP_RIGHT, TOP_CENTRE -> {
				boxes.add(frame.ref(HudRef.EFFECTS));
				boxes.add(frame.ref(HudRef.BOSS_BARS));
			}
			case MESSAGES -> boxes.add(frame.ref(HudRef.ACTION_BAR));
			case HOTBAR_RIGHT, HOTBAR_LEFT -> {
				boxes.add(frame.ref(HudRef.HOTBAR));
				boolean mainSide = (stack == HudStack.HOTBAR_RIGHT) == frame.mainArmRight();
				if (mainSide && frame.attackIndicatorAt() == HudRef.HOTBAR) {
					boxes.add(frame.ref(HudRef.HOTBAR_MAIN));
				}
				if (!mainSide && frame.offhandHeld()) {
					boxes.add(frame.ref(HudRef.HOTBAR_OFF));
				}
			}
			case BOTTOM_LEFT -> {
				boxes.add(frame.ref(HudRef.ACTION_BAR));
				// on a narrow screen the corner reaches the hotbar's side slots, or the hotbar and the status column over it
				HudBox hotbar = frame.ref(HudRef.HOTBAR);
				boxes.add(HudBox.ofEdges(hotbar.x(), Math.min(hotbar.y(), frame.ref(HudRef.STATUS_TOP).y()), hotbar.right(),
						hotbar.bottom()));
				if (frame.attackIndicatorAt() == HudRef.HOTBAR) {
					boxes.add(frame.ref(HudRef.HOTBAR_MAIN));
				}
				if (frame.offhandHeld()) {
					boxes.add(frame.ref(HudRef.HOTBAR_OFF));
				}
			}
			case CROSSHAIR_RIGHT, CROSSHAIR_LEFT -> boxes.add(frame.ref(HudRef.CROSSHAIR));
			case CROSSHAIR_BELOW -> {
				boxes.add(frame.ref(HudRef.CROSSHAIR));
				if (frame.attackIndicatorAt() == HudRef.CROSSHAIR) {
					boxes.add(HudRefs.crosshairIndicator(frame));
				}
			}
			default -> {}
		}
		return boxes;
	}
}
