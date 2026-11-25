package rotp.core.api.creature;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;

/**
 * Whose a creature is: its owner and the kind of tie, named by the id of the provider that found it.
 * {@code until} is the game time at which the tie ends by itself (a Gold Experience lifeform at the end of its counting
 * time), {@link #OPEN} when it has no end of its own. {@code defenceRadius} is how far it defends its owner in the
 * Defensive stance, without orders ({@link #DEFAULT_DEFENCE_RADIUS}; a Requiem lifeform's is wider).
 */
public record Bond(UUID owner, ResourceLocation source, long until, double defenceRadius) {
	public static final long OPEN = Long.MAX_VALUE;
	public static final double DEFAULT_DEFENCE_RADIUS = 12.0D;

	public Bond {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(source, "source");
		if (!(defenceRadius >= 0.0D) || Double.isInfinite(defenceRadius)) {
			throw new IllegalArgumentException("Bad defence radius: " + defenceRadius);
		}
	}

	public Bond(UUID owner, ResourceLocation source, long until) {
		this(owner, source, until, DEFAULT_DEFENCE_RADIUS);
	}

	public Bond(UUID owner, ResourceLocation source) {
		this(owner, source, OPEN, DEFAULT_DEFENCE_RADIUS);
	}

	public boolean holdsAt(long gameTime) {
		return gameTime < until;
	}
}
