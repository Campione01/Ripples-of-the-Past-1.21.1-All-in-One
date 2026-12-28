package rotp.addons.mandom.client.rewind;

import rotp.addons.mandom.network.RewindTracePayload;
import rotp.addons.mandom.presentation.RewindPath;

/**
 * One rewind's afterimages and ground pulse, in a preallocated slot: the trace, and the ground height of every
 * block column the pulse can reach (NaN where there is none), measured once when the slot is claimed.
 */
final class RewindEcho {
    static final int RADIUS = 10;
    static final int GRID = 2 * RADIUS + 1;

    final float[] path = new float[RewindTracePayload.MAX_POINTS * RewindPath.FLOATS_PER_POINT];
    final float[] heights = new float[GRID * GRID];
    boolean used;
    boolean local;
    boolean shaderPack;
    int points;
    int entityId;
    int route;
    int span;
    double landingX;
    double landingY;
    double landingZ;
    int baseX;
    int baseZ;
    /** Client time it started playing; NaN while the user's own view still retraces. */
    double start = Double.NaN;
    long claimed;

    void fill(RewindTracePayload payload, boolean self, long serial) {
        used = true;
        local = self;
        points = payload.points();
        System.arraycopy(payload.path(), 0, path, 0, points * RewindPath.FLOATS_PER_POINT);
        entityId = payload.entityId();
        route = payload.route();
        span = payload.spanTicks();
        landingX = payload.landingX();
        landingY = payload.landingY();
        landingZ = payload.landingZ();
        baseX = (int) Math.floor(landingX);
        baseZ = (int) Math.floor(landingZ);
        start = Double.NaN;
        claimed = serial;
    }

    boolean playing() {
        return used && !Double.isNaN(start);
    }

    void free() {
        used = false;
        local = false;
        start = Double.NaN;
    }
}
