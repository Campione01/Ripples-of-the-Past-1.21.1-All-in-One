package rotp.core.client.ui;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.hud_power.SkillSprite;

import net.minecraft.util.FastColor.ARGB32;

/**
 * The R775 wheel's sectors, painted pixel by pixel at the wheel's scale from {@link WheelRingStyle}: grounds with a faint grain
 * and air between them, metal lines along their edges that take the light from the upper left. The one pointed at is warmer,
 * grows a little and has gold lines, or cold ones and its own size when it cannot be picked. How many there are, how far each
 * one goes and how much of its time is left changes while the wheel is open, so no picture could hold them. Kept free of client
 * classes so that a test can paint it.
 */
public final class WheelRingArt {
	/** An entry's share of time in whole steps, so that its sector is painted again only when it shows. */
	public static final int TIME_STEPS = 64;
	public static final int NO_TIME_LIMIT = -1;
	/** {@link Ring#hoveredTint} for the wheel's own gold. */
	public static final int NO_TINT = 0xFFFFFFFF;
	private static final double WHOLE = 2 * Math.PI - 1.0E-9;
	/** Blocks of 2 x 2 pixels in a row and in a column of {@link #GRAIN}, a power of two; the wheel is smaller. */
	private static final int GRAIN_SIDE = 128;
	/** How much lighter or darker the ground is in each block, counted from the wheel's centre: the same for every wheel. */
	private static final byte[] GRAIN = new byte[GRAIN_SIDE * GRAIN_SIDE];

	static {
		for (int i = 0; i < GRAIN.length; i++) {
			// the design counts its blocks from the corner of a screen whose middle is block (160, 100)
			int column = i % GRAIN_SIDE - GRAIN_SIDE / 2 + 160;
			int row = i / GRAIN_SIDE - GRAIN_SIDE / 2 + 100;
			int hash = column * 374761393 ^ row * 668265263;
			hash = (hash ^ hash >>> 13) * 1274126177;
			GRAIN[i] = switch (hash >>> 28 & 7) {
				case 0 -> 6;
				case 1 -> 3;
				case 6 -> -3;
				case 7 -> -5;
				default -> 0;
			};
		}
	}

	private WheelRingArt() {}

	/**
	 * What the wheel shows. Its sectors are counted through: the abilities, the slots of the extra row's arc, the places of an
	 * add-on's ring.
	 *
	 * @param hovered       the sector pointed at, -1 for none
	 * @param closed        whether that one cannot be picked; it does not grow
	 * @param current       the sector of what is chosen, -1 for none
	 * @param emptyPlaces   the ring's places with nothing in them, a bit each
	 * @param lockedSectors the sectors with a padlock, a bit each
	 * @param growth        how far the sector pointed at has grown, 0 to {@link WheelRingStyle#HOVERED_GROWTH} pixels
	 * @param hoveredTint   ARGB, multiplied into its gold where an add-on colours it, {@link #NO_TINT} for none
	 */
	public record Ring(int abilities, int arcSlots, int places, int hovered, boolean closed, int current, int emptyPlaces,
			long lockedSectors, int growth, int hoveredTint) {
		int sectors() {
			return abilities + arcSlots + places;
		}

		boolean sameShape(Ring other) {
			return abilities == other.abilities && arcSlots == other.arcSlots && places == other.places;
		}

		boolean outer() {
			return arcSlots + places > 0;
		}

		boolean isEmpty(int sector) {
			int place = sector - abilities - arcSlots;
			return place >= 0 && (emptyPlaces >> place & 1) != 0;
		}

		boolean isLocked(int sector) {
			return (lockedSectors >> sector & 1) != 0;
		}
	}

