package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

import rotp.core.api.skillbar.SelectionWheelRing;

import net.minecraft.resources.ResourceLocation;

/**
 * What the open wheel points at on an add-on's ring: the place under the pointer, or the one a number key or a scroll step
 * went to for as long as the pointer rests. It holds on to the entry, not to the place: an entry that moved in the ring is
 * followed and one that went is let go, so that nothing the player did not see is taken. Kept free of client classes so a test
 * can check it.
 */
public final class WheelRingSelection {
	private int place = -1;
	@Nullable private ResourceLocation id;

	/** The place pointed at, -1 for none: then the wheel's other slots have the pointer and the number keys. */
	public int place() {
		return place;
	}

	/** The entry pointed at; null off the ring and on an empty place. */
	@Nullable
	public ResourceLocation id() {
		return id;
	}

	/**
	 * The ring as it is now.
	 *
	 * @param ring         null when the wheel has none
	 * @param ignoreMouse  the pointer rests where the wheel put it, so the last pick stands
	 * @param pointerPlace the place under the pointer, -1 for none
	 */
	public void update(@Nullable SelectionWheelRing ring, boolean ignoreMouse, int pointerPlace) {
		if (ring == null) {
			leave();
		}
		else if (!ignoreMouse) {
			pointAt(ring, pointerPlace);
		}
		else if (id != null) {
			pointAt(ring, ring.placeOf(id));
		}
		else if (place >= ring.places().size() || place >= 0 && !ring.places().get(place).isEmpty()) {
			leave();
		}
	}

	public void pointAt(SelectionWheelRing ring, int newPlace) {
		boolean onRing = newPlace >= 0 && newPlace < ring.places().size();
		place = onRing ? newPlace : -1;
		id = onRing ? ring.places().get(newPlace).id() : null;
	}

	public void leave() {
		place = -1;
		id = null;
	}
}
