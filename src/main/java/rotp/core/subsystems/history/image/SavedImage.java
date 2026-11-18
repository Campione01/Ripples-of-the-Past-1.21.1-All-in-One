package rotp.core.subsystems.history.image;

import javax.annotation.Nullable;

/**
 * A world saved data as it was at a mark.
 *
 * @param data          its saved form; null if it did not exist
 * @param fetchesAtMark how often its storage had handed it out by then
 */
public record SavedImage(@Nullable TagBytes data, int fetchesAtMark) {

	public int size() {
		return data != null ? data.size() : 0;
	}
}
