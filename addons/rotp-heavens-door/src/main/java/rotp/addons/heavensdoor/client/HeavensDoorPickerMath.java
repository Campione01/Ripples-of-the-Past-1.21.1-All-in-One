package rotp.addons.heavensdoor.client;

/** The book's live time and the player picker's pages: what fits between the title and the page buttons. */
public final class HeavensDoorPickerMath {
    public static final int FIRST_ROW_Y = 42;
    public static final int ROW_STEP = 24;
    public static final int ROW_HEIGHT = 20;
    /** The page buttons' top, from the screen's bottom. */
    public static final int FOOTER_FROM_BOTTOM = 32;

    private HeavensDoorPickerMath() {}

    public static int rowsPerPage(int screenHeight) {
        int room = screenHeight - FOOTER_FROM_BOTTOM - 2 - FIRST_ROW_Y;
        return Math.max(1, (room - ROW_HEIGHT) / ROW_STEP + 1);
    }

    public static int maxPage(int options, int rowsPerPage) {
        return Math.max(0, (options - 1) / Math.max(1, rowsPerPage));
    }

    /** Whole seconds left, counted down from the snapshot's ticks since the book opened. */
    public static long remainingSeconds(long snapshotTicks, long openedAt, long now) {
        long left = Math.max(0L, snapshotTicks - Math.max(0L, now - openedAt));
        return (left + 19L) / 20L;
    }
}