	/** The picture's side in pixels: even, the wheel's centre at the corner of its four middle pixels. */
	public static int side(Ring ring, float scale) {
		double reach = (ring.outer() ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale + WheelRingStyle.HOVERED_GROWTH;
		return 2 * ((int) Math.ceil(reach) + 1);
	}

	/** {@code timeLeft}: the share still to run, below 0 for no limit. */
	public static int timeSteps(float timeLeft) {
		return timeLeft < 0 ? NO_TIME_LIMIT : (int) Math.ceil(Math.min(timeLeft, 1.0F) * TIME_STEPS);
	}

	/** Where a sector starts and how wide it is, clockwise from straight up. */
	static WheelRingRules.Sector sector(Ring ring, int index) {
		if (index < ring.abilities()) {
			return WheelRingRules.abilitySector(index, ring.abilities());
		}
		int slot = index - ring.abilities();
		if (slot < ring.arcSlots()) {
			return new WheelRingRules.Sector(WheelExtraRowRules.slotStartAngle(slot, ring.arcSlots()), WheelExtraRowRules.SLOT_SPAN);
		}
		return WheelRingRules.sector(slot - ring.arcSlots(), ring.places(), ring.arcSlots(), WheelRingRules.R775);
	}

	/** The picture in ARGB, {@link #side} squared, rows first; {@code timeSteps}: {@link #timeSteps} of each place. */
	public static int[] paint(Ring ring, int[] timeSteps, float scale) {
		int side = side(ring, scale);
		int[] art = new int[side * side];
		for (int i = 0; i < ring.sectors(); i++) {
			paintSector(art, ring, timeSteps, scale, i);
		}
		return art;
	}

	/** A part of the picture, in its pixels. */
	record Box(int x, int y, int width, int height) {}

	/**
	 * Paints one sector of {@link #paint}'s picture anew, also what it no longer covers, and touches no other one: two sectors
	 * have air between them.
	 *
	 * @return where it is, at its largest
	 */
	static Box paintSector(int[] art, Ring ring, int[] timeSteps, float scale, int index) {
		boolean outer = index >= ring.abilities();
		double from = (outer ? WheelRingStyle.OUTER_FROM : WheelRingStyle.INNER_FROM) * scale;
		double to = (outer ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale;
		double reach = to + WheelRingStyle.HOVERED_GROWTH;
		double end = index == ring.hovered() ? to + ring.growth() : to;
		WheelRingRules.Sector sector = sector(ring, index);
		double width = sector.width();
		int side = side(ring, scale);
		int half = side / 2;
		Box box = box(sector, from, reach, half);
		for (int y = box.y() - half; y < box.y() - half + box.height(); y++) {
			double dy = y + 0.5;
			for (int x = box.x() - half; x < box.x() - half + box.width(); x++) {
				double dx = x + 0.5;
				double r = Math.sqrt(dx * dx + dy * dy);
				if (r < from || r >= reach) {
					continue;
				}
				double into = turned(Math.atan2(dx, -dy) - sector.start());
				if (into >= width) {
					continue;
				}
				double before = into * r - WheelRingStyle.SEAM_PIXELS;
				double after = (width - into) * r - WheelRingStyle.SEAM_PIXELS;
				double sideways = width >= WHOLE ? Double.POSITIVE_INFINITY : Math.min(before, after);
				int colour = 0;
				if (r < end && sideways >= 0) {
					int line = line(ring, index, r - from, end - r, sideways, dx + dy < 0, to - from);
					colour = line != 0 ? line : ground(ring, timeSteps, index, before / (before + after), x, y);
				}
				art[(y + half) * side + x + half] = colour;
			}
		}
		return box;
	}

	/** The pixels round a sector from one radius to another: its corners, and its arc where that passes an axis. */
	private static Box box(WheelRingRules.Sector sector, double from, double to, int half) {
		double first = sector.start();
		double last = first + sector.width();
		double left = Math.min(from * Math.sin(first), from * Math.sin(last));
		double right = Math.max(from * Math.sin(first), from * Math.sin(last));
		double top = Math.min(-from * Math.cos(first), -from * Math.cos(last));
		double bottom = Math.max(-from * Math.cos(first), -from * Math.cos(last));
		double angle = first;
		while (true) {
			left = Math.min(left, to * Math.sin(angle));
			right = Math.max(right, to * Math.sin(angle));
			top = Math.min(top, -to * Math.cos(angle));
			bottom = Math.max(bottom, -to * Math.cos(angle));
			if (angle >= last) {
				break;
			}
			angle = Math.min(last, (Math.floor(angle / (Math.PI / 2)) + 1) * (Math.PI / 2));
		}
		int x = Math.max(-half, (int) Math.floor(left) - 1);
		int y = Math.max(-half, (int) Math.floor(top) - 1);
		return new Box(x + half, y + half, Math.min(half, (int) Math.ceil(right) + 1) - x, Math.min(half, (int) Math.ceil(bottom) + 1) - y);
	}

	/** Whether a sector is painted alike for two rings of {@linkplain Ring#sameShape one shape}. */
	static boolean looksAlike(Ring one, int[] oneTime, Ring other, int[] otherTime, int index) {
		boolean hovered = index == one.hovered();
		if (hovered != (index == other.hovered()) || (index == one.current()) != (index == other.current())
				|| one.isEmpty(index) != other.isEmpty(index) || one.isLocked(index) != other.isLocked(index)) {
			return false;
		}
		int place = index - one.abilities() - one.arcSlots();
		return (place < 0 || oneTime[place] == otherTime[place]) && (!hovered || one.closed() == other.closed()
				&& one.growth() == other.growth() && one.hoveredTint() == other.hoveredTint());
	}

	/**
	 * The line that covers a sector's pixel, 0 for its ground, by how far it lies from the inner and the outer arc and from the
	 * nearer side; {@code lit}: on the half of the wheel the light falls on, where an outer edge is light and an inner one dark.
	 */
	private static int line(Ring ring, int index, double in, double out, double sideways, boolean lit, double band) {
		boolean outer = index >= ring.abilities();
		boolean hovered = index == ring.hovered();
		if (hovered && !ring.closed()) {
			int gold = gold(outer ? WheelRingStyle.OUTER_GOLD : WheelRingStyle.INNER_GOLD, in, out, sideways, lit,
					band >= WheelRingStyle.STEP_LEAST_BAND);
			return ring.hoveredTint() == NO_TINT || gold == 0 ? gold : ARGB32.multiply(gold, ring.hoveredTint());
		}
		WheelRingStyle.Metal metal = hovered ? WheelRingStyle.CLOSED_POINTED_IRON
				: ring.isLocked(index) ? WheelRingStyle.CLOSED_IRON
				: ring.isEmpty(index) ? WheelRingStyle.EMPTY_PLATINUM
				: outer ? WheelRingStyle.PLATINUM : WheelRingStyle.IRON;
		if (Math.min(in, out) < WheelRingStyle.LINE_PIXELS) {
			return metal.ink();
		}
		if (out < 2 * WheelRingStyle.LINE_PIXELS) {
			return lit ? metal.light() : metal.shade();
		}
		if (in < 2 * WheelRingStyle.LINE_PIXELS) {
			return lit ? metal.shade() : metal.light();
		}
		return sideways < WheelRingStyle.LINE_PIXELS ? metal.side() : 0;
	}

	private static int gold(WheelRingStyle.Gold gold, double in, double out, double sideways, boolean lit, boolean step) {
		if (Math.min(in, out) < WheelRingStyle.LINE_PIXELS) {
			return gold.ink();
		}
		if (out < 2 * WheelRingStyle.LINE_PIXELS) {
			return lit ? gold.light() : gold.shade();
		}
		if (step && out < 3 * WheelRingStyle.LINE_PIXELS) {
			return gold.step();
		}
		if (in < 2 * WheelRingStyle.LINE_PIXELS) {
			return gold.inner();
		}
		return sideways < WheelRingStyle.LINE_PIXELS ? gold.sideInk() : sideways < 2 * WheelRingStyle.LINE_PIXELS ? gold.side() : 0;
	}

	/** A sector's ground at a pixel of the wheel's; {@code share}: how far it lies along the sector, 0 to 1 clockwise. */
	private static int ground(Ring ring, int[] timeSteps, int index, double share, int x, int y) {
		int body = body(ring, timeSteps, index, share);
		int grain = GRAIN[((y >> 1) + GRAIN_SIDE / 2) * GRAIN_SIDE + (x >> 1) + GRAIN_SIDE / 2];
		if (body == WheelRingStyle.EMPTY_BODY || body == WheelRingStyle.TIME_GONE_BODY) {
			grain = Math.floorDiv(grain, 2);
		}
		return body + grain * 0x010101;
	}

	private static int body(Ring ring, int[] timeSteps, int index, double share) {
		boolean outer = index >= ring.abilities();
		boolean hovered = index == ring.hovered();
		if (hovered && ring.closed()) {
			return WheelRingStyle.CLOSED_HOVERED_BODY;
		}
		if (ring.isEmpty(index)) {
			return WheelRingStyle.EMPTY_BODY;
		}
		int place = index - ring.abilities() - ring.arcSlots();
		if (place >= 0 && timeSteps[place] != NO_TIME_LIMIT) {
			return share * TIME_STEPS > timeSteps[place] ? WheelRingStyle.TIME_GONE_BODY
					: timeSteps[place] <= timeSteps(SkillSprite.LOW_TIME_SHARE)
							? hovered ? WheelRingStyle.TIME_LEFT_LOW_HOVERED_BODY : WheelRingStyle.TIME_LEFT_LOW_BODY
					: hovered ? WheelRingStyle.TIME_LEFT_HOVERED_BODY : WheelRingStyle.TIME_LEFT_BODY;
		}
		if (hovered) {
			return outer ? WheelRingStyle.OUTER_HOVERED_BODY : WheelRingStyle.INNER_HOVERED_BODY;
		}
		return index == ring.current() ? WheelRingStyle.CURRENT_BODY : outer ? WheelRingStyle.OUTER_BODY
				: ring.isLocked(index) ? WheelRingStyle.CLOSED_BODY : WheelRingStyle.INNER_BODY;
	}

	/** An angle in [0, 2 pi), from one at most a few turns off: for each pixel a remainder would take most of the time. */
	private static double turned(double angle) {
		double turned = angle;
		while (turned < 0) {
			turned += 2 * Math.PI;
		}
		while (turned >= 2 * Math.PI) {
			turned -= 2 * Math.PI;
		}
		return turned;
	}
}
