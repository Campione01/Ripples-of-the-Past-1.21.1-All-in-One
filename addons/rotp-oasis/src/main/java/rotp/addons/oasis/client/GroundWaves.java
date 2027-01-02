package rotp.addons.oasis.client;

import java.util.List;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What waves do to soft ground at one moment.
 *
 * @param middle where a spreading wave comes from
 * @param sources what moves in it now
 * @param standing what stands in it
 * @param front how far the spreading wave has come, in blocks, below 0 when there is none
 * @param frontStrength how high it is
 * @param swell how high the slow swell of the whole is
 * @param turn how far the waves have run by now, in rings
 */
record GroundWaves(Vec3 middle, Area area, List<Source> sources, Standing standing, double front, double frontStrength, double swell, double turn) {
    /** From the middle of a block to its corner, and a cell further. */
    private static final double HALF_BLOCK_ASLANT = 0.8;
    private static final double FRONT_RING_BLOCKS = 0.8;
    private static final double FRONT_WIDTH_BLOCKS = 0.75;
    private static final double FRONT_AHEAD_BLOCKS = 0.6;
    /** Further behind it less than a hundredth of its height is left. */
    static final double FRONT_BEHIND_BLOCKS = 1.7;
    /** The swell is worked out at the corners of patches this wide, and runs evenly between them. */
    static final int SWELL_CELLS = 8;
    private static final double SWELL_RIM_BLOCKS = 1.5;
    /** Below this nothing of it shows. */
    private static final double NO_HEIGHT = 0.05;
    static final int MUD_STEPS = 3;

    GroundWaves(Vec3 middle, Area area, List<Source> sources, double front, double frontStrength, double swell, double turn) {
        this(middle, area, sources, Standing.NONE, front, frontStrength, swell, turn);
    }

    /** Where they go. */
    @FunctionalInterface
    interface Area {
        /** @return how much of a wave is left at this place, 0 to 1, or below 0 where there is none at all */
        double share(double x, double z);

        /** @return how much of the swell is left at this place, 0 to 1 */
        default double swellShare(double x, double z) {
            return Math.max(share(x, z), 0);
        }

        static Area round(Vec3 middle, double radius) {
            return new Area() {
                @Override
                public double share(double x, double z) {
                    return Mth.length(x - middle.x, z - middle.z) > radius ? -1 : 1;
                }

                @Override
                public double swellShare(double x, double z) {
                    return Mth.clamp((radius - Mth.length(x - middle.x, z - middle.z)) / SWELL_RIM_BLOCKS, 0, 1);
                }
            };
        }

        /** @param rim over how many blocks the waves die away inside its edge */
        static Area square(double minX, double minZ, double side, double rim) {
            return (x, z) -> {
                double in = Math.min(Math.min(x - minX, minX + side - x), Math.min(z - minZ, minZ + side - z));
                return in < 0 ? -1 : Math.min(in / rim, 1);
            };
        }
    }

    /**
     * What rings are like, worked out once for every distance: tens of thousands of cells ask for it each tick. As the rings run,
     * cos(a - t) = cos(a) cos(t) + sin(a) sin(t), so one table serves them at every moment.
     */
    enum Rings {
        BODY(0.62, 1.75, 0.28), WALL(0.62, 2.4, 0.28), THING(0.42, 0.52, 0.08);

        // Half a step off is at most three hundredths of a wave's height.
        private static final int STEPS_PER_BLOCK = 256;

        final double reachBlocks;
        private final double reachSquare;
        private final double bareSquare;
        /** For each step of distance cos(a) and sin(a) of a ring of height 1, as much of it as is left there. */
        private final float[] table;

