package rotp.addons.hermitpurple.client;

/**
 * Where the target picker puts its parts, as 1.16's Hermit Purple drew them: the hp_target.png box, 236 wide, grows by
 * 16-pixel units with the screen's height; the list runs inside it with the purple bar at its right; the five tabs
 * stand in one row on the box and the Random button under it.
 */
public record HermitTargetLayout(int width, int height) {
    public static final int TITLE_Y = 8;
    public static final int TITLE_COLOR = 0xFF55FF;
    public static final int BOX_WIDTH = 236;
    public static final int BOX_TOP = 64;
    public static final int TAB_Y = 42;
    public static final int TAB_WIDTH = 46;
    public static final int TAB_PITCH = 47;
    public static final int TAB_HEIGHT = 20;
    public static final int TABS = 5;
    public static final int SEARCH_Y = 78;
    public static final int SEARCH_WIDTH = 196;
    public static final int SEARCH_HEIGHT = 16;
    public static final int LIST_TOP = 88;
    public static final int ROW_HEIGHT = 24;
    public static final int HEADING_HEIGHT = 16;
    public static final int ROW_WIDTH = 200;
    public static final int ICON = 16;
    public static final int PICK = 20;
    public static final int BAR_WIDTH = 6;
    public static final int BUTTON_HEIGHT = 20;

    /** The box's 16-pixel middle units: as many as the height leaves, three at least. */
    public int units() {
        return Math.max(52, height - 128 - 16) / 16;
    }

    public int marginX() {
        return (width - 238) / 2;
    }

    public int boxX() {
        return marginX() + 3;
    }

    public int boxBottom() {
        return BOX_TOP + 8 + 16 * units() + 8;
    }

    public int listEnd() {
        return 80 + 16 * units() - 8;
    }

    public int viewport() {
        return listEnd() - LIST_TOP;
    }

    public int rowLeft() {
        return width / 2 - ROW_WIDTH / 2 + 2;
    }

    public int nameX(boolean icon) {
        return icon ? rowLeft() + ICON + 4 : rowLeft() + 4;
    }

    public int pickX() {
        return width / 2 + 50;
    }

    public int barX() {
        return rowLeft() + 204;
    }

    public int tabX(int tab) {
        return boxX() + 1 + tab * TAB_PITCH;
    }

    public int searchX() {
        return marginX() + 28;
    }

    public int magnifierX() {
        return boxX() + 10;
    }

    public int randomY() {
        return listEnd() + 12;
    }

    /** The width a name may take before the pick button. */
    public int nameWidth(boolean icon) {
        return pickX() - 4 - nameX(icon);
    }
}
