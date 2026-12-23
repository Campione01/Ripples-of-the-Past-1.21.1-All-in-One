package rotp.core.subsystems.entity_puppetcontrol;

/** What the one inside a steered body wants of its legs: forward and left from -1 to 1, the others held or not. */
public record SteeringKeys(float forward, float left, boolean jump, boolean sneak, boolean sprint) {
	public static final SteeringKeys NONE = new SteeringKeys(0.0F, 0.0F, false, false, false);
	/** How many bits of a packet's flags {@link #toFlags} takes, the lowest ones. */
	public static final int FLAG_BITS = 7;
	private static final int FORWARD = 1;
	private static final int BACK = 1 << 1;
	private static final int LEFT = 1 << 2;
	private static final int RIGHT = 1 << 3;
	private static final int JUMP = 1 << 4;
	private static final int SNEAK = 1 << 5;
	private static final int SPRINT = 1 << 6;

	/** As keys are pressed: a direction is wanted in full or not at all. */
	public int toFlags() {
		return (forward > 0.0F ? FORWARD : 0) | (forward < 0.0F ? BACK : 0) | (left > 0.0F ? LEFT : 0) | (left < 0.0F ? RIGHT : 0)
				| (jump ? JUMP : 0) | (sneak ? SNEAK : 0) | (sprint ? SPRINT : 0);
	}

	/** Bits above {@link #FLAG_BITS} are somebody else's. */
	public static SteeringKeys ofFlags(int flags) {
		return new SteeringKeys(((flags & FORWARD) != 0 ? 1.0F : 0.0F) - ((flags & BACK) != 0 ? 1.0F : 0.0F),
				((flags & LEFT) != 0 ? 1.0F : 0.0F) - ((flags & RIGHT) != 0 ? 1.0F : 0.0F),
				(flags & JUMP) != 0, (flags & SNEAK) != 0, (flags & SPRINT) != 0);
	}
}
