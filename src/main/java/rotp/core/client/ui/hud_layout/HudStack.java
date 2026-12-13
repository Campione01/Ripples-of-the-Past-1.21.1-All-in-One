package rotp.core.client.ui.hud_layout;

/**
 * A region of the screen whose members keep out of each other's way. Each member stays at its default box unless that
 * box is too close to one placed before it (or to one of the region's vanilla boxes); it then moves along the region's
 * direction until it is clear by the gap. A member the player moved leaves its region.
 */
public enum HudStack {
	/** Under vanilla's effect rows where a narrow screen brings them over the column. */
	TOP_LEFT(Direction.DOWN, 1),
	/** Under vanilla's effect rows. */
	TOP_RIGHT(Direction.DOWN, 1),
	/** Under the boss bars. */
	TOP_CENTRE(Direction.DOWN, 4),
	BOTTOM_LEFT(Direction.UP, 2),
	/** Above the action bar's box. */
	MESSAGES(Direction.UP, 2),
	/** Beside the hotbar on the main arm's side: resolved each frame to {@link #HOTBAR_RIGHT} or {@link #HOTBAR_LEFT}. */
	HOTBAR_MAIN_SIDE(Direction.RIGHT, 2),
	/** Beside the hotbar on the offhand's side: resolved each frame to {@link #HOTBAR_RIGHT} or {@link #HOTBAR_LEFT}. */
	HOTBAR_OFF_SIDE(Direction.LEFT, 2),
	/** The physical sides: members of all three hotbar stacks that land on a side pack together. */
	HOTBAR_RIGHT(Direction.RIGHT, 2),
	HOTBAR_LEFT(Direction.LEFT, 2),
	CROSSHAIR_RIGHT(Direction.RIGHT, 2),
	CROSSHAIR_LEFT(Direction.LEFT, 2),
	CROSSHAIR_BELOW(Direction.DOWN, 2);

	public enum Direction { DOWN, UP, RIGHT, LEFT }

	private final Direction direction;
	private final int gap;

	HudStack(Direction direction, int gap) {
		this.direction = direction;
		this.gap = gap;
	}

	public Direction direction() {
		return direction;
	}

	public int gap() {
		return gap;
	}

	/** The physical stack this one packs in for the player's main arm. */
	public HudStack resolve(boolean mainArmRight) {
		return switch (this) {
			case HOTBAR_MAIN_SIDE -> mainArmRight ? HOTBAR_RIGHT : HOTBAR_LEFT;
			case HOTBAR_OFF_SIDE -> mainArmRight ? HOTBAR_LEFT : HOTBAR_RIGHT;
			default -> this;
		};
	}
}
