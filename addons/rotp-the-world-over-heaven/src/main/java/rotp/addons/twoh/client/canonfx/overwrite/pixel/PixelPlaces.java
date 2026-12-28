package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.function.IntFunction;

import rotp.addons.twoh.client.canonfx.refvideo.RefTwirlPass;

/**
 * Where on the sheet of {@link PixelSheet} everything lies, in one table, so that no two pictures share a texel; and the
 * sizes, in cells. Pure.
 */
final class PixelPlaces {
    static final int BODIES = 16;
    /** A full charge on a player's body reaches 51 cells to each side, 41 down and 94 up. */
    static final int BODY_WIDE = 128;
    static final int BODY_HIGH = 160;
    static final int BODY_BELOW = 48;
    private static final int BODIES_A_ROW = PixelSheet.WIDTH / BODY_WIDE;
    /**
     * A body's pictures, all of one size: the flame behind it; before it the solid ones, the light at the breast and a blow that
     * comes from where the viewer stands; and the veil, the only one that is seen through.
     */
    static final int BEHIND = 0;
    static final int BEFORE = 1;
    static final int VEIL = 2;
    private static final int PICTURES = 3;
    private static final int PICTURE_ROWS = BODIES / BODIES_A_ROW * BODY_HIGH;

    static final int SHOTS = 16;
    /** A trail of 2.4 blocks to one side of the middle. */
    private static final int SHOT_WIDE = 160;
    private static final int SHOT_HIGH = 64;
    private static final int SHOTS_A_ROW = PixelSheet.WIDTH / SHOT_WIDE;
    private static final int SHOTS_FROM = 960;

    private static final int THIRD_ROW = 1152;
    static final int OWN_WIDE = 320;
    static final int OWN_HIGH = 64;
    static final PixelSheet.Place OWN = new PixelSheet.Place(0, THIRD_ROW);
    private static final int SPARK_SIDE = 32;
    /** The smoke of the recorded bodies in four ages beside one another; the light of their edges has a row of its own. */
    static final int SMOKE_SIDE = 64;
    static final int SMOKES = 4;
    private static final int EDGES_FROM = 1472;
    /** The line of a place, one row of cells over another in every size of cell. */
    private static final int LINE_LONG = 256;
    private static final int LINE_HIGH = 16;

    static final int ITEMS = 16;
    static final int ITEM_SIDE = 64;
    private static final int ITEMS_FROM = 1216;

    /** The bend of a write has to leave every one of them whole. */
    static final int BLOCKS = RefTwirlPass.Keep.MOST;
    /** Six faces of 32 by 32 cells, three beside one another. */
    static final int FACE = 32;
    private static final int BLOCK_WIDE = 3 * FACE;
    private static final int BLOCK_HIGH = 2 * FACE;
    private static final int BLOCKS_A_ROW = PixelSheet.WIDTH / BLOCK_WIDE;
    private static final int BLOCKS_FROM = 1280;

    private PixelPlaces() {}

    static PixelSlot body(int i) {
        PixelSheet.Place[] places = new PixelSheet.Place[PICTURES];
        for (int p = 0; p < PICTURES; p++) {
            places[p] = new PixelSheet.Place(i % BODIES_A_ROW * BODY_WIDE, p * PICTURE_ROWS + i / BODIES_A_ROW * BODY_HIGH);
        }
        return slot(places, p -> new PixelPicture(BODY_WIDE, BODY_HIGH, BODY_BELOW));
    }

    /** What is painted once, in the order of {@link PixelStill}'s numbers. */
    static PixelSlot still() {
        PixelSheet.Place[] places = {new PixelSheet.Place(384, THIRD_ROW), new PixelSheet.Place(0, EDGES_FROM),
                new PixelSheet.Place(640, THIRD_ROW), new PixelSheet.Place(320, THIRD_ROW)};
        return slot(places, p -> switch (p) {
            case PixelStill.SMOKE -> new PixelPicture(SMOKES * SMOKE_SIDE, SMOKE_SIDE, 0);
            case PixelStill.EDGE -> new PixelPicture(SMOKES * PixelStill.EDGE_RINGS * SMOKE_SIDE, SMOKE_SIDE, 0);
            case PixelStill.LINE -> new PixelPicture(LINE_LONG, LINE_HIGH, 0);
            default -> new PixelPicture(SPARK_SIDE, SPARK_SIDE, SPARK_SIDE / 2);
        });
    }

    static PixelSlot shot(int i) {
        return one(new PixelSheet.Place(i % SHOTS_A_ROW * SHOT_WIDE, SHOTS_FROM + i / SHOTS_A_ROW * SHOT_HIGH), SHOT_WIDE, SHOT_HIGH,
                SHOT_HIGH / 2);
    }

    static PixelSlot item(int i) {
        return one(new PixelSheet.Place(i * ITEM_SIDE, ITEMS_FROM), ITEM_SIDE, ITEM_SIDE, ITEM_SIDE / 2);
    }

    static PixelSlot block(int i) {
        return one(new PixelSheet.Place(i % BLOCKS_A_ROW * BLOCK_WIDE, BLOCKS_FROM + i / BLOCKS_A_ROW * BLOCK_HIGH), BLOCK_WIDE, BLOCK_HIGH, 0);
    }

    /** @param below how many cells the picture has under the middle of the screen */
    static PixelSlot ownView(int below) {
        return one(OWN, OWN_WIDE, OWN_HIGH, below);
    }

    private static PixelSlot one(PixelSheet.Place place, int width, int height, int below) {
        return slot(new PixelSheet.Place[] {place}, p -> new PixelPicture(width, height, below));
    }

    private static PixelSlot slot(PixelSheet.Place[] places, IntFunction<PixelPicture> picture) {
        PixelPicture[] shown = new PixelPicture[places.length];
        PixelPicture[] next = new PixelPicture[places.length];
        for (int i = 0; i < places.length; i++) {
            shown[i] = picture.apply(i);
            next[i] = picture.apply(i);
        }
        return new PixelSlot(places, shown, next);
    }
}
