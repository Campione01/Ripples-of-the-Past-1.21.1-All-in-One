package rotp.addons.hermitpurple.client;

/** The target picker's pages: as many rows as fit between the search field and the page buttons. */
public final class HermitTargetPaging {
    public static final int FIRST_ROW_Y = 62;
    public static final int ROW_STEP = 22;
    public static final int ROW_HEIGHT = 20;
    /** The page buttons' top, from the screen's bottom. */
    public static final int FOOTER_FROM_BOTTOM = 34;

    private HermitTargetPaging() {}

    public static int rowsPerPage(int screenHeight) {
        int room = screenHeight - FOOTER_FROM_BOTTOM - 2 - FIRST_ROW_Y;
        return Math.max(1, (room - ROW_HEIGHT) / ROW_STEP + 1);
    }

    public static int maxPage(int entries, int rowsPerPage) {
        return Math.max(0, (entries - 1) / Math.max(1, rowsPerPage));
    }
}
