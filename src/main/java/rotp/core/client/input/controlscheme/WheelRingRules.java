package rotp.core.client.input.controlscheme;

import rotp.core.api.skillbar.SelectionWheelRing;

/**
 * Where an add-on's ring of the ability selection wheel ({@link rotp.core.api.skillbar.SelectionWheelRings}) lies, which of
 * its places the pointer is on, and how the scroll runs on into it. The abilities' ring keeps its place: the hand knows it.
 * Outside it, the add-on's ring shares its band with the arc of the bar's extra row ({@link WheelExtraRowRules}), which stays
 * at the bottom; the places take what it leaves, half on either side. Angles are the wheel's: 0 straight up, growing
 * clockwise; the places are counted counter-clockwise from the top, as the wheel counts its sectors. Kept free of client
 * classes so a test can check it.
 */
public final class WheelRingRules {
	/**
	 * Lengths are GUI units from the wheel's centre at scale 1.
	 *
	 * @param outside     the ring lies round the abilities' ring, else within it
	 * @param reach       where the pointer passes from the one ring to the other
	 * @param hub         nearer than this the pointer picks nothing (a ring that lies within the abilities' only)
	 * @param icons       the middle of the icons
	 * @param labels      the middle of the numbers
	 * @param discRadius  how far the ring's drawing goes, its numbers included
	 * @param pictureSize the side of the picture the places' sectors are cut from
	 */
	public record Band(boolean outside, double reach, double hub, double icons, double labels, int discRadius, int pictureSize) {}

	/** Its picture is ability_wheel_ring.png, in the band and at the size of the extra row's arc. */
	public static final Band OUTSIDE = new Band(true, WheelExtraRowRules.REACH_RADIUS, 0, WheelExtraRowRules.ICON_RADIUS,
			WheelPlacementRules.EXTRA_LABEL_RADIUS, 147, 256);
	/** Its picture is the wheel's own disc, 64 in radius at a side of 256. */
	public static final Band INSIDE = new Band(false, 61, 14, 47, 31, 60, 240);
	/** Which of the two rings lies inside: {@link #OUTSIDE} leaves the abilities' ring the inner one, {@link #INSIDE} the add-on's. */
	public static final Band BAND = OUTSIDE;

	/** The gap drawn between the ring and the extra row's arc at either end; the pointer in it is on the place beside it. */
	private static final double ARC_AIR = Math.toRadians(3);

	private WheelRingRules() {}

	/** What a place covers: from {@code start} clockwise over {@code width}. */
	public record Sector(double start, double width) {
		public double middle() {
			return start + width / 2;
		}
	}

	/** A place's sector as it is drawn, beside an arc of {@code rowSlots} slots (0 for none). */
	public static Sector sector(int place, int places, int rowSlots, Band band) {
		if (!sharesBand(rowSlots, band)) {
			double width = 2 * Math.PI / places;
			return new Sector(2 * Math.PI - (place + 1) * width, width);
		}
		double side = Math.PI - rowSlots * WheelExtraRowRules.SLOT_SPAN / 2 - ARC_AIR;
		int left = leftPlaces(places);
		if (place < left) {
			double width = side / left;
			return new Sector(2 * Math.PI - (place + 1) * width, width);
		}
		double width = side / (places - left);
		return new Sector(side - (place - left + 1) * width, width);
	}

	/** The place under the pointer (offset from the wheel's centre at scale 1, y down), or -1 off the ring. */
	public static int placeAt(double xOffset, double yOffset, int places, int rowSlots, Band band) {
		double distance = Math.hypot(xOffset, yOffset);
		if (band.outside() ? distance < band.reach() : distance < band.hub() || distance >= band.reach()) {
			return -1;
		}
		if (sharesBand(rowSlots, band) && WheelExtraRowRules.slotAt(xOffset, yOffset, rowSlots) >= 0) {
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
			double miss = Math.max(sector.start() - angle, angle - sector.start() - sector.width());
			if (miss <= 0) {
				return place;
			}
			if (miss < nearestMiss) {
				nearest = place;
				nearestMiss = miss;
			}
		}
		return nearest;
	}

	/** Whether the pointer is in the hub of a ring that lies within the abilities', where it picks nothing. */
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

	private static boolean sharesBand(int rowSlots, Band band) {
		return band.outside() && rowSlots > 0;
	}

	private static int leftPlaces(int places) {
		return (places + 1) / 2;
	}
}
