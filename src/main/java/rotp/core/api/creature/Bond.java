package rotp.core.api.creature;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;

/**
 * Whose a creature is: its owner and the kind of tie, named by the id of the provider that found it.
 * {@code until} is the game time at which the tie ends by itself (a Gold Experience lifeform at the end of its counting
 * time), {@link #OPEN} when it has no end of its own.
 */
public record Bond(UUID owner, ResourceLocation source, long until) {
	public static final long OPEN = Long.MAX_VALUE;

	public Bond {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(source, "source");
	}

	public Bond(UUID owner, ResourceLocation source) {
		this(owner, source, OPEN);
	}

	public boolean holdsAt(long gameTime) {
		return gameTime < until;
	}
}
