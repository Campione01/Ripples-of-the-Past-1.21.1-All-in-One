package rotp.core.client.input.controlscheme;

/**
 * An open screen (not the selection wheel) marks every ability inactive ({@code Ability.cl_abilityInputState}), and the
 * marks are cached for the rest of the tick ({@code Power.updateAvailableMoves}). A press in the moments after the screen
 * closed met them and resolved nothing: R773, the first X after TWOH's Truth Page did nothing, a hold of it too, and only
 * the next press worked. The client computes the states again as soon as it sees the screen gone. Kept free of client
 * classes so a GameTest can check it.
 */
public final class ScreenHeldAbilities {
	private ScreenHeldAbilities() {}

	/** Whether the abilities' states must be computed again: a screen held them when last seen, and none does now. */
	public static boolean mustRecompute(boolean heldWhenLastSeen, boolean heldNow) {
		return heldWhenLastSeen && !heldNow;
	}
}
