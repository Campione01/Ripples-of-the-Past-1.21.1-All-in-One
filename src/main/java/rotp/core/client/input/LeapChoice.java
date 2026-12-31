package rotp.core.client.input;

/**
 * The 1.16 leap rules, free of the game: which power leaps (the open bar's only), what triggers a leap, what counts as
 * on the ground, and the ridden jump a leap's press must not start.
 */
public final class LeapChoice {
	/** The bar open on the HUD: none, the Stand's (summoned Stand) or the player power's. */
	public enum Bar {
		NONE, STAND, PLAYER_POWER
	}

	public enum Pick {
		NONE, STAND, PLAYER_POWER
	}

	private LeapChoice() {}

	/**
	 * The open bar's power leaps when it can; never the Stand in place of a player power, nor the other way round. Of
	 * several player powers it is the same one whichever's bar is open: PlayerPower#leapingPower.
	 */
	public static Pick pick(Bar bar, boolean standCanLeap, boolean playerCanLeap) {
		return switch (bar) {
			case STAND -> standCanLeap ? Pick.STAND : Pick.NONE;
			case PLAYER_POWER -> playerCanLeap ? Pick.PLAYER_POWER : Pick.NONE;
			case NONE -> Pick.NONE;
		};
	}

	/** Jump with sneak on foot, jump alone while riding. */
	public static boolean triggers(boolean passenger, boolean sneak, boolean jump) {
		return jump && (passenger || sneak);
	}

	/** A Road Roller never counts as on the ground; a Leaves Glider does within a block of it. */
	public static boolean onGround(boolean playerOnGround, boolean vehicleOnGround, boolean vehicleIsRoadRoller,
			boolean vehicleIsGlider, boolean gliderWithinOneBlock) {
		if (vehicleIsRoadRoller) {
			return false;
		}
		if (vehicleIsGlider && gliderWithinOneBlock) {
			return true;
		}
		return playerOnGround || vehicleOnGround;
	}

	/** Holds the jump key off after a leap until it is let go, so a held press does not charge a ridden jump too. */
	public static final class JumpLatch {
		private boolean armed;

		public void onLeap() {
			armed = true;
		}

		/** Whether this tick's held jump key belongs to the leap; letting go disarms the latch. */
		public boolean swallow(boolean jumpHeld) {
			if (!jumpHeld) {
				armed = false;
			}
			return armed;
		}

		public void reset() {
			armed = false;
		}
	}
}
