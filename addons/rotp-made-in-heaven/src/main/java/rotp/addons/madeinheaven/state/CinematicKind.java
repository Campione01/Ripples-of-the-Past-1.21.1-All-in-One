package rotp.addons.madeinheaven.state;

/** Which cinematic every client plays from the server's start tick (the cinematic lane builds the looks). */
public enum CinematicKind {
    NONE,
    /** The end of the universe, the cut at the Big Bang's white peak, the formation and the arrival. */
    RESET,
    /** The reset limit was reached: the same cinematic with no cut, and nothing changes. */
    EFFECT_ONLY,
    /** The user died before T0: the shortened cinematic of the second reset; no new universe. */
    SECOND_RESET;

    public static CinematicKind byId(int id) {
        CinematicKind[] kinds = values();
        return id >= 0 && id < kinds.length ? kinds[id] : NONE;
    }
}
