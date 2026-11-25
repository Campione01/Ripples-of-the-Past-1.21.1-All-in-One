package rotp.core.api.creature;

import java.util.Locale;

import javax.annotation.Nullable;

/**
 * How a bonded creature picks its fights. NATURAL, the default, keeps its species' instincts and only spares its owner
 * and friends; the others are set by the Stance order for the order's time.
 */
public enum Stance {
	NATURAL,
	/** Starts no fight; still answers whoever hits it. */
	PASSIVE,
	/** Fights HOSTILE beings only, and goes for them. */
	DEFENSIVE,
	/** Its instincts, and goes for HOSTILE beings and any monster near. */
	AGGRESSIVE;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String translationKey() {
		return "jojo_ripples.stance." + id();
	}

	@Nullable
	public static Stance byId(@Nullable String id) {
		if (id != null) {
			for (Stance stance : values()) {
				if (stance.id().equals(id)) {
					return stance;
				}
			}
		}
		return null;
	}
}
