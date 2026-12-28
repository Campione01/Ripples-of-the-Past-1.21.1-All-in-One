package rotp.addons.twoh.client.timefield;

/**
 * The time-field look's numbers (owner 2026-12-12, TIME-RECOMMENDATIONS "now" 1): which fields get it, the start
 * ring, the colour's retreat at the end, the tints, and the boundary as the post pass reads it, relative to the
 * camera's chunk corner so a near edge keeps its precision however far out the world is. Pure.
 */
public final class FieldLookMath {
    /** The ring that spreads from the centre to the boundary when a field starts: 0.6 s. */
    public static final int RING_TICKS = 12;
    /** The colour drawing back from the boundary to the centre when a field ends. */
    public static final int RETREAT_TICKS = 12;
    public static final int MAX_FIELDS = 8;
    /** The chunk grid around the camera's chunk that chunk-set fields are written into, the camera's chunk at HALF. */
    public static final int GRID = 128;
    public static final int GRID_HALF = GRID / 2;
    /** The tint inside a slowed or sped-up field. */
    public static final float TINT = 0.12F;
    /** A boundary coordinate further than this from the camera's chunk is cut to it; it is out of sight. */
    public static final float FAR = 65_536F;
    /** Blocks past the view's reach in which a field still counts as in sight: the camera's own chunk and its next step. */
    public static final float SIGHT_MARGIN = 16F;
    /** The shapes as the post pass reads them. AROUND has no boundary and is measured from the camera. */
    public static final int SQUARE = 1;
    public static final int CIRCLE = 2;
    public static final int CHUNKS = 3;
    public static final int AROUND = 4;
    public static final String TWOH = "rotp_twoh";
    /** Warm grey for slowed time, cool gold for sped-up time: per-channel factors on the scene's brightness. */
    private static final float[] WARM_GREY = {1.07F, 1.00F, 0.88F};
    private static final float[] COOL_GOLD = {1.10F, 1.03F, 0.68F};

    private FieldLookMath() {}

    /**
     * TWOH's own fields (its time flow, the realm's included, and its still fields) and every stop that has a boundary.
     * A stop over the whole dimension is the core's own picture; another mod's flow field is that mod's.
     */
    public static boolean drawn(String sourceNamespace, boolean stop, boolean boundless) {
        return stop ? !boundless : TWOH.equals(sourceNamespace);
    }

    /** Only a moving rate other than 1x tints: a stop or a still field is drawn without one. */
    public static boolean tints(boolean stop, float rate) {
        return !stop && rate > 0F && rate != 1F;
    }

    /** The tint's channel factor: warm grey below 1x, cool gold above. */
    public static float tint(float rate, int channel) {
        return (rate < 1F ? WARM_GREY : COOL_GOLD)[channel];
    }

    /** A ring is played only for a field that began a moment ago, not one found already running. */
    public static boolean rings(long ageTicks) {
        return ageTicks >= 0 && ageTicks < RING_TICKS;
    }

    /** The start ring's spread from the centre (0) to the boundary (1), easing out; -1 once it is over. */
    public static float ring(float age) {
        if (!(age < RING_TICKS)) {
            return -1F;
        }
        float rest = 1F - Math.max(0F, age) / RING_TICKS;
        return 1F - rest * rest * rest;
    }

    /** How far the colour has drawn back from the boundary toward the centre since the field ended: 0 to 1. */
    public static float retreat(float since) {
        if (!(since > 0F)) {
            return 0F;
        }
        float t = Math.min(1F, since / RETREAT_TICKS);
        return t * t;
    }

    /** The ring's band in blocks: wide enough on a big field not to skip between frames, a block at least. */
    public static float ringWidth(float half) {
        return Math.max(1F, Math.min(24F, half * 0.05F));
    }

    /** A square field's first block on one axis, from its centre block and its inclusive radius in chunks. */
    public static double squareFirst(double centre, double radiusChunks) {
        return (Math.floor(centre / 16) - radiusChunks) * 16;
    }

    /** The block just past a square field's last one on one axis. */
    public static double squareEnd(double centre, double radiusChunks) {
        return (Math.floor(centre / 16) + radiusChunks + 1) * 16;
    }

    /** Half a square field's side in blocks, cut to FAR. */
    public static float squareHalf(double radiusChunks) {
        return (float) Math.min(FAR, 16 * radiusChunks + 8);
    }

    /** A block coordinate from the camera's chunk corner on one axis, cut to FAR. */
    public static float local(double block, int cameraChunk) {
        return (float) Math.max(-FAR, Math.min(FAR, block - cameraChunk * 16.0));
    }

    /** A chunk's column or row in the grid around the camera's chunk, or -1 outside it. */
    public static int cell(int chunk, int cameraChunk) {
        long at = (long) chunk - cameraChunk + GRID_HALF;
        return at >= 0 && at < GRID ? (int) at : -1;
    }

    /**
     * Whether anything of a field can show from a place: its colour or its running ring in the chunks in sight, a line at
     * rest only up to the reach, where it has faded out. Never false for one that shows.
     *
     * @param d the field's row as the pass reads it (TimeFieldLook.fill)
     * @param x the place in blocks from the camera's chunk corner, and z
     * @param reach the view's reach in blocks
     */
    public static boolean shows(float[] d, float x, float z, float reach) {
        boolean coloured = d[11] > 0F;
        boolean ringing = d[12] >= 0F;
        if (d[0] == AROUND) {
            return coloured || ringing;
        }
        boolean circle = d[0] == CIRCLE;
        float outX = circle ? Math.abs(x - d[4]) - d[6] : Math.max(d[4] - x, x - d[6]);
        float outZ = circle ? Math.abs(z - d[5]) - d[6] : Math.max(d[5] - z, z - d[7]);
        float out = Math.max(outX, outZ);
        float sight = reach + SIGHT_MARGIN;
        if (out > sight) {
            return false;
        }
        boolean retreating = d[13] > 0F;
        if (coloured || ringing || retreating || d[0] == CHUNKS) {
            return true;
        }
        double toLine = circle ? Math.hypot(x - d[4], z - d[5]) - d[6] : out;
        return Math.abs(toLine) <= sight;
    }

    /** Inside a square field, for the entering sound: the blocks the drawn line encloses. */
    public static boolean inSquare(double x, double z, double centreX, double centreZ, double radiusChunks) {
        return x >= squareFirst(centreX, radiusChunks) && x < squareEnd(centreX, radiusChunks)
                && z >= squareFirst(centreZ, radiusChunks) && z < squareEnd(centreZ, radiusChunks);
    }

    /** Inside the realm's round line. */
    public static boolean inCircle(double x, double z, double centreX, double centreZ, double radius) {
        double dx = x - centreX;
        double dz = z - centreZ;
        return dx * dx + dz * dz <= radius * radius;
    }

    /** The entering sound: a field he was outside of last tick and is inside now, which was already there. */
    public static boolean entered(boolean before, boolean now, boolean newField) {
        return now && !before && !newField;
    }
}
