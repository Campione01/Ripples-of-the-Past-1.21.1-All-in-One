package rotp.addons.twoh.client.canonfx.rift;

import java.util.ArrayList;
import java.util.List;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * Where the rift elements go and when they show (CANON-FX.md 3.7), pure; the same sequences as realm/tools/canon_mock.py.
 * Element positions are offsets from the place's centre; the ground height is found later.
 */
public final class RiftLayout {
    public static final int SITE_CRACKS = 14;
    public static final int SITE_SHARDS = 8;
    public static final float SITE_OPEN_TICKS = 20.0F;
    public static final float SITE_CLOSE_TICKS = 40.0F;
    public static final float ELEMENT_TICKS = 10.0F;
    /** A zone's edge: one slit for every this many blocks of it, from 2 to ZONE_SLITS_MAX. */
    public static final float ZONE_SLIT_SPACING = 14.0F;
    public static final int ZONE_SLITS_MAX = 8;
    /** The narrowest crack shapes, largest edge distance 3 texels (cracks 2, 3, 6; small 8, 10, 11): slits, not gashes. */
    static final int[] THIN = {2, 3, 6, 8, 10, 11};
    public static final float FEET_EVERY = 8.0F;
    public static final float FEET_STANDING_EVERY = 30.0F;
    public static final double FEET_MOVE = 0.3;
    public static final int FEET_MAX = 8;
    public static final float FEET_OPEN = 4.0F;
    public static final float FEET_HOLD = 20.0F;
    public static final float FEET_CLOSE = 40.0F;
    public static final float BOUNDARY_SPACING = 2.0F;
    public static final float BOUNDARY_LIFE = 60.0F;

    /** kind 0 a crack on the ground, 1 a floating shard, 2 a sheen blotch on the ground. */
    public record Element(int kind, int sprite, float dx, float dz, float height, float size, int rot, float yaw, float r) {}

    private RiftLayout() {}

    /** The RIFT place's 14 cracks and 8 shards, densest at the centre; {@code seed} is the session id. */
    public static List<Element> site(long seed, float radius) {
        CanonRandom rng = new CanonRandom(seed);
        List<Element> out = new ArrayList<>(SITE_CRACKS + SITE_SHARDS);
        for (int i = 0; i < SITE_CRACKS; i++) {
            float r = radius * sq(rng.f());
            double a = rng.f() * 2 * Math.PI;
            boolean small = rng.f() < 0.3F;
            int sprite = small ? RiftAtlas.SMALL + (int) (rng.f() * 4) : RiftAtlas.CRACKS + (int) (rng.f() * 8);
            float length = small ? 2.0F : 2.5F + 1.5F * rng.f();
            int rot = (int) (rng.f() * 4);
            out.add(new Element(0, sprite, (float) Math.cos(a) * r, (float) Math.sin(a) * r, 0.0F, length, rot, 0.0F, r));
        }
        for (int i = 0; i < SITE_SHARDS; i++) {
            float r = Math.max(2.0F, radius * (float) Math.pow(rng.f(), 2.2));
            double a = rng.f() * 2 * Math.PI;
            float h = 1.0F + 5.0F * rng.f();
            float size = 0.5F + 0.7F * rng.f();
            int sprite = RiftAtlas.SHARDS + (int) (rng.f() * 6);
            float yaw = rng.f() * (float) Math.PI;
            out.add(new Element(1, sprite, (float) Math.cos(a) * r, (float) Math.sin(a) * r, h, size, 0, yaw, r));
        }
        return out;
    }

    /** How open a site element at radius r is, {@code sinceOpen} ticks after RIFT: outward over a second, 10 ticks each. */
    public static float siteOpening(float r, float radius, float sinceOpen) {
        float start = SITE_OPEN_TICKS * Math.min(1.0F, r / Math.max(radius, 1.0F)) * 0.5F;
        return clamp01((sinceOpen - start) / ELEMENT_TICKS);
    }

