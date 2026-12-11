package rotp.addons.madeinheaven.client.cinematic;

import java.util.ArrayList;
import java.util.List;

/**
 * The ground around a point cut into plates for the universe's end and its formation: a disc under the feet, then rings
 * that widen with distance, each cut into sectors that grow with it, every ring turned by its own angle so that no seam
 * runs straight out. Pure, deterministic from its seed.
 */
public final class PolarPartition {
    /** The disc under the feet. */
    public static final double INNER_RADIUS = 6.0D;
    private static final int INNER_CORNERS = 8;
    private static final double RING_WIDTH = 5.0D;
    private static final double RING_WIDTH_PER_BLOCK = 0.09D;
    private static final double SECTOR = 7.0D;
    private static final double SECTOR_PER_BLOCK = 0.14D;
    private static final int LEAST_SECTORS = 6;

    private final int range;
    private final double[] ringEdges;
    private final int[] ringFirst;
    private final int[] ringSectors;
    private final double[] ringTurn;
    private final int plates;

    public PolarPartition(int range, long seed) {
        this.range = Math.max(8, range);
        List<Double> edges = new ArrayList<>();
        edges.add(0.0D);
        edges.add(INNER_RADIUS);
        double r = INNER_RADIUS;
        while (r < this.range) {
            r = Math.min(this.range, r + RING_WIDTH + RING_WIDTH_PER_BLOCK * r);
            edges.add(r);
        }
        ringEdges = edges.stream().mapToDouble(Double::doubleValue).toArray();
        int rings = ringEdges.length - 1;
        ringFirst = new int[rings];
        ringSectors = new int[rings];
        ringTurn = new double[rings];
        int next = 0;
        for (int ring = 0; ring < rings; ring++) {
            ringFirst[ring] = next;
            if (ring == 0) {
                ringSectors[ring] = 1;
            } else {
                double middle = (ringEdges[ring] + ringEdges[ring + 1]) * 0.5D;
                ringSectors[ring] = Math.max(LEAST_SECTORS,
                        (int) Math.round(2.0D * Math.PI * middle / (SECTOR + SECTOR_PER_BLOCK * middle)));
                ringTurn[ring] = unit(seed, ring, 0) * 2.0D * Math.PI / ringSectors[ring];
            }
            next += ringSectors[ring];
        }
        plates = next;
    }

    public int range() {
        return range;
    }

    public int plateCount() {
        return plates;
    }

    public int ringCount() {
        return ringSectors.length;
    }

    public int ringOf(int plate) {
        int low = 0;
        int high = ringFirst.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (ringFirst[middle] <= plate) {
                low = middle;
            }
            else {
                high = middle - 1;
            }
        }
        return low;
    }

    /** The plate at a place relative to the origin's column centre, or -1 beyond the range. */
    public int plateAt(double dx, double dz) {
        double r = Math.sqrt(dx * dx + dz * dz);
        if (r >= range) {
            return -1;
        }
        int low = 0;
        int high = ringSectors.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (ringEdges[middle] <= r) {
                low = middle;
            }
            else {
                high = middle - 1;
            }
        }
        int ring = low;
        if (ring == 0) {
            return 0;
        }
        int sectors = ringSectors[ring];
        double angle = Math.atan2(dz, dx) - ringTurn[ring];
        int sector = (int) Math.floor(angle / (2.0D * Math.PI) * sectors);
        return ringFirst[ring] + Math.floorMod(sector, sectors);
    }

    public double innerRadius(int plate) {
        return ringEdges[ringOf(plate)];
    }

    public double outerRadius(int plate) {
        return ringEdges[ringOf(plate) + 1];
    }

    /** The middle of the plate's sector, in radians from +x towards +z. */
    public double angle(int plate) {
        int ring = ringOf(plate);
        if (ring == 0) {
            return 0.0D;
        }
        int sector = plate - ringFirst[ring];
        return ringTurn[ring] + (sector + 0.5D) * 2.0D * Math.PI / ringSectors[ring];
    }

    public double halfWidth(int plate) {
        int ring = ringOf(plate);
        return ring == 0 ? Math.PI : Math.PI / ringSectors[ring];
    }

    /** The distance of the plate's middle from the origin. */
    public double distance(int plate) {
        int ring = ringOf(plate);
        return ring == 0 ? 0.0D : (ringEdges[ring] + ringEdges[ring + 1]) * 0.5D;
    }

    /** A convex outline, counter-clockwise when x is right and z up: an octagon for the disc, the sector's chords. */
    public double[][] polygon(int plate) {
        int ring = ringOf(plate);
        if (ring == 0) {
            double[] x = new double[INNER_CORNERS];
            double[] z = new double[INNER_CORNERS];
            for (int i = 0; i < INNER_CORNERS; i++) {
                double a = 2.0D * Math.PI * i / INNER_CORNERS;
                x[i] = INNER_RADIUS * Math.cos(a);
                z[i] = INNER_RADIUS * Math.sin(a);
            }
            return new double[][] {x, z};
        }
        double inner = ringEdges[ring];
        double outer = ringEdges[ring + 1];
        double from = angle(plate) - halfWidth(plate);
        double to = angle(plate) + halfWidth(plate);
        return new double[][] {
                {inner * Math.cos(from), outer * Math.cos(from), outer * Math.cos(to), inner * Math.cos(to)},
                {inner * Math.sin(from), outer * Math.sin(from), outer * Math.sin(to), inner * Math.sin(to)}};
    }

    /** A plate's own random number in 0 to 1, one per {@code salt}. */
    public static double unit(long seed, int plate, int salt) {
        long z = seed ^ (plate * 0x9E3779B97F4A7C15L) ^ ((long) salt * 0xC2B2AE3D27D4EB4FL);
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (z >>> 11) * 0x1.0p-53;
    }
}
