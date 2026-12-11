package rotp.addons.kingcrimson.epitaph;

/**
 * Which faces of a phantom stand in front of the eye that sees it. Vertices reach a vertex consumer relative to the
 * camera, so a quad whose centre lies within the radius is over the camera: it would fill the screen. No client
 * imports, so that a server game test can ask it.
 */
public final class PhantomNearCamera {
    public static final float NEAR_CAMERA_RADIUS = 0.9F;

    private PhantomNearCamera() {}

    /** The four vertices of a quad, x y z each, relative to the camera. */
    public static boolean blocksView(float[] quad) {
        float x = (quad[0] + quad[3] + quad[6] + quad[9]) * 0.25F;
        float y = (quad[1] + quad[4] + quad[7] + quad[10]) * 0.25F;
        float z = (quad[2] + quad[5] + quad[8] + quad[11]) * 0.25F;
        return x * x + y * y + z * z < NEAR_CAMERA_RADIUS * NEAR_CAMERA_RADIUS;
    }

    /** Where a group of vertices goes. */
    public enum Route {
        /** Not yet decided: the quad is still being given. */
        PENDING,
        /** To the look, as drawn. */
        FAR,
        /** Over the camera. */
        NEAR
    }

    /**
     * The bookkeeping of a split: vertices of a quad topology are routed four at a time by their middle; any other
     * topology, and what is left of an unfinished quad at the end, goes to the look untouched, whole.
     */
    public static final class QuadRouter {
        private final boolean quads;
        private final float[] quad = new float[12];
        private int count;

        public QuadRouter(boolean quads) {
            this.quads = quads;
        }

        /** One vertex: PENDING until a quad is whole, then where its four go. */
        public Route vertex(float x, float y, float z) {
            if (!quads) {
                return Route.FAR;
            }
            quad[count * 3] = x;
            quad[count * 3 + 1] = y;
            quad[count * 3 + 2] = z;
            if (++count < 4) {
                return Route.PENDING;
            }
            count = 0;
            return blocksView(quad) ? Route.NEAR : Route.FAR;
        }

        /** The vertices still held at the end, which go to the look as they are. */
        public int finish() {
            int left = count;
            count = 0;
            return left;
        }
    }
}
