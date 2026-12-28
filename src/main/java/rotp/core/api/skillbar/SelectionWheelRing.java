package rotp.core.api.skillbar;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A second ring of the ability selection wheel, an add-on's own beside the ring of abilities, see {@link SelectionWheelRings}.
 * The places share the ring evenly in their order: the middle of the first one is straight up, the others follow
 * counter-clockwise, so the second is left of the top and the last right of it. With just two beside the bar's extra row the
 * first has the right side and the second the left.
 * Give an entry that is not there for now an {@link Entry#empty empty} place where the others should keep their angles.
 *
 * @param places 1 to {@value #MAX_PLACES} places, the empty ones included; the ids and the numbers differ
 * @param onPick run on the client's thread when the player lets go over an entry he can pick, with that entry; the wheel is
 *               closed by then, so it may open a screen. The add-on sends its own packet and its server checks the use again.
 */
public record SelectionWheelRing(List<Entry> places, Consumer<Entry> onPick) {
	public static final int MAX_PLACES = 16;
	/** Texts of an entry after its name. */
	public static final int MAX_LINES = 2;

	public SelectionWheelRing {
		Objects.requireNonNull(places, "places");
		Objects.requireNonNull(onPick, "onPick");
		if (places.isEmpty() || places.size() > MAX_PLACES) {
			throw new IllegalArgumentException("A wheel's ring has 1 to " + MAX_PLACES + " places, not " + places.size());
		}
		places = List.copyOf(places);
		Set<ResourceLocation> ids = new HashSet<>();
		Set<Integer> numbers = new HashSet<>();
		for (Entry entry : places) {
			if (!entry.isEmpty() && !ids.add(entry.id())) {
				throw new IllegalArgumentException("Two entries of a wheel's ring are " + entry.id());
			}
			if (entry.number() != Entry.NO_NUMBER && !numbers.add(entry.number())) {
				throw new IllegalArgumentException("Two places of a wheel's ring have the number " + entry.number());
			}
		}
	}

	/** The place of the entry with this id, or -1. */
	public int placeOf(@Nullable ResourceLocation id) {
		for (int i = 0; id != null && i < places.size(); i++) {
			if (id.equals(places.get(i).id())) {
				return i;
			}
		}
		return -1;
	}

	/** The place with this number, empty or not, or -1. */
	public int placeOfNumber(int number) {
		for (int i = 0; number != Entry.NO_NUMBER && i < places.size(); i++) {
			if (places.get(i).number() == number) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * What an entry costs, shown last in the line that names it.
	 *
	 * @param icon       a GUI sprite of {@value #ICON_SIZE} x {@value #ICON_SIZE} before the number, by its sprite id
	 * @param affordable whether the player has that much; else the number is red. The entry can still be picked.
	 */
	public record Price(ResourceLocation icon, Component amount, boolean affordable) {
		public static final int ICON_SIZE = 9;

		public Price {
			Objects.requireNonNull(icon, "icon");
			Objects.requireNonNull(amount, "amount");
		}
	}

	/**
	 * One place of the ring; make it with {@link #of} or {@link #empty} and the {@code with} methods.
	 *
	 * @param id           tells the entry from the others from one frame to the next; null for an empty place
	 * @param icon         a 16 x 16 texture, drawn whole ({@link #guiSprite} for a GUI sprite); null for an empty place
	 * @param name         shown while the pointer is on the place; null (an empty place only) for nothing
	 * @param lines        up to {@value SelectionWheelRing#MAX_LINES} texts after the name, for example the target; a colour of their own stays
	 * @param number       the number key that points at the place while the pointer is on this ring, 1 for the first key, drawn
	 *                     beside it; {@link #NO_NUMBER} for none. Past the bar's ten number keys none is drawn.
	 * @param lockedReason null for an entry the player can pick; else the entry is dim, says this instead of its lines and cannot be picked
	 * @param timeLeft     the share of its time still to run, 1 for all of it; at 0 it cannot be picked any more.
	 *                     {@link #NO_TIME_LIMIT} for an entry that stays
	 * @param price        what it costs, null for nothing
	 */
	public record Entry(@Nullable ResourceLocation id, @Nullable ResourceLocation icon, @Nullable Component name,
			List<Component> lines, int number, @Nullable Component lockedReason, float timeLeft,
			@Nullable Price price) {
		public static final int NO_NUMBER = 0;
		public static final float NO_TIME_LIMIT = -1.0F;

		public Entry {
			if ((id == null) != (icon == null)) {
				throw new IllegalArgumentException("An entry of a wheel's ring has an id and an icon, an empty place neither: " + id);
			}
			if (id != null) {
				Objects.requireNonNull(name, "name");
			}
			lines = List.copyOf(lines);
			if (lines.size() > MAX_LINES) {
				throw new IllegalArgumentException("An entry of a wheel's ring has up to " + MAX_LINES + " lines, not " + lines.size());
			}
			if (number < NO_NUMBER) {
				throw new IllegalArgumentException("A place's number counts from 1: " + number);
			}
			timeLeft = timeLeft == NO_TIME_LIMIT ? timeLeft : shareOf(timeLeft);
		}

		public static Entry of(ResourceLocation id, ResourceLocation icon, Component name) {
			return new Entry(Objects.requireNonNull(id, "id"), Objects.requireNonNull(icon, "icon"), name, List.of(), NO_NUMBER,
					null, NO_TIME_LIMIT, null);
		}

		/** A place with nothing in it: it keeps its room and its number and cannot be picked. */
		public static Entry empty(@Nullable Component name) {
			return new Entry(null, null, name, List.of(), NO_NUMBER, null, NO_TIME_LIMIT, null);
		}

		/** The texture of a GUI sprite of 16 x 16, for {@link #icon}. */
		public static ResourceLocation guiSprite(ResourceLocation sprite) {
			return sprite.withPath(path -> "textures/gui/sprites/" + path + ".png");
		}

		public Entry withLines(Component... lines) {
			return new Entry(id, icon, name, List.of(lines), number, lockedReason, timeLeft, price);
		}

		public Entry withNumber(int number) {
			return new Entry(id, icon, name, lines, number, lockedReason, timeLeft, price);
		}

		public Entry withLockedReason(@Nullable Component lockedReason) {
			return new Entry(id, icon, name, lines, number, lockedReason, timeLeft, price);
		}

		/** @param timeLeft the share still to run, 1 for all of it; anything below 0 is a time that has run out */
		public Entry withTimeLeft(float timeLeft) {
			return new Entry(id, icon, name, lines, number, lockedReason, shareOf(timeLeft), price);
		}

		public Entry withPrice(@Nullable Price price) {
			return new Entry(id, icon, name, lines, number, lockedReason, timeLeft, price);
		}

		private static float shareOf(float timeLeft) {
			return timeLeft > 0 ? Math.min(timeLeft, 1.0F) : 0.0F;
		}

		public boolean isEmpty() {
			return id == null;
		}

		public boolean isLocked() {
			return lockedReason != null;
		}

		/** Whether letting go here takes the entry. */
		public boolean canPick() {
			return !isEmpty() && !isLocked() && timeLeft != 0;
		}
	}
}