        /**
         * @param ringBlocks how far apart they are
         * @param carryBlocks how far they carry
         * @param bareBlocks the middle that has none
         */
        Rings(double ringBlocks, double carryBlocks, double bareBlocks) {
            reachBlocks = carryBlocks * 2;
            reachSquare = reachBlocks * reachBlocks;
            bareSquare = bareBlocks * bareBlocks;
            int steps = (int) Math.ceil(reachBlocks * STEPS_PER_BLOCK) + 1;
            table = new float[steps * 2];
            for (int i = 0; i < steps; i++) {
                double away = (double) i / STEPS_PER_BLOCK, angle = 2 * Math.PI * away / ringBlocks;
                double left = Math.exp(-Mth.square(away / carryBlocks));
                table[i * 2] = (float) (Math.cos(angle) * left);
                table[i * 2 + 1] = (float) (Math.sin(angle) * left);
            }
        }

        /** Where in the table this distance stands, or -1 if there are no rings. */
        int at(double square) {
            return square <= bareSquare || square >= reachSquare ? -1 : (int) (Math.sqrt(square) * STEPS_PER_BLOCK + 0.5) * 2;
        }
    }

    /**
     * Where rings come from.
     *
     * @param mudBlocks how far round it the ground is churned to mud
     * @param mud how much of that, 0 to 1
     */
    record Source(double x, double z, double strength, Rings rings, double mudBlocks, double mud) {
        static Source body(double x, double z) {
            return new Source(x, z, 1.65, Rings.BODY, 0, 0);
        }

        /** The corner of something large that goes down. */
        static Source wall(double x, double z) {
            return new Source(x, z, 1.5, Rings.WALL, 0, 0);
        }

        /** @param share how much it still stirs, 0 to 1 */
        static Source thing(double x, double z, double share) {
            return new Source(x, z, 2.1 * share, Rings.THING, 0.66, 0.85 * share);
        }

        boolean reaches(double fromX, double fromZ, double toX, double toZ) {
            double most = Math.max(rings.reachBlocks, mudBlocks);
            return x > fromX - most && x < toX + most && z > fromZ - most && z < toZ + most;
        }

        /** The square of the distance to a place. */
        double square(double atX, double atZ) {
            return Mth.square(atX - x) + Mth.square(atZ - z);
        }

        double mud(double square) {
            double most = mudBlocks * mudBlocks;
            return square >= most ? 0 : mud * Math.min(1.25 * (1 - square / most), 1);
        }
    }

    /**
     * Sources that stay where they are. Only the moment changes in what they do to a cell, so their rings are added up once for each
     * block, when it is first asked for, and dozens of trunks cost no more than none.
     */
    static final class Standing {
        static final Standing NONE = new Standing(List.of());

        /** For each cell the sums of cos(a) and of sin(a), see {@link Rings}. */
        private record Sums(float[][] cos, float[][] sin) {
            /** Of a block none of them reaches. */
            static final Sums NONE = new Sums(new float[0][], new float[0][]);
        }

        private final List<Source> sources;
        private final Long2ObjectMap<Sums> blocks = new Long2ObjectOpenHashMap<>();

        Standing(List<Source> sources) {
            this.sources = sources;
        }

        /** This one if these are its sources, or else a new one. */
        Standing with(List<Source> now) {
            return sources.equals(now) ? this : new Standing(now);
        }

        private Sums in(BlockPos pos, double[] x, double[] z) {
            if (sources.isEmpty()) {
                return Sums.NONE;
            }
            Sums sums = blocks.get(pos.asLong());
            if (sums == null || sums != Sums.NONE && sums.cos.length != x.length) {
                Source[] near = near(sources, pos);
                sums = near.length == 0 ? Sums.NONE : new Sums(new float[x.length][z.length], new float[x.length][z.length]);
                for (Source source : near) {
                    for (int i = 0; i < x.length; i++) {
                        for (int j = 0; j < z.length; j++) {
                            int at = source.rings.at(source.square(x[i], z[j]));
                            if (at >= 0) {
                                sums.cos[i][j] += (float) (source.strength * source.rings.table[at]);
                                sums.sin[i][j] += (float) (source.strength * source.rings.table[at + 1]);
                            }
                        }
                    }
                }
                blocks.put(pos.asLong(), sums);
            }
            return sums;
        }
    }

