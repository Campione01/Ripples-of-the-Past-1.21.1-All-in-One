package rotp.core.client.ui;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.hud_power.SkillSprite;

/**
 * The R775 wheel's sectors, painted pixel by pixel at the wheel's scale from {@link WheelRingStyle}: plain bodies with air
 * between them and no rims; the one pointed at is warmer, grows a little and has a line along its outer arc, or is a plain
 * lighter grey when it cannot be picked. How many there are, how far each one goes and how much of its time is left changes
 * while the wheel is open, so no picture could hold them. Kept free of client classes so that a test can paint it.
 */
public final class WheelRingArt {
	/** An entry's share of time in whole steps, so that its sector is painted again only when it shows. */
	public static final int TIME_STEPS = 64;
	public static final int NO_TIME_LIMIT = -1;
	private static final double WHOLE = 2 * Math.PI - 1.0E-9;

	private WheelRingArt() {}

	/**
	 * What the wheel shows. Its sectors are counted through: the abilities, the slots of the extra row's arc, the places of an
	 * add-on's ring.
	 *
	 * @param hovered     the sector pointed at, -1 for none
	 * @param closed      whether that one cannot be picked; it does not grow
	 * @param current     the sector of what is chosen, -1 for none
	 * @param emptyPlaces the ring's places with nothing in them, a bit each
	 * @param growth      how far the sector pointed at has grown, 0 to {@link WheelRingStyle#HOVERED_GROWTH} pixels
	 * @param hoveredArc  the colour of its line where an add-on gives it one (ARGB), 0 for the wheel's own
	 */
	public record Ring(int abilities, int arcSlots, int places, int hovered, boolean closed, int current, int emptyPlaces, int growth,
			int hoveredArc) {
		int sectors() {
			return abilities + arcSlots + places;
		}

		boolean outer() {
			return arcSlots + places > 0;
		}
	}

	/** The picture's side in pixels: even, the wheel's centre at the corner of its four middle pixels. */
	public static int side(Ring ring, float scale) {
		double reach = (ring.outer() ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale + WheelRingStyle.HOVERED_GROWTH
				+ WheelRingStyle.LINE_PIXELS;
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
		int half = side / 2;
		int[] art = new int[side * side];
		WheelRingRules.Sector[] sectors = new WheelRingRules.Sector[ring.sectors()];
		for (int i = 0; i < sectors.length; i++) {
			sectors[i] = sector(ring, i);
		}
		for (int y = 0; y < side; y++) {
			double dy = y + 0.5 - half;
			for (int x = 0; x < side; x++) {
				double dx = x + 0.5 - half;
				double r = Math.sqrt(dx * dx + dy * dy);
				if (inkOutside(ring, sectors, r, Math.atan2(dx, -dy), scale)) {
					art[y * side + x] = WheelRingStyle.HOVERED_ARC_INK;
					continue;
				}
				boolean outer = ring.outer() && r >= WheelRingStyle.OUTER_FROM * scale;
				double from = (outer ? WheelRingStyle.OUTER_FROM : WheelRingStyle.INNER_FROM) * scale;
				double to = (outer ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale;
				if (r < from || r >= to + ring.growth()) {
					continue;
				}
				double angle = Math.atan2(dx, -dy);
				for (int i = outer ? ring.abilities() : 0; i < (outer ? sectors.length : ring.abilities()); i++) {
					double into = turned(angle - sectors[i].start());
					if (into >= sectors[i].width()) {
						continue;
					}
					double end = i == ring.hovered() ? to + ring.growth() : to;
					if (r < end) {
						art[y * side + x] = pixel(ring, timeSteps, i, r - from, end - r, into * r, (sectors[i].width() - into) * r,
								sectors[i].width() >= WHOLE);
					}
					break;
				}
			}
		}
		return art;
	}

	/** Whether the ink outside the outer arc of the sector pointed at lies here: over the outer band where the two meet. */
	private static boolean inkOutside(Ring ring, WheelRingRules.Sector[] sectors, double r, double angle, float scale) {
		if (ring.hovered() < 0 || ring.closed()) {
			return false;
		}
		double end = (ring.hovered() >= ring.abilities() ? WheelRingStyle.OUTER_TO : WheelRingStyle.INNER_TO) * scale + ring.growth();
		if (r < end || r >= end + WheelRingStyle.LINE_PIXELS) {
			return false;
		}
		WheelRingRules.Sector sector = sectors[ring.hovered()];
		double into = turned(angle - sector.start());
		return sector.width() >= WHOLE || into < sector.width()
				&& Math.min(into, sector.width() - into) * r >= WheelRingStyle.SEAM_PIXELS;
	}

	/**
	 * A sector's pixel by how far it lies from its inner and outer edge and, along the ring, from where the sector starts and
	 * ends; {@code whole}: it goes all the way round.
	 */
	private static int pixel(Ring ring, int[] timeSteps, int index, double in, double out, double before, double after, boolean whole) {
		double sideways = whole ? Double.POSITIVE_INFINITY : Math.min(before, after) - WheelRingStyle.SEAM_PIXELS;
		if (sideways < 0) {
			return 0;
		}
		boolean outer = index >= ring.abilities();
		boolean hovered = index == ring.hovered();
		boolean arc = out < WheelRingStyle.LINE_PIXELS;
		if (hovered && ring.closed()) {
			return arc ? WheelRingStyle.CLOSED_HOVERED_ARC : WheelRingStyle.CLOSED_HOVERED_BODY;
		}
		if (hovered && arc) {
			return ring.hoveredArc() != 0 ? ring.hoveredArc() : outer ? WheelRingStyle.OUTER_HOVERED_ARC : WheelRingStyle.INNER_HOVERED_ARC;
		}
		if (hovered && Math.min(in, sideways) < WheelRingStyle.LINE_PIXELS) {
			return outer ? WheelRingStyle.OUTER_HOVERED_EDGE : WheelRingStyle.INNER_HOVERED_EDGE;
		}
		int place = index - ring.abilities() - ring.arcSlots();
		if (place >= 0) {
			if ((ring.emptyPlaces() >> place & 1) != 0) {
				return WheelRingStyle.EMPTY_BODY;
			}
			if (timeSteps[place] != NO_TIME_LIMIT) {
				double share = (before - WheelRingStyle.SEAM_PIXELS) / (before + after - 2 * WheelRingStyle.SEAM_PIXELS);
				return share * TIME_STEPS > timeSteps[place] ? WheelRingStyle.TIME_GONE_BODY
						: timeSteps[place] <= timeSteps(SkillSprite.LOW_TIME_SHARE) ? WheelRingStyle.TIME_LEFT_LOW_BODY
						: hovered ? WheelRingStyle.OUTER_HOVERED_BODY : WheelRingStyle.TIME_LEFT_BODY;
			}
		}
		if (hovered) {
			return outer ? WheelRingStyle.OUTER_HOVERED_BODY : WheelRingStyle.INNER_HOVERED_BODY;
		}
		return index == ring.current() ? WheelRingStyle.CURRENT_BODY : outer ? WheelRingStyle.OUTER_BODY : WheelRingStyle.INNER_BODY;
	}

	/** An angle in [0, 2 pi). */
	private static double turned(double angle) {
		double turned = angle % (2 * Math.PI);
		return turned < 0 ? turned + 2 * Math.PI : turned;
	}
}