    /** How open it still is {@code sinceEnd} ticks after RIFT_END: the outer ones close first, all shut by 40 ticks. */
    public static float siteClosing(float r, float radius, float sinceEnd) {
        float start = (SITE_CLOSE_TICKS - ELEMENT_TICKS) * (1.0F - Math.min(1.0F, r / Math.max(radius, 1.0F)));
        return 1.0F - clamp01((sinceEnd - start) / ELEMENT_TICKS);
    }

    /** How many slits a zone of this radius keeps along its edge. */
    public static int zoneSlits(float zoneRadius) {
        int n = Math.round(2.0F * (float) Math.PI * Math.max(0.0F, zoneRadius) / ZONE_SLIT_SPACING);
        return Math.max(2, Math.min(ZONE_SLITS_MAX, n));
    }

    /**
     * Slit {@code slot} of a zone at {@code t} (CANON-FX.md 3.7, the zone edge): the realm breaking in along the rule's
     * border. Each slot owns an arc of the edge and keeps its own period of 90 to 150 ticks: open over 10, held, shut over
     * 10, then closed for the last third or so, a new place on its arc each cycle. A thin crack just inside the edge, its
     * length along the edge (the quarter turn nearest the tangent). {@code open[0]} is how open it is now.
     */
    public static Element zoneSlit(long zoneId, int slot, float zoneRadius, float t, float[] open, long[] cycleOut) {
        int n = zoneSlits(zoneRadius);
        CanonRandom period = new CanonRandom(zoneId * 1315423911L + slot * 2654435761L);
        float p = 90.0F + 60.0F * period.f();
        float shown = p * (0.55F + 0.15F * period.f());
        float offset = period.f() * p;
        long cycle = (long) Math.floor((t + offset) / p);
        float phase = (t + offset) - cycle * p;
        open[0] = phase >= shown ? 0.0F : clamp01(Math.min(phase, shown - phase) / ELEMENT_TICKS);
        cycleOut[0] = cycle;
        CanonRandom rng = new CanonRandom(zoneId * 31 + slot * 1000003L + cycle * 7919L);
        double a = 2.0 * Math.PI * (slot + 0.15 + 0.7 * rng.f()) / n;
        float r = Math.max(0.5F, zoneRadius - 0.3F - 0.9F * rng.f());
        int sprite = THIN[(int) (rng.f() * THIN.length) % THIN.length];
        float length = sprite >= RiftAtlas.SMALL ? 1.5F + 0.5F * rng.f() : 2.0F + rng.f();
        // the crack's length lies along x at rot 0 and 2, along z at 1 and 3: the one closer to the tangent (-sin, cos)
        int along = Math.abs(Math.sin(a)) >= Math.abs(Math.cos(a)) ? 0 : 1;
        int rot = along + (rng.f() < 0.5F ? 0 : 2);
        return new Element(0, sprite, (float) Math.cos(a) * r, (float) Math.sin(a) * r, 0.0F, length, rot, (float) a, r);
    }

    /** A crack at the feet: open over 4 ticks, hold 20, close over 40; gone 3 seconds after it was left. */
    public static float feetOpening(float age) {
        if (age < 0.0F) {
            return 0.0F;
        }
        if (age < FEET_OPEN + FEET_HOLD) {
            return Math.min(1.0F, age / FEET_OPEN);
        }
        return Math.max(0.0F, 1.0F - (age - FEET_OPEN - FEET_HOLD) / FEET_CLOSE);
    }

    public static float feetLife() {
        return FEET_OPEN + FEET_HOLD + FEET_CLOSE;
    }

    /** Whether a new crack is due: every 8 ticks while he has moved 0.3 since the last, every 30 standing. */
    public static boolean feetDue(float sinceLast, double movedSinceLast) {
        return sinceLast >= FEET_STANDING_EVERY || (sinceLast >= FEET_EVERY && movedSinceLast >= FEET_MOVE);
    }

    /** Boundary motes of a zone: one per 2 blocks of its edge. */
    public static int boundaryCount(float radius) {
        return Math.max(4, (int) (2 * Math.PI * radius / BOUNDARY_SPACING));
    }

    private static float sq(float v) {
        return v * v;
    }

    static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }
}
