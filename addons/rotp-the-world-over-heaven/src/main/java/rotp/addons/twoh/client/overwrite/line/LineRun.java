package rotp.addons.twoh.client.overwrite.line;

/** What a line is in the middle of. Anything but {@link #IDLE} takes no change and no further press. */
public enum LineRun {
    IDLE,
    /** Pressed before the price was known; it goes out as soon as it is. */
    WAITING,
    /** Sent, not answered yet. */
    WRITING,
    /** The way back, sent and not answered yet. */
    UNDOING;

    public boolean busy() {
        return this != IDLE;
    }

    /** Whether it has been sent. */
    public boolean sent() {
        return this == WRITING || this == UNDOING;
    }
}
