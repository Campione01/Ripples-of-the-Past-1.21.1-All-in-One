package rotp.addons.madeinheaven.client.cinematic;

import rotp.core.client.cosmos.CosmosPlatePlan;
import rotp.core.client.cosmos.CosmosPlatePose;

/**
 * The universe's end (DESIGN B.1 S2): the ground around the user falls into a black hole that forms where the sky was.
 * The horizon goes first and the disc under the feet last, so he is left floating in the void. Each plate lifts off,
 * then spirals in towards the hole, faster as it nears, tumbling and shrinking, and crumbles away at the end. Pure
 * maths of its own clock, which runs from the compression's start (CinematicTimeline.infallTick).
 */
public final class InfallPlan implements CosmosPlatePlan {
    /** Nothing is left of the plates by here: the compression's 100 ticks. */
    public static final float END_TICK = 100.0F;
    private static final float FARTHEST_START = 58.0F;
    private static final float START_JITTER = 6.0F;
    private static final float START_POWER = 1.25F;
    private static final float LIFE = 24.0F;
    private static final float LIFE_JITTER = 12.0F;
    private static final float INNER_START = 70.0F;
    private static final float INNER_LIFE = 26.0F;
    private static final float LAST_RETIRE = END_TICK - 2.0F;
    private static final float LIFT_SHARE = 0.15F;
    private static final float LIFT_BLOCKS = 1.5F;
    private static final float TRAVEL_POWER = 1.8F;
    private static final float SWIRL = 1.6F;
    private static final float TUMBLE = 1.2F;
    private static final float TEAR_FROM = 0.7F;
    private static final float VANISH_FROM = 0.85F;

    private final int originX;
    private final int originZ;
    private final long seed;
    private final PolarPartition partition;
    private final float holeX;
    private final float holeY;
    private final float holeZ;
    private final double facingX;
    private final double facingZ;
    private final float[] start;
    private final float[] life;
    private final float[] spin;
    private final double[][] polygons;

    /**
     * @param holeX the hole's place relative to the origin's feet, in blocks; where BlackHoleSky draws it
     */
    public InfallPlan(int originX, int originZ, int range, long seed, float holeX, float holeY, float holeZ) {
        this.originX = originX;
        this.originZ = originZ;
        this.seed = seed;
        this.partition = new PolarPartition(range, seed);
        this.holeX = holeX;
        this.holeY = holeY;
        this.holeZ = holeZ;
        double flat = Math.sqrt(holeX * holeX + holeZ * holeZ);
        this.facingX = flat > 1.0E-6D ? holeX / flat : 1.0D;
        this.facingZ = flat > 1.0E-6D ? holeZ / flat : 0.0D;
        int plates = partition.plateCount();
        start = new float[plates];
        life = new float[plates];
        spin = new float[plates];
        polygons = new double[plates * 2][];
        for (int plate = 0; plate < plates; plate++) {
            if (plate == 0) {
                start[plate] = INNER_START;
                life[plate] = INNER_LIFE;
            }
            else {
                float near = (float) Math.pow(1.0D - Math.min(1.0D, partition.distance(plate) / partition.range()),
                        START_POWER);
                life[plate] = LIFE + LIFE_JITTER * (float) PolarPartition.unit(seed, plate, 2);
                start[plate] = Math.min(FARTHEST_START * near + START_JITTER * (float) PolarPartition.unit(seed, plate, 1),
                        LAST_RETIRE - life[plate]);
            }
            spin[plate] = PolarPartition.unit(seed, plate, 3) < 0.5D ? -1.0F : 1.0F;
            double[][] polygon = partition.polygon(plate);
            polygons[plate * 2] = polygon[0];
            polygons[plate * 2 + 1] = polygon[1];
        }
    }

    /** The hole a little above the horizon, ahead of where the user faced, well past the plates. */
    public static InfallPlan facing(int originX, int originZ, int range, long seed, float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        // Minecraft's yaw 0 faces +z, 90 faces -x
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        float distance = Math.max(160.0F, range * 1.2F);
        float elevation = (float) Math.toRadians(24.0D);
        return new InfallPlan(originX, originZ, range, seed,
                (float) (forwardX * distance * Math.cos(elevation)),
                (float) (distance * Math.sin(elevation)),
                (float) (forwardZ * distance * Math.cos(elevation)));
    }

    /** The same hole, partition law and seed out to a farther range: the far terrain's plan. */
    public InfallPlan farther(int range) {
        return new InfallPlan(originX, originZ, range, seed, holeX, holeY, holeZ);
    }

    public float holeX() {
        return holeX;
    }

    public float holeY() {
        return holeY;
    }

    public float holeZ() {
        return holeZ;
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

    @Override
    public float tearStartTick(int plate) {
        return start[plate] + TEAR_FROM * life[plate];
    }

    @Override
    public float retireTick(int plate) {
        return start[plate] + life[plate];
    }

    @Override
    public float tearShare(int plate, float tick) {
        return CosmosPlatePlan.smooth((progress(plate, tick) - TEAR_FROM) / (1.0F - TEAR_FROM));
    }

    @Override
    public float tearOrder(int plate, int dx, int dz) {
        return (float) PolarPartition.unit(seed ^ ((long) dx * 0x632BE59BD9B4E019L), plate, dz + 7);
    }

    @Override
    public void pose(int plate, float tick, CosmosPlatePose pose) {
        pose.setIdentity();
        if (tick >= start[plate] + life[plate]) {
            pose.scale = 0.0F;
            return;
        }
        float u = progress(plate, tick);
        if (u <= 0.0F) {
            return;
        }
        float k = (float) Math.pow(u, TRAVEL_POWER);
        float px = pivotX(plate) - originX - 0.5F;
        float pz = pivotZ(plate) - originZ - 0.5F;
        // from the hole to the plate, turned about the hole's vertical and drawn in
        float vx = px - holeX;
        float vy = -holeY;
        float vz = pz - holeZ;
        float swirl = SWIRL * spin[plate] * (float) Math.pow(k, 1.5D);
        float cos = (float) Math.cos(swirl);
        float sin = (float) Math.sin(swirl);
        float left = 1.0F - k;
        float cx = holeX + (vx * cos - vz * sin) * left;
        float cy = holeY + vy * left;
        float cz = holeZ + (vx * sin + vz * cos) * left;
        pose.dx = cx - px;
        pose.dy = cy + LIFT_BLOCKS * CosmosPlatePlan.smooth(u / LIFT_SHARE);
        pose.dz = cz - pz;
        float radialLength = (float) Math.sqrt(vx * vx + vz * vz);
        float ax = radialLength > 1.0E-4F ? vx / radialLength : 1.0F;
        float az = radialLength > 1.0E-4F ? vz / radialLength : 0.0F;
        pose.rotate(0.0F, 1.0F, 0.0F, swirl, ax, 0.0F, az, TUMBLE * spin[plate] * k);
        pose.scale = (float) Math.sqrt(left) * (1.0F - CosmosPlatePlan.smooth((u - VANISH_FROM) / (1.0F - VANISH_FROM)));
    }

    @Override
    public float endTick() {
        return END_TICK;
    }

    @Override
    public double facingX() {
        return facingX;
    }

    @Override
    public double facingZ() {
        return facingZ;
    }

    private float progress(int plate, float tick) {
        return Math.max(0.0F, Math.min(1.0F, (tick - start[plate]) / life[plate]));
    }
}
