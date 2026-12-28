package rotp.addons.twoh.client.overwrite.inplace;

/**
 * A point that follows another one calmly: it rests while the other stays within {@link #DEAD_ZONE} of it, and once the
 * other has left, catches up smoothly, by the time that has passed and not by the number of frames.
 */
final class SteadyPoint {
    /** In GUI pixels. */
    static final double DEAD_ZONE = 2;
    static final double TIME_CONSTANT_MS = 60;
    /** Near enough to come to rest, in GUI pixels. */
    private static final double ARRIVED = 0.1;

    private double x;
    private double y;
    private boolean placed;
    private boolean moving;

    void put(double newX, double newY) {
        x = newX;
        y = newY;
        placed = true;
        moving = false;
    }

    /** Forgets where it was: the next {@link #follow} starts at its goal. */
    void lift() {
        placed = false;
    }

    void follow(double goalX, double goalY, double passedMs) {
        if (!placed) {
            put(goalX, goalY);
            return;
        }
        double off = Math.hypot(goalX - x, goalY - y);
        if (!moving && off <= DEAD_ZONE) {
            return;
        }
        double share = 1 - Math.exp(-Math.max(0, passedMs) / TIME_CONSTANT_MS);
        x += (goalX - x) * share;
        y += (goalY - y) * share;
        moving = off * (1 - share) > ARRIVED;
        if (!moving) {
            x = goalX;
            y = goalY;
        }
    }

    double x() {
        return x;
    }

    double y() {
        return y;
    }
}
