package rotp.addons.twoh.client.blackhole;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

/**
 * The terrain debris a black hole tears loose, as the server streams it (black_hole_debris v1,
 * twoh\blackhole\FRONT-CONTRACT.md): per hole of the client's dimension one view of its pieces, kept by generation and
 * sequence. A newer generation replaces the old view, an older one is ignored; an ended generation never comes back,
 * even when its End arrived before its Snapshot. Within a generation only a sequence above the watermark applies (gaps
 * allowed, a resend never replays a birth). A Snapshot replaces the whole list at once; a Delta applies only after a
 * Snapshot (no guessing a centre), births add new ids, corrections and removals touch existing ids only; a Detach
 * clears the view and keeps the watermark. The server alone decides collisions, captures and ends: between samples a
 * piece moves on by its velocity, for no longer than its remaining life, and not at all while it or the hole is frozen.
 * Pure: the block state is carried as it came, positions as plain doubles relative to the hole's centre.
 */
public final class BlackHoleDebrisView {
    /** Piece detail by the camera's distance to the hole's centre (contract: LOD table). */
    public static final double FULL = 24.0;
    public static final double SAMPLED = 48.0;
    public static final double POINTS = 64.0;
    public static final int SAMPLED_MAX = 8;
    public static final int CAMERA_MAX = 48;

    public enum Kind { SNAPSHOT, DELTA, END, DETACH }

    public enum Detail { SOLID, POINT }

    /** A piece's sample: offset from the centre (blocks) and velocity (blocks per effective tick). */
    public record Sample(double x, double y, double z, double vx, double vy, double vz, boolean frozen) {}

    public record Birth(int id, Object state, Sample sample, float size, int rotationSeed, int lifetime,
            int remaining) {}

    public record Fix(int id, Sample sample, int remaining) {}

    /** One piece as the view keeps it; {@code at} is the client tick its sample was applied. */
    public static final class Piece {
        public final int id;
        public final Object state;
        public final float size;
        public final int rotationSeed;
        public final int lifetime;
        Sample sample;
        int remaining;
        long at;

        Piece(Birth b, long now) {
            id = b.id();
            state = b.state();
            size = b.size();
            rotationSeed = b.rotationSeed();
            lifetime = b.lifetime();
            sample = b.sample();
            remaining = b.remaining();
            at = now;
        }

        public int remaining() {
            return remaining;
        }
    }

    /** What the camera draws of one piece this frame. */
    public record Shown(Piece piece, double x, double y, double z, Detail detail, double age) {}

    record Key(String dimension, int holeId) {}

    static final class Hole {
        long generation;
        long watermark = -1;
        boolean snapshot;
        boolean frozen;
        boolean ending;
        double cx;
        double cy;
        double cz;
        float yaw;
        int spin = 1;
        int hints;
        final Map<Integer, Piece> pieces = new LinkedHashMap<>();
    }

    private final Map<Key, Hole> holes = new HashMap<>();
    /** The highest ended generation per hole key: nothing of it or below comes back. */
    private final Map<Key, Long> ended = new HashMap<>();
    @Nullable
    private String dimension;

    /** The client's dimension: another one clears every view and every watermark. */
    public void dimension(String now) {
        if (!now.equals(dimension)) {
            clear();
            dimension = now;
        }
    }

    public void clear() {
        holes.clear();
        ended.clear();
        dimension = null;
    }

    /** The hole entity left tracking: its pieces go, a later snapshot may pair again. */
    public void untracked(int holeId) {
        if (dimension != null) {
            Hole h = holes.get(new Key(dimension, holeId));
            if (h != null) {
                h.pieces.clear();
                h.snapshot = false;
            }
        }
    }

    /**
     * One decoded packet. {@code centre} is the snapshot's hole view (x, y, z, yaw, spin), null for the other kinds.
     * Returns whether it applied.
     */
    public boolean accept(String dim, int holeId, long generation, long sequence, boolean frozen, boolean ending,
            Kind kind, @Nullable double[] centre, List<Birth> births, List<Fix> fixes, List<Integer> removals,
            int hints, long now) {
        if (dimension == null) {
            dimension = dim;
        }
        if (!dim.equals(dimension)) {
            return false;
        }
        Key key = new Key(dim, holeId);
        Long gone = ended.get(key);
        if (gone != null && generation <= gone) {
            return false;
        }
        Hole h = holes.get(key);
        if (h != null && generation < h.generation) {
            return false;
        }
        if (h == null || generation > h.generation) {
            h = new Hole();
            h.generation = generation;
            holes.put(key, h);
        }
        if (sequence <= h.watermark) {
            return false;
        }
        h.watermark = sequence;
        if (frozen != h.frozen) {
            // the pieces stop (or go on) where they are, not at their last sample
            rebase(h, now);
        }
        h.frozen = frozen;
        h.ending = ending;
        switch (kind) {
            case SNAPSHOT -> {
                h.pieces.clear();
                if (centre != null) {
                    h.cx = centre[0];
                    h.cy = centre[1];
                    h.cz = centre[2];
                    h.yaw = (float) centre[3];
                    h.spin = (int) centre[4];
                }
                for (Birth b : births) {
                    h.pieces.put(b.id(), new Piece(b, now));
                }
                h.snapshot = true;
            }
            case DELTA -> {
                if (!h.snapshot) {
                    return true;
                }
                for (Birth b : births) {
                    h.pieces.putIfAbsent(b.id(), new Piece(b, now));
                }
                for (Fix f : fixes) {
                    Piece p = h.pieces.get(f.id());
                    if (p != null) {
                        p.sample = f.sample();
                        p.remaining = f.remaining();
                        p.at = now;
                    }
                }
                for (Integer id : removals) {
                    h.pieces.remove(id);
                }
                h.hints = hints;
            }
            case END -> {
                ended.merge(key, generation, Math::max);
                holes.remove(key);
            }
            case DETACH -> {
                h.pieces.clear();
                h.snapshot = false;
            }
        }
        return true;
    }

