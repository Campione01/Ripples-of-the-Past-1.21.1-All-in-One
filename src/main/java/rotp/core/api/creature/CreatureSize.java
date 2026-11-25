package rotp.core.api.creature;

import net.minecraft.world.entity.Entity;

/**
 * The size classes of creatures, by hitbox: the lines of Gold Experience's creation caps (small at its first Resolve
 * level, small-medium at the third, medium at the fifth) and the "smaller than medium" of the Disguise order.
 */
public enum CreatureSize {
	SMALL(1.0D, 1.5D),
	SMALL_MEDIUM(1.2D, 1.8D),
	MEDIUM(1.4D, 2.0D),
	LARGE(Double.MAX_VALUE, Double.MAX_VALUE);

	private static final double EPSILON = 1.0E-4D;
	private final double maxWidth;
	private final double maxHeight;

	CreatureSize(double maxWidth, double maxHeight) {
		this.maxWidth = maxWidth;
		this.maxHeight = maxHeight;
	}

	public double maxWidth() {
		return maxWidth;
	}

	public double maxHeight() {
		return maxHeight;
	}

	/** The smallest class whose width and height both hold the entity's current hitbox. */
	public static CreatureSize of(Entity entity) {
		return of(entity.getBbWidth(), entity.getBbHeight());
	}

	public static CreatureSize of(double width, double height) {
		for (CreatureSize size : values()) {
			if (width <= size.maxWidth + EPSILON && height <= size.maxHeight + EPSILON) {
				return size;
			}
		}
		return LARGE;
	}

	/** Small or small-medium: smaller than medium. */
	public boolean isBelowMedium() {
		return this == SMALL || this == SMALL_MEDIUM;
	}
}
