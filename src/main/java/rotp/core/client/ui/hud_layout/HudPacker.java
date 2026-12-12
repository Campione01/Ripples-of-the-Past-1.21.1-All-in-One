package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.client.AttackIndicatorStatus;

/**
 * The default layout of one pass: each stack's members placed in order, each kept at its default box unless it comes
 * too close to one placed before it or to the stack's vanilla boxes, and the XP slot given to one claimant.
 */
public final class HudPacker {
	/** Stand-ins for vanilla's own occupants of the XP slot. */
	public static final String VANILLA_JUMP_METER = "minecraft:jump_meter";
	public static final String VANILLA_EXPERIENCE = "minecraft:experience_bar";
	public static final int JUMP_METER_PRIORITY = 4;
	public static final int VANILLA_EXPERIENCE_PRIORITY = 9;
	/** A member that still collides after this many moves stays where the last move put it. */
	static final int MAX_MOVES = 8;

	/** Members in placing order: tier, the core before add-ons, then by id. */
	public static final Comparator<HudSpec> ORDER = Comparator.comparing(HudSpec::tier)
			.thenComparing(spec -> !spec.isCore())
			.thenComparing(HudSpec::id);

	private HudPacker() {}

	public record Result(Map<String, HudBox> packed, Map<String, HudBox> defaults, Set<String> slotLosers,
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

		Map<String, HudBox> packed = new HashMap<>();
		Map<String, HudBox> defaults = new HashMap<>();
		for (Map.Entry<HudStack, List<HudSpec>> stack : members.entrySet()) {
			List<HudSpec> inOrder = new ArrayList<>(stack.getValue());
			inOrder.sort(ORDER);
			List<HudBox> obstacles = obstacles(stack.getKey(), frame);
			List<HudBox> placed = new ArrayList<>();
			for (HudSpec spec : inOrder) {
				HudBox start = spec.reserved(frame);
				HudBox box = place(start, obstacles, placed, stack.getKey());
				defaults.put(spec.id(), start);
				packed.put(spec.id(), box);
				placed.add(box);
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
		return new Result(packed, defaults, losers, winner, hidesExperience, hidesJump);
	}

	/**
	 * The box moved along the stack's direction, at most {@link #MAX_MOVES} times, until it lies on no vanilla box and
	 * nothing placed before it is within the gap. A vanilla box only counts where it is really covered: vanilla's own
	 * offhand frame touches the hotbar, and a member at that place must stay there.
	 */
	static HudBox place(HudBox start, List<HudBox> obstacles, List<HudBox> placed, HudStack stack) {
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
			box = switch (stack.direction()) {
				case DOWN, UP -> box.at(box.x(), to);
				case RIGHT, LEFT -> box.at(to, box.y());
			};
		}
		return box;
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
			case TOP_RIGHT -> boxes.add(frame.ref(HudRef.EFFECTS));
			case TOP_CENTRE -> boxes.add(frame.ref(HudRef.BOSS_BARS));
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