    /** Each piece's sample moved to where it is now, its remaining life shortened by the ticks it moved. */
    private static void rebase(Hole h, long now) {
        for (Piece p : h.pieces.values()) {
            double t = h.frozen || p.sample.frozen() ? 0.0 : Math.min(Math.max(0, now - p.at), p.remaining);
            Sample s = p.sample;
            p.sample = new Sample(s.x() + s.vx() * t, s.y() + s.vy() * t, s.z() + s.vz() * t, s.vx(), s.vy(), s.vz(),
                    s.frozen());
            p.remaining = Math.max(1, p.remaining - (int) t);
            p.at = now;
        }
    }

    /** The view's pieces of a hole, in arrival order (for the checks and the hint glow). */
    public List<Piece> pieces(String dim, int holeId) {
        Hole h = holes.get(new Key(dim, holeId));
        return h == null ? List.of() : List.copyOf(h.pieces.values());
    }

    public boolean any() {
        for (Hole h : holes.values()) {
            if (!h.pieces.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where a piece is at client time {@code now + partial}: its sample moved on by its velocity for the ticks since,
     * never past its remaining life, not at all while it or the hole is frozen. World position = centre + offset.
     */
    static double[] position(Hole h, Piece p, long now, float partial) {
        double t = Math.max(0.0, now - p.at + partial);
        if (h.frozen || p.sample.frozen()) {
            t = 0.0;
        }
        t = Math.min(t, p.remaining);
        Sample s = p.sample;
        return new double[] {h.cx + s.x() + s.vx() * t, h.cy + s.y() + s.vy() * t, h.cz + s.z() + s.vz() * t};
    }

    /** A stable order within a generation for the sampled tier: the same pieces stay chosen from frame to frame. */
    static long rank(long generation, int id) {
        long z = generation * 0x9E3779B97F4A7C15L + id;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /**
     * What one camera at (x, y, z) draws this frame: by distance to each hole's centre, every piece solid within 24
     * blocks, a stable 8 per hole to 48, points to 64, nothing beyond; nearest holes first, at most 48 solid pieces in
     * all. A piece past its remaining life by a second without the server's removal is no longer drawn.
     */
    public List<Shown> visible(double x, double y, double z, long now, float partial) {
        List<Hole> order = new ArrayList<>();
        for (Hole h : holes.values()) {
            if (!h.pieces.isEmpty()) {
                order.add(h);
            }
        }
        order.sort(Comparator.comparingDouble(h -> dist2(h, x, y, z)));
        List<Shown> out = new ArrayList<>();
        int solid = 0;
        for (Hole h : order) {
            double d = Math.sqrt(dist2(h, x, y, z));
            if (d > POINTS) {
                continue;
            }
            List<Piece> pieces = new ArrayList<>(h.pieces.values());
            Detail detail = d <= SAMPLED ? Detail.SOLID : Detail.POINT;
            if (d > FULL && d <= SAMPLED) {
                long g = h.generation;
                pieces.sort(Comparator.comparingLong(p -> rank(g, p.id)));
                pieces = pieces.subList(0, Math.min(SAMPLED_MAX, pieces.size()));
            }
            for (Piece p : pieces) {
                double age = Math.max(0.0, now - p.at + partial);
                if (!h.frozen && !p.sample.frozen() && age > p.remaining + 20) {
                    continue;
                }
                if (detail == Detail.SOLID) {
                    if (solid >= CAMERA_MAX) {
                        continue;
                    }
                    solid++;
                }
                double[] at = position(h, p, now, partial);
                out.add(new Shown(p, at[0], at[1], at[2], detail, age));
            }
        }
        return out;
    }

    private static double dist2(Hole h, double x, double y, double z) {
        double dx = h.cx - x;
        double dy = h.cy - y;
        double dz = h.cz - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Whether any hole of this view takes terrain as debris: the old swallow ring's block fragment then stays out. */
    public boolean streaming() {
        return !holes.isEmpty() || !ended.isEmpty();
    }
}
