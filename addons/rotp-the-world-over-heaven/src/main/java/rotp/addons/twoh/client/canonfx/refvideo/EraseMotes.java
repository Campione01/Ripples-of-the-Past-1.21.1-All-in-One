package rotp.addons.twoh.client.canonfx.refvideo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.CanonRandom;
import rotp.addons.twoh.client.canonfx.FxDraw;

/**
 * What hangs in the air after an erased body: six faint violet motes where it stood, from tick 9, when it is gone, to tick 27
 * (the owner's side, 2026-12-31: they stay as they were, in both looks). Bodies erased within {@link #MERGE_TICKS} and
 * {@link #MERGE_BLOCKS} of each other leave one set together. Times are FxClock ticks since the erase began. Here the list, the
 * numbers and the classic picture; the realistic one is RealEraseMotes'. The numbers need no client.
 */
public final class EraseMotes {
    public static final double FROM_TICKS = 9.0;
    public static final double TO_TICKS = 27.0;
    public static final int COLOUR = 0xB9A2FF;
    public static final int CORE = 0xE6DCFF;
    static final int MERGE_TICKS = 3;
    static final double MERGE_BLOCKS = 3.0;
    private static final int COUNT = 6;
    private static final double RISE_BLOCKS_PER_TICK = 0.02;
    private static final int CAP = 16;

    /** Of the bodies erased together. */
    public static final class Set {
        private final int firstBody;
        private final long start;
        private AABB box;

        private Set(int firstBody, long start, AABB box) {
            this.firstBody = firstBody;
            this.start = start;
            this.box = box;
        }

        /** The middle of the ground they stood on. */
        public Vec3 feet() {
            return new Vec3((box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2);
        }

        public double height() {
            return box.getYsize();
        }

        public long start() {
            return start;
        }

        /** The same on every client. */
        public long seed() {
            return firstBody;
        }
    }

    /** Their strength at a tick, 0 to 1, and each one's place from the feet and size: {dx, dy, dz, size}. */
    public record Glow(double strength, double[][] motes) {}

    /** One classic draw: texels on a plane turned to the camera at a point. */
    record Draw(Vec3 at, Long2IntLinkedOpenHashMap texels) {}

    private static final List<Set> SETS = new ArrayList<>();

    private EraseMotes() {}

    /** A body has begun to go at {@code start}. {@code box}: where it stood, in the world. */
    public static void leave(int entityId, AABB box, long start) {
        Vec3 at = box.getCenter();
        for (Set set : SETS) {
            long later = start - set.start;
            if (later >= 0 && later <= MERGE_TICKS && set.box.getCenter().distanceTo(at) <= MERGE_BLOCKS) {
                set.box = set.box.minmax(box);
                return;
            }
        }
        if (SETS.size() >= CAP) {
            SETS.removeFirst();
        }
        SETS.add(new Set(entityId, start, box));
    }

    /** {@code now}: FxClock ticks. */
    public static void tick(long now) {
        SETS.removeIf(set -> now - set.start > TO_TICKS || now < set.start);
    }

    public static void clear() {
        SETS.clear();
    }

    public static List<Set> sets() {
        return Collections.unmodifiableList(SETS);
    }

    public static Glow glow(long seed, double t) {
        if (t < FROM_TICKS || t >= TO_TICKS) {
            return new Glow(0.0, new double[0][]);
        }
        double u = (t - FROM_TICKS) / (TO_TICKS - FROM_TICKS);
        double strength = Math.pow(1.0 - u, 1.5) * Math.min(1.0, (t - FROM_TICKS) / 2.0);
        double[][] motes = new double[COUNT][];
        for (int k = 0; k < COUNT; k++) {
            CanonRandom r = RefSeeds.random(seed, 8, k);
            double a = r.f() * 2 * Math.PI;
            double d = 0.15 + 0.35 * r.f();
            double dy = 0.2 + 0.6 * r.f();
            double rise = RISE_BLOCKS_PER_TICK * (t - FROM_TICKS) * (0.6 + 0.8 * r.f());
            double size = 0.5 + 0.5 * r.f();
            motes[k] = new double[] {Math.cos(a) * d, dy + rise, Math.sin(a) * d, size};
        }
        return new Glow(strength, motes);
    }

    static List<Draw> draws(Vec3 feet, long seed, double t) {
        List<Draw> out = new ArrayList<>();
        Glow glow = glow(seed, t);
        double density = glow.strength() * 1.2;
        for (double[] mote : glow.motes()) {
            Long2IntLinkedOpenHashMap cells = new Long2IntLinkedOpenHashMap();
            int shift = (int) (mote[0] * 50);
            if (RefSeeds.kept(shift, 0, density)) {
                cells.put(Texels.pack(0, 0), CORE);
            }
            if (mote[3] > 0.75) {
                int[][] arms = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] arm : arms) {
                    if (RefSeeds.kept(arm[0] + shift, arm[1], density)) {
                        cells.put(Texels.pack(arm[0], arm[1]), COLOUR);
                    }
                }
            }
            out.add(new Draw(feet.add(mote[0], mote[1], mote[2]), cells));
        }
        return out;
    }

    /** AFTER_PARTICLES, the classic picture. {@code now}: with the partial tick. */
    @OnlyIn(Dist.CLIENT)
    public static void render(FxDraw.Ctx ctx, float now) {
        for (Set set : SETS) {
            for (Draw draw : draws(set.feet(), set.seed(), now - set.start)) {
                TexelPlane.draw(ctx.opaque(), ctx, draw.at(), draw.texels());
            }
        }
    }
}
