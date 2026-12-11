package rotp.addons.madeinheaven.client.cinematic;

import rotp.core.client.cosmos.CosmosPlatePlan;
import rotp.core.client.cosmos.CosmosPlatePose;

/**
 * The new universe forming (DESIGN B.1 S5): the shatter's flight in reverse, slower and longer, around the arrival
 * point. Each plate appears out in the void, above and beyond its place, and flies in, slowing and turning less, to
 * settle exactly where it belongs; near plates first, the horizon last. The ground comes first (the terrain wave), then
 * what was built on it (the build wave), on the same plates. Pure maths of its own clock, which runs from the
 * formation's start (CinematicTimeline.formationTick).
 */
public final class FormationPlan implements CosmosPlatePlan {
    public enum Wave {
        TERRAIN(0.0F, 60.0F, 8.0F, 44.0F, 16.0F),
        BUILDS(110.0F, 36.0F, 8.0F, 34.0F, 8.0F);

        final float first;
        final float spread;
        final float jitter;
        final float life;
        final float lifeJitter;

        Wave(float first, float spread, float jitter, float life, float lifeJitter) {
            this.first = first;
            this.spread = spread;
            this.jitter = jitter;
            this.life = life;
            this.lifeJitter = lifeJitter;
        }
    }

    private static final float SPREAD_POWER = 1.1F;
    private static final float OUT_BLOCKS = 12.0F;
    private static final float OUT_PER_BLOCK = 0.35F;
    private static final float UP_BLOCKS = 18.0F;
    private static final float UP_PER_BLOCK = 0.12F;
    private static final float SWIRL = 0.9F;
    private static final float TUMBLE = 1.1F;
    private static final float APPEAR_SHARE = 0.25F;
    private static final float FIRST_SCALE = 0.55F;

    private final int originX;
    private final int originZ;
    private final long seed;
    private final Wave wave;
    private final PolarPartition partition;
    private final float[] start;
    private final float[] life;
    private final float[] swirl;
    private final float[] axisX;
    private final float[] axisZ;
    private final double[][] polygons;
    private final float end;

    public FormationPlan(int originX, int originZ, int range, long seed, Wave wave) {
        this.originX = originX;
        this.originZ = originZ;
        this.seed = seed;
        this.wave = wave;
        this.partition = new PolarPartition(range, seed);
        int plates = partition.plateCount();
        start = new float[plates];
        life = new float[plates];
        swirl = new float[plates];
        axisX = new float[plates];
        axisZ = new float[plates];
        polygons = new double[plates * 2][];
        float last = 0.0F;
        for (int plate = 0; plate < plates; plate++) {
            float far = (float) Math.pow(Math.min(1.0D, partition.distance(plate) / partition.range()), SPREAD_POWER);
            start[plate] = wave.first + wave.spread * far + wave.jitter * (float) PolarPartition.unit(seed, plate, 11);
            life[plate] = wave.life + wave.lifeJitter * (float) PolarPartition.unit(seed, plate, 12);
            swirl[plate] = SWIRL * (float) (PolarPartition.unit(seed, plate, 13) * 2.0D - 1.0D);
            double axis = PolarPartition.unit(seed, plate, 14) * 2.0D * Math.PI;
            axisX[plate] = (float) Math.cos(axis);
            axisZ[plate] = (float) Math.sin(axis);
            double[][] polygon = partition.polygon(plate);
            polygons[plate * 2] = polygon[0];
            polygons[plate * 2 + 1] = polygon[1];
            last = Math.max(last, start[plate] + life[plate]);
        }
        end = last;
    }

    /** The other wave on the same plates: same origin, range and seed, so both meshes share partition and pivots. */
    public FormationPlan as(Wave other) {
        return new FormationPlan(originX, originZ, partition.range(), seed, other);
    }

    public Wave wave() {
        return wave;
    }

    /** When every plate of this wave has settled. */
    public float settledTick() {
        return end;
    }

    @Override
    public int originX() {
        return originX;
    }

    @Override
    public int originZ() {
        return originZ;
    }

    @Override
    public int range() {
        return partition.range();
    }

    @Override
    public int plateCount() {
        return partition.plateCount();
    }

    @Override
    public int plateAt(int x, int z) {
        return partition.plateAt(x - originX, z - originZ);
    }

    @Override
    public int plateAt(double dx, double dz) {
        return partition.plateAt(dx, dz);
    }

    @Override
    public double[] polygonX(int plate) {
        return polygons[plate * 2];
    }

    @Override
    public double[] polygonZ(int plate) {
        return polygons[plate * 2 + 1];
    }

    @Override
    public float pivotX(int plate) {
        return (float) (originX + 0.5D + partition.distance(plate) * Math.cos(partition.angle(plate)));
    }

    @Override
    public float pivotZ(int plate) {
        return (float) (originZ + 0.5D + partition.distance(plate) * Math.sin(partition.angle(plate)));
    }

    @Override
    public float plateDistance(int plate) {
        return (float) partition.distance(plate);
    }

    @Override
    public float startTick(int plate) {
        return start[plate];
    }

    /** A forming plate never tears. */
    @Override
    public float tearStartTick(int plate) {
        return Float.MAX_VALUE;
    }

    /** Nor goes: once settled it is the ground until the real terrain is drawn again. */
    @Override
    public float retireTick(int plate) {
        return Float.MAX_VALUE;
    }

    @Override
    public float tearShare(int plate, float tick) {
        return 0.0F;
    }

    @Override
    public float tearOrder(int plate, int dx, int dz) {
        return 0.0F;
    }

    @Override
    public void pose(int plate, float tick, CosmosPlatePose pose) {
        pose.setIdentity();
        if (tick >= start[plate] + life[plate]) {
            return;
        }
        float u = (tick - start[plate]) / life[plate];
        if (u <= 0.0F) {
            pose.scale = 0.0F;
            return;
        }
        float rest = 1.0F - u;
        float away = rest * rest * rest;
        float distance = (float) partition.distance(plate);
        float px = pivotX(plate) - originX - 0.5F;
        float pz = pivotZ(plate) - originZ - 0.5F;
        float turn = swirl[plate] * away;
        float cos = (float) Math.cos(turn);
        float sin = (float) Math.sin(turn);
        float out = (OUT_BLOCKS + OUT_PER_BLOCK * distance) * away;
        float radial = distance > 1.0E-3F ? 1.0F / distance : 0.0F;
        pose.dx = px * cos - pz * sin - px + px * radial * out;
        pose.dz = px * sin + pz * cos - pz + pz * radial * out;
        pose.dy = (UP_BLOCKS + UP_PER_BLOCK * distance) * away;
        pose.rotate(0.0F, 1.0F, 0.0F, turn, axisX[plate], 0.0F, axisZ[plate], TUMBLE * away);
        pose.scale = CosmosPlatePlan.smooth(u / APPEAR_SHARE) * (FIRST_SCALE + (1.0F - FIRST_SCALE) * (1.0F - away));
    }

    @Override
    public float endTick() {
        return end;
    }
}
