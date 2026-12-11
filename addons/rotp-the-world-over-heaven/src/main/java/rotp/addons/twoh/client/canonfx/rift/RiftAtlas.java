package rotp.addons.twoh.client.canonfx.rift;

/**
 * The rift shapes (CANON-FX.md 3.7): one 256 x 256 atlas made by realm/tools/make_canon_textures.py from
 * canon_sprites.py, 16 texels to a block. The mask atlas carries the opening (A), the edge distance (G, 32 a texel) and
 * the kind (B); the baked one is the shell picture a shader pack lights. The table below is that generator's output (the
 * contract checks it against the picture).
 */
public final class RiftAtlas {
    public static final String MASK_PATH = "textures/fx/canon/rift_mask.png";
    public static final String BAKED_PATH = "textures/fx/canon/rift_baked.png";
    public static final int SIZE = 256;
    public static final int CRACKS = 0;
    public static final int SMALL = 8;
    public static final int SHARDS = 12;
    public static final int BLOTCHES = 18;
    public static final int COUNT = 22;

    /** x, y, w, h, max edge distance of each sprite (texels). */
    static final int[][] CELLS = {
            {0, 0, 64, 16, 4}, {0, 16, 64, 16, 4}, {0, 32, 64, 16, 3}, {0, 48, 64, 16, 3},
            {0, 64, 64, 16, 4}, {0, 80, 64, 16, 4}, {0, 96, 64, 16, 3}, {0, 112, 64, 16, 4},
            {64, 0, 32, 16, 3}, {64, 16, 32, 16, 4}, {64, 32, 32, 16, 3}, {64, 48, 32, 16, 3},
            {96, 0, 24, 32, 6}, {120, 0, 24, 32, 5}, {144, 0, 24, 32, 6},
            {96, 32, 24, 32, 6}, {120, 32, 24, 32, 6}, {144, 32, 24, 32, 7},
            {64, 192, 32, 32, 6}, {96, 192, 32, 32, 7}, {128, 192, 32, 32, 8}, {160, 192, 32, 32, 7},
    };

    private RiftAtlas() {}

    public static float u0(int sprite) {
        return CELLS[sprite][0] / (float) SIZE;
    }

    public static float v0(int sprite) {
        return CELLS[sprite][1] / (float) SIZE;
    }

    public static float u1(int sprite) {
        return (CELLS[sprite][0] + CELLS[sprite][2]) / (float) SIZE;
    }

    public static float v1(int sprite) {
        return (CELLS[sprite][1] + CELLS[sprite][3]) / (float) SIZE;
    }

    /** Width over height of the sprite. */
    public static float aspect(int sprite) {
        return CELLS[sprite][2] / (float) CELLS[sprite][3];
    }

    public static int maxDistance(int sprite) {
        return CELLS[sprite][4];
    }
}
