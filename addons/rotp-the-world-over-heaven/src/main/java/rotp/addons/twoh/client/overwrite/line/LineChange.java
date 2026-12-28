package rotp.addons.twoh.client.overwrite.line;

/** What the player did to a {@link LineControl}. */
public sealed interface LineChange {
    /** Took an option, a stop or an entry by its id, or clicked a switch, which has one id for itself. */
    record Pick(String id) implements LineChange {}

    /**
     * Turned by notches, up being more or the next. {@code fine} asks for single steps; without it the source goes by the
     * size of step that crosses the range in a few turns.
     */
    record Turn(int notches, boolean fine) implements LineChange {}

    /** Set an amount to a place between its ends, 0 to 1. */
    record Slide(double fraction) implements LineChange {}

    record Type(String text) implements LineChange {}
}