    private static Source[] near(List<Source> sources, BlockPos pos) {
        return sources.stream().filter(source -> source.reaches(pos.getX(), pos.getZ(), pos.getX() + 1, pos.getZ() + 1)).toArray(Source[]::new);
    }

    /**
     * The waves in one block.
     *
     * @param rings what is in it but the swell, or null if that is all
     * @param swell null if it lies still
     */
    record Relief(@Nullable Cells rings, @Nullable Swell swell) {}

    /**
     * @param height at the middle of each cell, with one more on each side for the slopes; NaN where there are no waves
     * @param mud of each cell, 0 to {@link #MUD_STEPS}
     */
    record Cells(double[][] height, int[][] mud) {}

    /**
     * The swell in one block, at the corners of its patches.
     *
     * @param patches how many of them to a side of the block
     * @param height of the ground, or below 0 how deep it is
     * @param strength how high it could be there
     */
    record Swell(int patches, float[][] height, float[][] strength) {
        /** @param x how far into the block, 0 to 1 */
        float height(float x, float z) {
            return at(height, x, z);
        }

        float strength(float x, float z) {
            return at(strength, x, z);
        }

        private float at(float[][] of, float x, float z) {
            int i = Math.min((int) (x * patches), patches - 1), j = Math.min((int) (z * patches), patches - 1);
            float dx = x * patches - i, dz = z * patches - j;
            return Mth.lerp(dz, Mth.lerp(dx, of[i][j], of[i + 1][j]), Mth.lerp(dx, of[i][j + 1], of[i + 1][j + 1]));
        }
    }

    /** One of the long waves the swell is made of: sin(x * byX + z * byZ + from + turn * turns). */
    private record Roll(double byX, double byZ, double from, double turns, double height) {
        double at(double x, double z, double turn) {
            return height * Math.sin(byX * x + byZ * z + from + turns * turn);
        }
    }

    // Straight waves make humps in rows, however many they are. So the ground they run over is bent, and they are strong here and weak
    // there; of some thousand sets of numbers these repeat least within 20 blocks.
    private static final Roll[] ROLLS = { new Roll(1.76, 1.16, 3.3, 1.5, 0.32), new Roll(-1.38, 1.03, 0.6, -1.2, 0.32),
            new Roll(0.54, 1.46, 5.6, 0.9, 0.28), new Roll(-1.01, 0.29, 6, -0.7, 0.24) };
    private static final Roll BENT_IN_X = new Roll(0.18, 0.34, 0, 0.13, 1.2), BENT_IN_Z = new Roll(0.4, -0.18, 3.3, -0.11, 1.2);
    private static final Roll STRONG = new Roll(0.59, -0.06, 3.9, 0.17, 0.3);

    private double swell(double x, double z) {
        double bentX = x + BENT_IN_X.at(x, z, turn), bentZ = z + BENT_IN_Z.at(x, z, turn), height = 0;
        for (Roll roll : ROLLS) {
            height += roll.at(bentX, bentZ, turn);
        }
        return height * (1 - STRONG.height + STRONG.at(bentX, bentZ, turn));
    }

    /** @return null if nothing of it is left there */
    @Nullable
    private Swell swellIn(BlockPos pos, int patches) {
        Swell all = new Swell(patches, new float[patches + 1][patches + 1], new float[patches + 1][patches + 1]);
        boolean any = false;
        for (int i = 0; i <= patches; i++) {
            for (int j = 0; j <= patches; j++) {
                double x = pos.getX() + (double) i / patches, z = pos.getZ() + (double) j / patches;
                double strength = swell * area.swellShare(x, z);
                if (front >= 0) {
                    strength *= Mth.clamp(front + FRONT_AHEAD_BLOCKS - Mth.length(x - middle.x, z - middle.z), 0, 1);
                }
                all.strength[i][j] = (float) strength;
                if (strength > 0) {
                    all.height[i][j] = (float) (strength * swell(x, z));
                    any = true;
                }
            }
        }
        return any ? all : null;
    }

