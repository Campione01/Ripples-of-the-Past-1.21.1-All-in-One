package rotp.addons.inasilentway.client;

/**
 * What the Sound Library asks of the server when it closes. The press that opened it leaves the active sound alone, so
 * a choice is sent at once with SoundBank.Select, and a cancel sends nothing. Sounds are SoundKind ordinals, so a plain
 * test can run it without the game.
 */
public final class SoundLibraryPick {
    public static final int NOTHING = -1;

    private SoundLibraryPick() {}

    /** The sound to select for a panel closed on {@code chosen} ({@link #NOTHING} for a cancel), or nothing to send. */
    public static int ask(int chosen, int active) {
        return chosen != NOTHING && chosen != active ? chosen : NOTHING;
    }
}
