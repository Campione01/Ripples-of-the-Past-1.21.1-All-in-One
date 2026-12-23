package rotp.core.api.history;

/** How a {@link BlockCopy} or an {@link EntityCopy} brings its thing back. */
public enum CopyWay {
	/** By its own saved data, which is known to bring all of it back. */
	WHOLE,
	/**
	 * Its own saved data loses something, or cannot be written or read. What can be seen from outside is kept beside it:
	 * items, fluids and energy, for a being also health, effects and attributes. What only the thing itself knows is lost
	 * if it has to be made anew.
	 */
	PARTS,
	/** As {@link #PARTS}, and the thing itself is at hand: if it left the world since, it comes back alive. */
	OBJECT
}
