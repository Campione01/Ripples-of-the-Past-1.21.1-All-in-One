package rotp.core.client.input.controlscheme;

import javax.annotation.Nullable;

/**
 * Whether the bar shown now is out of sight. It is hidden for as long as it is the one shown: with another one it is over, and
 * it does not come back with the first. Kept free of client classes so that a GameTest can check it.
 *
 * @param <S> what a shown bar is told by
 */
public final class HiddenBar<S> {
	@Nullable private S hidden;

	public void toggle(S shown) {
		hidden = isHidden(shown) ? null : shown;
	}

	/** To be asked at every change of what is shown, not only when it is drawn. */
	public boolean isHidden(S shown) {
		if (hidden != null && !hidden.equals(shown)) {
			hidden = null;
		}
		return hidden != null;
	}

	/** Whether anything is hidden, by what was shown when that was last asked. */
	public boolean any() {
		return hidden != null;
	}

	public void show() {
		hidden = null;
	}
}
