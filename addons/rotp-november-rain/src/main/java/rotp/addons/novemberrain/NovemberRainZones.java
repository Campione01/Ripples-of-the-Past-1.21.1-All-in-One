package rotp.addons.novemberrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.novemberrain.ability.NovemberRainStandAbility;
import rotp.addons.novemberrain.ability.RainShieldAbility;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The Stand's position is at its feet. The cone is up to four blocks above them. */
public final class NovemberRainZones {
    public static final double RADIUS = 3.0D;
    public static final double HEIGHT = 4.0D;
    private static final double OVERHEAD = 1.25D;
    /** One unit of the R775 model in blocks, its feet at 0. */
    public static final double MODEL_UNIT = 1.09375D / 16.0D;
    /** The torso plate's underside: the drawn rain starts here everywhere outside the cone. */
    public static final double UNDERSIDE = 52.5D * MODEL_UNIT;
    /** The drawn rain falls at most this far below the Stand's feet. */
    public static final double MAX_FALL = 4.0D;
    /** The stepped cone under the plate, narrowest first: square tiers as (half-width, bottom) in model units. */
    private static final double[][] CONE_TIERS = {{1.0D, 42.5D}, {3.0D, 44.5D}, {4.0D, 46.5D}, {4.5D, 48.5D}, {5.5D, 50.5D}};
    /**
     * The light_rain clip's body.position.y keys (seconds, model units), as in the shipped november_rain.animation.json:
     * the body (and the cone and plate under it) sinks while the rain pose is held and rises back over the recovery.
     */
    private static final double[][] LIGHT_RAIN_SINK = {
            {0.0D, -6.5495D}, {0.05D, -6.5495D}, {0.1D, -6.0746D}, {0.15D, -5.6145D}, {0.2D, -5.1694D},
            {0.25D, -4.7393D}, {0.3D, -4.3244D}, {0.35D, -3.9248D}, {0.4D, -3.5407D}, {0.45D, -3.1722D},
            {0.5D, -2.8193D}, {0.55D, -2.4823D}, {0.6D, -2.1611D}, {0.65D, -1.8559D}, {0.7D, -1.5668D},
            {0.75D, -1.2938D}, {0.8D, -1.0371D}, {0.85D, -0.7967D}, {0.9D, -0.5728D}, {0.95D, -0.3653D},
            {1.0D, -0.1744D}, {1.05D, 0.0D}};

    private NovemberRainZones() {}

