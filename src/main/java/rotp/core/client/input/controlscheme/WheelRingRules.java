package rotp.core.client.input.controlscheme;

import rotp.core.api.skillbar.SelectionWheelRing;
import rotp.core.client.ui.WheelRingStyle;

/**
 * Where an add-on's ring of the ability selection wheel ({@link rotp.core.api.skillbar.SelectionWheelRings}) lies, which of
 * its places the pointer is on, and how the scroll runs on into it. The abilities' ring keeps its place: the hand knows it.
 * Outside it, the add-on's ring shares its band with the arc of the bar's extra row ({@link WheelExtraRowRules}), which stays
 * at the bottom; the places take what it leaves. The middle of the first place is straight up and the others follow
 * counter-clockwise, as the wheel counts its abilities, whose first one ends at the top. Angles are the wheel's: 0 straight
 * up, growing clockwise. Kept free of client classes so a test can check it.
 */
public final class WheelRingRules {
	/**
	 * Lengths are GUI units from the wheel's centre at scale 1.
	 *
	 * @param reach      where the pointer passes from the abilities' ring to this one
	 * @param hub        nearer than this the pointer picks nothing, in either ring
	 * @param icons      the middle of the icons
	 * @param labels     the middle of the numbers
	 * @param discRadius how far the ring's drawing goes, its numbers included
	 * @param arcAir     the gap drawn between the ring and the extra row's arc at either end, in radians; the pointer in it is
	 *                   on the place beside it
	 */
	public record Band(double reach, double hub, double icons, double labels, int discRadius, double arcAir) {}

	/** The classic look: its picture is ability_wheel_ring.png, in the band and at the size of the extra row's arc. */
	public static final Band CLASSIC = new Band(WheelExtraRowRules.REACH_RADIUS, 0, WheelExtraRowRules.ICON_RADIUS,
			WheelPlacementRules.EXTRA_LABEL_RADIUS, 147, Math.toRadians(3));
	/** The R775 look: every sector has its own air. */
	public static final Band R775 = new Band(WheelRingStyle.REACH, WheelRingStyle.DEAD_CENTRE, WheelRingStyle.OUTER_ICONS,
			WheelRingStyle.OUTER_NUMBERS, (int) WheelRingStyle.OUTER_NUMBERS + WheelRingStyle.NUMBER_HALF, 0);

	private WheelRingRules() {}

	/** What a place covers: from {@code start} clockwise over {@code width}. */
	public record Sector(double start, double width) {
		public double middle() {
			return start + width / 2;
		}
	}

	/** The sector of one of the abilities, whose ring stays where it is whatever lies round it. */
	public static Sector abilitySector(int index, int abilities) {
		double width = 2 * Math.PI / abilities;
		return new Sector(2 * Math.PI - (index + 1) * width, width);
	}

	/** A place's sector as it is drawn, beside an arc of {@code rowSlots} slots (0 for none): the first place's middle is the top. */
	public static Sector sector(int place, int places, int rowSlots, Band band) {
		if (rowSlots <= 0) {
			double width = 2 * Math.PI / places;
			return new Sector(2 * Math.PI - (place + 0.5) * width, width);
		}
		double side = Math.PI - rowSlots * WheelExtraRowRules.SLOT_SPAN / 2 - band.arcAir();
		if (places == 2) {
			// nothing would be left for the right of a first place at the top: each has a side
			return new Sector(place == 0 ? 0 : 2 * Math.PI - side, side);
		}
		double firstWidth = 2 * side / places;
		if (place == 0) {
			return new Sector(2 * Math.PI - firstWidth / 2, firstWidth);
		}
		int left = places / 2;
		int right = places - 1 - left;
		double besideFirst = side - firstWidth / 2;
		if (place <= left) {
			double width = besideFirst / left;
			return new Sector(2 * Math.PI - firstWidth / 2 - place * width, width);
		}
		double width = besideFirst / right;
		return new Sector(firstWidth / 2 + (places - 1 - place) * width, width);
	}

	/** The place under the pointer (offset from the wheel's centre at scale 1, y down), or -1 off the ring. */
	public static int placeAt(double xOffset, double yOffset, int places, int rowSlots, Band band) {
		if (Math.hypot(xOffset, yOffset) < band.reach()
				|| WheelExtraRowRules.slotAt(xOffset, yOffset, rowSlots, band.reach()) >= 0) {
			return -1;
		}
		double angle = Math.atan2(xOffset, -yOffset);
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		int nearest = -1;
		double nearestMiss = Double.POSITIVE_INFINITY;
		for (int place = 0; place < places; place++) {
			Sector sector = sector(place, places, rowSlots, band);
			double into = angle - sector.start();
			if (into < 0) {
				into += 2 * Math.PI;
			}
			if (into <= sector.width()) {
				return place;
			}
			double miss = Math.min(into - sector.width(), 2 * Math.PI - into);
			if (miss < nearestMiss) {
				nearest = place;
				nearestMiss = miss;
			}
		}
		return nearest;
	}

	/** Whether the pointer is so near the centre that it picks nothing. */
	public static boolean overHub(double xOffset, double yOffset, Band band) {
		return Math.hypot(xOffset, yOffset) < band.hub();
	}

	/** Offsets from the centre to a place's middle at a distance, for its icon, its number or the pointer. */
	public static double[] placePoint(int place, int places, int rowSlots, Band band, double distance) {
		double angle = sector(place, places, rowSlots, band).middle();
		return new double[] { Math.sin(angle) * distance, -Math.cos(angle) * distance };
	}

	/**
	 * What the scroll stops on, in its order, for {@link ExtraRowRules#cycle}: the selectable abilities, every slot of the
	 * extra row beside them, the entries of the ring that can be picked.
	 */
	public static boolean[] scrollStops(boolean[] abilities, int rowSlots, SelectionWheelRing ring) {
		boolean[] stops = new boolean[abilities.length + rowSlots + ring.places().size()];
		System.arraycopy(abilities, 0, stops, 0, abilities.length);
		for (int i = 0; i < rowSlots; i++) {
			stops[abilities.length + i] = true;
		}
		for (int i = 0; i < ring.places().size(); i++) {
			stops[abilities.length + rowSlots + i] = ring.places().get(i).canPick();
		}
		return stops;
	}
}
