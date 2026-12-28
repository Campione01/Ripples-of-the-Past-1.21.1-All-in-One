package rotp.addons.novemberrain.client;

/**
 * How a client tells that the rain curtain turned a shot aside. RainCurtain.deflect runs on the server only and sends
 * the shot outward from the Stand and down at {@link #DOWN} of its speed; the client gets the new motion at once.
 * Flight alone never does that: drag and gravity cannot turn a shot that was coming in, or falling straight, so that it
 * leaves the Stand on the curtain's slope.
 */
final class CurtainDeflection {
    /** RainCurtain.DOWN. */
    static final double DOWN = 0.85D;
    /** How far a tick of drag and gravity moves that slope, for a fast shot or a slow one. */
    static final double SLOPE_SLACK = 0.1D;
    static final double MIN_SPEED_SQR = 1.0E-4D;
    /** A shot that was already leaving the Stand at more than this share of its speed across was not turned. */
    static final double LEAVING = 0.2D;
    /** Below this cosine between the two motions the shot has turned, more than one tick of gravity can. */
    static final double TURNED = 0.95D;

    private CurtainDeflection() {}

    /**
     * The shot moved by {@code before} a tick ago and by {@code now} at this one, at {@code offsetX, offsetZ} across
     * from the Stand.
     */
    static boolean redirected(double beforeX, double beforeY, double beforeZ, double nowX, double nowY, double nowZ,
            double offsetX, double offsetZ) {
        double nowSqr = nowX * nowX + nowY * nowY + nowZ * nowZ;
        double beforeSqr = beforeX * beforeX + beforeY * beforeY + beforeZ * beforeZ;
        double offset = Math.sqrt(offsetX * offsetX + offsetZ * offsetZ);
        if (nowSqr < MIN_SPEED_SQR || beforeSqr < MIN_SPEED_SQR || offset < 1.0E-3D) {
            return false;
        }
        double now = Math.sqrt(nowSqr);
        double before = Math.sqrt(beforeSqr);
        double slope = -nowY / now;
        if (Math.abs(slope - DOWN) > SLOPE_SLACK) {
            return false;
        }
        if (offsetX * nowX + offsetZ * nowZ <= 0.0D) {
            return false;
        }
        double across = Math.sqrt(beforeX * beforeX + beforeZ * beforeZ);
        if (offsetX * beforeX + offsetZ * beforeZ > LEAVING * offset * across) {
            return false;
        }
        return (beforeX * nowX + beforeY * nowY + beforeZ * nowZ) / (before * now) < TURNED;
    }
}