    public static double[][] coneTiers() {
        double[][] copy = new double[CONE_TIERS.length][];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = CONE_TIERS[i].clone();
        }
        return copy;
    }

    public static double[][] lightRainSinkKeys() {
        double[][] copy = new double[LIGHT_RAIN_SINK.length][];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = LIGHT_RAIN_SINK[i].clone();
        }
        return copy;
    }

    /**
     * The height of the Stand's underside above its feet, in blocks, over a horizontal offset from its centre: the offset
     * is turned into the body's frame (the model turns with yBodyRot), and the first tier whose half-width the larger
     * coordinate does not pass gives its bottom; outside the cone, the plate.
     */
    public static double undersideAt(float bodyYawDeg, double dx, double dz) {
        double yaw = Math.toRadians(bodyYawDeg);
        double cos = Math.cos(yaw);
        double sin = Math.sin(yaw);
        double lx = dx * cos + dz * sin;
        double lz = dz * cos - dx * sin;
        double reach = Math.max(Math.abs(lx), Math.abs(lz)) / MODEL_UNIT;
        for (double[] tier : CONE_TIERS) {
            if (reach <= tier[0]) {
                return tier[1] * MODEL_UNIT;
            }
        }
        return UNDERSIDE;
    }

    /** As {@link #undersideAt(float, double, double)}, lowered by the light_rain clip's body sink at that clip time. */
    public static double undersideAt(float bodyYawDeg, double dx, double dz, double sinkSeconds) {
        return undersideAt(bodyYawDeg, dx, dz) + lightRainSink(sinkSeconds) * MODEL_UNIT;
    }

    /**
     * The body's height in the light_rain clip at a clip time, in model units (0 or below), linear between keys as GeckoLib
     * plays a key with no easing; 0 before the clip and held at the last key after it.
     */
    public static double lightRainSink(double seconds) {
        if (!(seconds >= 0.0D)) {
            return 0.0D;
        }
        double[] last = LIGHT_RAIN_SINK[LIGHT_RAIN_SINK.length - 1];
        if (seconds >= last[0]) {
            return last[1];
        }
        for (int i = 1; i < LIGHT_RAIN_SINK.length; i++) {
            double[] next = LIGHT_RAIN_SINK[i];
            if (seconds <= next[0]) {
                double[] key = LIGHT_RAIN_SINK[i - 1];
                return key[1] + (next[1] - key[1]) * (seconds - key[0]) / (next[0] - key[0]);
            }
        }
        return last[1];
    }

    /** The rain's width against a person-sized user's: 1 for them. */
    public static double size(StandEntity stand) {
        return StandUserSize.of(stand).moveSizeScale();
    }

    public static double radius(StandEntity stand) {
        return RADIUS * size(stand);
    }

    /** The rain falls from the Stand's own body, which stands as tall as it is drawn. */
    public static double height(StandEntity stand) {
        return HEIGHT * stand.getScale();
    }

    /** The height of the Stand's underside over a point, with its whole body (cone, plate and sink) at the size it is drawn. */
    public static double undersideY(StandEntity stand, double x, double z, double sinkSeconds) {
        double body = stand.getScale();
        return stand.getY() + body * undersideAt(stand.yBodyRot, (x - stand.getX()) / body, (z - stand.getZ()) / body, sinkSeconds);
    }

    /** The box around a point in which any Stand that could rain on it stands, whatever its user's size. */
    public static AABB search(Level level, Vec3 point) {
        var scales = JojoModConfig.getCommonConfigInstance(level.isClientSide()).standBodyScale;
        double radius = RADIUS * scales.reachAndMoveScaleMax.get();
        return new AABB(point, point).inflate(radius, HEIGHT * scales.standScaleMax.get(), radius);
    }

    public static AABB bounds(StandEntity stand) {
        Vec3 p = stand.position();
        double radius = radius(stand);
        return new AABB(p.x - radius, p.y, p.z - radius, p.x + radius, p.y + height(stand), p.z + radius);
    }

    /** A roof above either the Stand or this drop lowers the emitter into the room. */
    public static double top(StandEntity stand, double x, double z) {
        double top = stand.getY() + height(stand);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(stand.getY()) + 1; y <= top; y++) {
            if (ceiling(stand.level(), pos.set(stand.getX(), y, stand.getZ()))
                    || ceiling(stand.level(), pos.set(x, y, z))) {
                return y - 0.1D;
            }
        }
        return top;
    }

    private static boolean ceiling(Level level, BlockPos pos) {
        // A solid object resting on water takes the impact itself (TJL ch. 31).
        return level.getBlockState(pos).isSolid() && !level.getFluidState(pos.below()).is(FluidTags.WATER);
    }

    public static boolean contains(StandEntity stand, Vec3 point) {
        return point.y >= stand.getY() && point.subtract(stand.position()).horizontalDistanceSqr() <= Mth.square(radius(stand))
                && point.y <= top(stand, point.x, point.z);
    }

    /** Live exposure only. Recovery, recall after release and removed Stands leave no cached rain behind. */
    public static boolean isInside(Level level, Vec3 point) {
        for (NovemberRainStandEntity stand : level.getEntitiesOfClass(NovemberRainStandEntity.class, search(level, point))) {
            EntityActionInstance action = stand.getCurStandAction();
            if (stand.isAlive() && action != null && !action.isOver() && action.getPhase() == ActionPhase.PERFORM
                    && action.ability instanceof NovemberRainStandAbility rain && rain.rainsOnZone()
                    && contains(stand, point)
                    && (!(rain instanceof RainShieldAbility) || RainShieldAbility.covers(stand, point))) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInside(Level level, BlockPos pos) {
        return isInside(level, Vec3.atCenterOf(pos));
    }

    public static boolean isProtectingUser(StandEntity stand, LivingEntity user) {
        if (stand instanceof NovemberRainStandEntity rain && rain.isCommanded()) {
            return false;
        }
        if (user.isUnderWater() || stand.position().subtract(user.position()).horizontalDistanceSqr()
                > Mth.square(OVERHEAD * stand.getScale())) {
            return false;
        }
        double emitter = top(stand, user.getX(), user.getZ());
        return user.getY() >= stand.getY() - 1.0D && user.getY() <= emitter
                && waterSurface(stand.level(), user.position(), emitter) <= user.getEyeY();
    }

    public static boolean canStrike(StandEntity stand, Entity target) {
        Vec3 point = target.position();
        boolean projectile = target instanceof Projectile;
        double hitY = projectile ? point.y : target.getBoundingBox().maxY;
        if (hitY < stand.getY() || point.subtract(stand.position()).horizontalDistanceSqr() > Mth.square(radius(stand))) {
            return false;
        }
        double emitter = top(stand, point.x, point.z);
        if (point.y > emitter) {
            return false;
        }
        double surface = waterSurface(stand.level(), point, emitter);
        return hitY >= surface || !projectile && carriesThroughSurface(stand, point, hitY, surface);
    }

    /** Highest actual fluid surface on the drop's path, including flowing and waterlogged cells. */
    public static double waterSurface(Level level, Vec3 point, double emitter) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(emitter); y >= Mth.floor(point.y); y--) {
            pos.set(point.x, y, point.z);
            FluidState fluid = level.getFluidState(pos);
            if (fluid.is(FluidTags.WATER)) {
                return y + fluid.getHeight(level, pos);
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    // A surface impact carries weight one block farther, only in the struck object's footprint.
    public static boolean carriesThroughSurface(StandEntity stand, Vec3 point, double hitY, double surface) {
        if (hitY < surface - 1.0D) {
            return false;
        }
        Level level = stand.level();
        BlockPos above = BlockPos.containing(point.x, Math.ceil(surface), point.z);
        if (level.getBlockState(above).getCollisionShape(level, above)
                .max(Direction.Axis.Y, point.z - above.getZ(), point.x - above.getX()) != Double.NEGATIVE_INFINITY) {
            return true;
        }
        AABB line = new AABB(point.x, surface, point.z, point.x, Math.ceil(surface), point.z).inflate(1.0E-6D);
        return !level.getEntities(stand, line, e -> e.isAlive() && !(e instanceof Projectile)).isEmpty();
    }
}
