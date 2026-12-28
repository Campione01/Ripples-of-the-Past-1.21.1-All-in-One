package rotp.addons.novemberrain.rainfx;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.addons.novemberrain.ability.RainShieldAbility;
import rotp.addons.novemberrain.rainfx.RainColumnBounds.Landing;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * One zone's rain field for November Rain's own rain (OWN scope), built once a tick: the block cells around the Stand's
 * cell (8 x 8 of them, offsets -3 to +4, for a person-sized user; as far as the zone reaches, and one more, for any
 * other), each with its roof (the gameplay zone's ceiling clamp), where its rain lands and on
 * what, its column's start and the shape's weight there (0 outside the zone or the shield's sector). The shader reads it
 * from one texture; a drop's own start is computed there exactly from the Stand and the cone's tiers.
 */
public final class ZoneRainField {
    public static final int SIZE = 8;
    public static final int FROM = -3;
    /** The widest zone the config allows (three blocks by a scale of four). */
    private static final int MAX_REACH = 12;
    public static final int MAX_SIZE = size(-MAX_REACH);

    /** One cell: roof and floor heights, what it lands on, its column's start, and the rain's weight in it. */
    public record Cell(int blockX, int blockZ, double roof, double floor, Landing.Kind kind, double columnTop,
            float weight) {}

    private final int originX;
    private final int originZ;
    private final int from;
    private final Cell[] cells;

    private ZoneRainField(int originX, int originZ, int from, Cell[] cells) {
        this.originX = originX;
        this.originZ = originZ;
        this.from = from;
        this.cells = cells;
    }

    /** How many cells a side has from its first one's offset: as far the other way, the Stand's own and one more. */
    private static int size(int from) {
        return 2 - 2 * from;
    }

    public static ZoneRainField build(Level level, StandEntity stand, RainFxShape shape, float intensity,
            double sinkSeconds) {
        double width = NovemberRainZones.size(stand);
        int from = -Math.min(Mth.ceil(NovemberRainZones.radius(stand)), MAX_REACH);
        int size = size(from);
        int originX = Mth.floor(stand.getX()) + from;
        int originZ = Mth.floor(stand.getZ()) + from;
        Cell[] cells = new Cell[size * size];
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                int bx = originX + i;
                int bz = originZ + j;
                double cx = bx + 0.5D;
                double cz = bz + 0.5D;
                double roof = NovemberRainZones.top(stand, cx, cz);
                double top = RainColumnBounds.columnTop(stand, bx, bz, sinkSeconds);
                Landing landing = RainColumnBounds.floor(level, cx, cz, top, stand.getY());
                float weight = inZone(stand, shape, cx, cz) && landing != null
                        ? intensity * RainColumns.weight(shape, Math.sqrt(sq(cx - stand.getX()) + sq(cz - stand.getZ())) / width)
                        : 0.0F;
                cells[j * size + i] = landing == null
                        ? new Cell(bx, bz, roof, top, Landing.Kind.NONE, top, 0.0F)
                        : new Cell(bx, bz, roof, landing.y(), landing.kind(), top, weight);
            }
        }
        return new ZoneRainField(originX, originZ, from, cells);
    }

    private static boolean inZone(StandEntity stand, RainFxShape shape, double x, double z) {
        Vec3 point = new Vec3(x, stand.getY(), z);
        if (point.subtract(stand.position()).horizontalDistanceSqr() > Mth.square(NovemberRainZones.radius(stand))) {
            return false;
        }
        return shape != RainFxShape.SHIELD || RainShieldAbility.covers(stand, point);
    }

    private static double sq(double v) {
        return v * v;
    }

    public int originX() {
        return originX;
    }

    public int originZ() {
        return originZ;
    }

    /** The first cell's offset from the Stand's. */
    public int from() {
        return from;
    }

    /** The cells along one side. */
    public int size() {
        return size(from);
    }

    public Cell cell(int i, int j) {
        return cells[j * size() + i];
    }

    /** The cell over a block column, or null outside the field. */
    @Nullable
    public Cell at(int blockX, int blockZ) {
        int i = blockX - originX;
        int j = blockZ - originZ;
        return i < 0 || j < 0 || i >= size() || j >= size() ? null : cell(i, j);
    }

    /** A drop's ground from this field: its exact start under the Stand, and its cell's floor. */
    public OwnRainDrops.Ground ground(StandEntity stand, double sinkSeconds) {
        return new OwnRainDrops.Ground() {
            @Override
            public double top(double x, double z) {
                return RainColumnBounds.top(stand, x, z, sinkSeconds);
            }

            @Override
            public double floor(double x, double z) {
                Cell cell = at(Mth.floor(x), Mth.floor(z));
                return cell == null ? Double.POSITIVE_INFINITY : cell.floor();
            }
        };
    }
}
