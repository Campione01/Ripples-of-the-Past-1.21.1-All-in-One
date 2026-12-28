package rotp.addons.twoh.client.canonfx.overwrite.real;

/**
 * The body a write is drawn round, at one moment. Positions in the world, lengths in blocks.
 *
 * @param x        its feet
 * @param age      ticks since the write, with the partial tick
 * @param share    0 to 1: how much of the whole write is left, less than 1 while the body dies
 * @param strength 0 to 1: how much of the write's light is left to it by that and by the light on the hand that wrote
 */
public record WrittenBody(double x, double y, double z, float width, float height, long seed, float age, float share, float strength) {
    /** The size of a player's body, which every length of the pictures is given for. */
    private static final double PLAYER_VOLUME = 0.6 * 0.6 * 1.8;

    /** 1 for a player's body; from a chicken's to a dragon's. */
    float size() {
        return (float) Math.min(Math.max(Math.cbrt(width * width * height / PLAYER_VOLUME), 0.55), 2.8);
    }

    /** How far from the body's axis its dust and its darkness go. */
    float reach() {
        return Math.min(0.5F * width + 0.55F * size(), 0.625F * width + 0.9F);
    }

    /** How high above the feet its dust goes: 2.52 for a player, as the column of light of the pixel picture. */
    float top() {
        return Math.min(1.4F * height, height + 2.8F);
    }

    /**
     * Whether the body stands between the eye and a point of the world. The sprites' own depth test does not know the bodies
     * while Iris draws them late.
     */
    boolean hides(double[] eye, double px, double py, double pz) {
        double half = 0.42 * width;
        double[] low = {x - half, y, z - half};
        double[] high = {x + half, y + 0.97 * height, z + half};
        double[] at = {px, py, pz};
        double from = 0.0;
        double to = 1.0;
        for (int i = 0; i < 3; i++) {
            double way = at[i] - eye[i];
            if (Math.abs(way) < 1.0E-9) {
                if (eye[i] < low[i] || eye[i] > high[i]) {
                    return false;
                }
                continue;
            }
            double a = (low[i] - eye[i]) / way;
            double b = (high[i] - eye[i]) / way;
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        return from < to;
    }

    /** A number of the write's own in [0, 1), for the shaders. */
    float phase() {
        return (float) (Math.floorMod(seed * 7919L + 104729L, 9973L) / 9973.0);
    }
}
