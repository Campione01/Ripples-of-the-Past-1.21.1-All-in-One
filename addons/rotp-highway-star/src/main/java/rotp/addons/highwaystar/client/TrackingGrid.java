package rotp.addons.highwaystar.client;

/** The tracking page's grid: rows of tiles, the last row counted even when it is not full. */
public final class TrackingGrid {
    private TrackingGrid() {}

    public static int rows(int count, int columns) {
        return count <= 0 ? 0 : (count + columns - 1) / columns;
    }

    /** From the first tile's top to the last row's bottom. */
    public static int contentHeight(int count, int columns, int tile, int step) {
        int rows = rows(count, columns);
        return rows == 0 ? 0 : (rows - 1) * step + tile;
    }

    public static int maxScroll(int count, int columns, int tile, int step, int view) {
        return Math.max(0, contentHeight(count, columns, tile, step) - view);
    }
}
