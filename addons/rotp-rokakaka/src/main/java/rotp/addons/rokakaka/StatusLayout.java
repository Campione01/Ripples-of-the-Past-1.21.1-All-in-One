package rotp.addons.rokakaka;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;

/**
 * Where the status overview's parts go in the 1.16 Hamon window (330 x 290 where there is room, never under 230 x 227):
 * the figure at three times beside the seven zones, two slots to a row (the arms, the legs, head and torso, the heart),
 * and under them the rock disease line, the brain stone line when there is one, and the fusion line. No client classes,
 * so the game tests can check it.
 */
record StatusLayout(Box window, Box inside, int left, int right, int gridTop, int gridLeft, int cellWidth, int figureX,
        int figureY, int linesY, int bottom) {
    static final int PITCH = HamonLayout.SLOT_PITCH;
    static final int SLOT = HamonLayout.SLOT;
    static final int ICON = 16;
    static final int FIGURE_SCALE = 3;
    static final int FIGURE_WIDTH = 20 * FIGURE_SCALE;
    static final int FIGURE_HEIGHT = 28 * FIGURE_SCALE;
    static final int ZONES = 7;
    static final int COLUMNS = 2;
    static final int ROWS = (ZONES + COLUMNS - 1) / COLUMNS;
    /** A line led by its icon: rock disease, brain stone, the fusion. */
    static final int ICON_LINE = 18;
    static final int TOP = 4;
    static final int BOTTOM = 6;
    static final int GAP = 4;

    static StatusLayout forScreen(int screenWidth, int screenHeight) {
        Box window = HamonLayout.window(screenWidth, screenHeight);
        Box inside = window.inside();
        int left = inside.x() + 8;
        int right = inside.right() - 8;
        int gridTop = inside.y() + TOP;
        int gridLeft = left + FIGURE_WIDTH + 10;
        int cellWidth = (right - gridLeft - GAP) / COLUMNS;
        int gridHeight = ROWS * PITCH - 2;
        return new StatusLayout(window, inside, left, right, gridTop, gridLeft, cellWidth, left,
                gridTop + (gridHeight - FIGURE_HEIGHT) / 2, gridTop + gridHeight + GAP, inside.bottom() - BOTTOM);
    }

    int width() {
        return right - left;
    }

    int cellX(int zone) {
        return gridLeft + zone % COLUMNS * (cellWidth + GAP);
    }

    int cellY(int zone) {
        return gridTop + zone / COLUMNS * PITCH;
    }

    /** The room for a zone's words beside its slot, less the temporary limb's icon at the cell's end when it has one. */
    int textRoom(boolean limb) {
        return cellWidth - SLOT - 4 - (limb ? ICON + 2 : 0);
    }

    /** The room for an icon line's words. */
    int lineRoom() {
        return width() - ICON - 4;
    }

    int brainY() {
        return linesY + ICON_LINE;
    }

    /** Under the brain stone line when it is drawn, else straight under the rock disease line. */
    int fusionY(boolean brain) {
        return linesY + ICON_LINE * (brain ? 2 : 1);
    }
}
