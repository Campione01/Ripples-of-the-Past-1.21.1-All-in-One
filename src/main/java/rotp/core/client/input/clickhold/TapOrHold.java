package rotp.core.client.input.clickhold;

import javax.annotation.Nullable;

/**
 * One key of which a tap and holding it do different things: the tap acts as the key is let go. Where holding it means nothing
 * the press itself is the tap. Kept free of client classes so that a GameTest can check it.
 *
 * @param <K> what a key is told by
 */
public final class TapOrHold<K> {
	/** What the player has done with the key. */
	public enum Result {
		NOTHING, TAP,
		/** Held long enough; it stays down. */
		HOLD,
		/** Let go after {@link #HOLD}. */
		LET_GO,
		/** Lost after {@link #HOLD}, without being let go by the player. */
		GIVEN_UP
	}

	private final float holdTicks;
	@Nullable private K down;
	private boolean waiting;
	private boolean held;
	private float ticks;

	/** @param holdTicks how long the key has to be down for a hold, in ticks */
	public TapOrHold(float holdTicks) {
		this.holdTicks = holdTicks;
	}

	/** @param holdable whether holding the key means something now */
	public Result press(K key, boolean holdable) {
		down = key;
		waiting = holdable;
		held = false;
		ticks = 0;
		return holdable ? Result.NOTHING : Result.TAP;
	}

	/** Whether this is the key that is down now, however its press ended. */
	public boolean isDown(K key) {
		return key.equals(down);
	}

	/** Time passes, in ticks. */
	public Result pass(float passed) {
		if (!waiting) {
			return Result.NOTHING;
		}
		ticks += passed;
		if (ticks < holdTicks) {
			return Result.NOTHING;
		}
		waiting = false;
		held = true;
		return Result.HOLD;
	}

	public Result release() {
		Result result = waiting ? Result.TAP : held ? Result.LET_GO : Result.NOTHING;
		forget();
		return result;
	}

	/** The key is no longer the player's to let go: the window has lost the keyboard, the world is left. */
	public Result giveUp() {
		Result result = held ? Result.GIVEN_UP : Result.NOTHING;
		forget();
		return result;
	}

	private void forget() {
		down = null;
		waiting = false;
		held = false;
	}
}