    /** Whether the spreading wave, if there is one, has gone over this place. */
    boolean hasPassed(double x, double z) {
        return front < 0 || Mth.length(x - middle.x, z - middle.z) < front - FRONT_WIDTH_BLOCKS;
    }

    /**
     * @param cells how many of them to a side of the block
     * @return null if no wave touches it
     */
    @Nullable
    Relief in(BlockPos pos, int cells) {
        double fromMiddle = front < 0 ? 0 : Mth.length(pos.getX() + 0.5 - middle.x, pos.getZ() + 0.5 - middle.z);
        if (front >= 0 && fromMiddle - HALF_BLOCK_ASLANT > front + FRONT_AHEAD_BLOCKS) {
            return null;
        }
        Cells rings = ringsIn(pos, cells, front >= 0 && fromMiddle + HALF_BLOCK_ASLANT > front - FRONT_BEHIND_BLOCKS);
        Swell rolling = swell > 0 ? swellIn(pos, cells / SWELL_CELLS) : null;
        return rings == null && rolling == null ? null : new Relief(rings, rolling);
    }

    /**
     * @param frontHere whether the spreading wave runs through this block now
     * @return null if there are none
     */
    @Nullable
    private Cells ringsIn(BlockPos pos, int cells, boolean frontHere) {
        Source[] near = near(sources, pos);
        double[] x = new double[cells + 2], z = new double[cells + 2];
        for (int i = 0; i < cells + 2; i++) {
            x[i] = pos.getX() + (i - 0.5) / cells;
            z[i] = pos.getZ() + (i - 0.5) / cells;
        }
        Standing.Sums stood = standing.in(pos, x, z);
        if (near.length == 0 && stood == Standing.Sums.NONE && !frontHere) {
            return null;
        }
        double cosTurn = Math.cos(2 * Math.PI * turn), sinTurn = Math.sin(2 * Math.PI * turn);
        double[][] height = new double[cells + 2][cells + 2];
        int[][] mud = new int[cells][cells];
        boolean any = false;
        for (int i = 0; i < cells + 2; i++) {
            for (int j = 0; j < cells + 2; j++) {
                double share = area.share(x[i], z[j]);
                double away = front < 0 ? 0 : Mth.length(x[i] - middle.x, z[j] - middle.z);
                if (share < 0 || front >= 0 && away > front + FRONT_AHEAD_BLOCKS) {
                    height[i][j] = Double.NaN;
                    continue;
                }
                double here = 0;
                if (stood != Standing.Sums.NONE) {
                    here += stood.cos[i][j] * cosTurn + stood.sin[i][j] * sinTurn;
                }
                double wet = 0;
                for (Source source : near) {
                    double square = source.square(x[i], z[j]);
                    int at = source.rings.at(square);
                    if (at >= 0) {
                        here += source.strength * (source.rings.table[at] * cosTurn + source.rings.table[at + 1] * sinTurn);
                    }
                    wet = Math.max(wet, source.mud(square));
                }
                if (front >= 0 && away > front - FRONT_BEHIND_BLOCKS) {
                    here += frontStrength * Math.cos(2 * Math.PI * (away - front) / FRONT_RING_BLOCKS)
                            * Math.exp(-Mth.square((away - front) / FRONT_WIDTH_BLOCKS));
                }
                height[i][j] = here * share;
                any |= Math.abs(height[i][j]) > NO_HEIGHT;
                if (i > 0 && j > 0 && i <= cells && j <= cells) {
                    mud[i - 1][j - 1] = (int) Math.round(wet * share * MUD_STEPS);
                    any |= mud[i - 1][j - 1] > 0;
                }
            }
        }
        return any ? new Cells(height, mud) : null;
    }
}
