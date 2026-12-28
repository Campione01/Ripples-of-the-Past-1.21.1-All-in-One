package rotp.addons.novemberrain.rainfx;

import java.util.ArrayList;
import java.util.List;

/**
 * Where each shape's streak columns stand. Light, heavy, curtain and burst use a lattice on the world's axes offset from
 * the Stand's position (the columns move with the Stand and stay still when it turns); the shield's sector turns with the
 * Stand. Wall columns are tangent to their ring instead of facing the camera. Pure.
 */
public final class RainColumns {
    /** A column's centre, its weight (alpha factor), whether it is a wall quad, its tangent angle and its width. */
    public record Column(double x, double z, float w, boolean wall, float tangent, float width) {}

    private static final double ZONE = 3.0D;
    private static final double EDGE = 0.02D;
    private static final double HEAVY_INNER = 0.0D;
    private static final double LIGHT_CORE = 1.35D;
    private static final double HEAVY_CORE = 1.6D;
    private static final double CURTAIN_EDGE = 1.7D;
    private static final double CURTAIN_FILL = 0.4D;
    private static final double CURTAIN_WALL = 2.7D;
    private static final double CURTAIN_WALL_2 = 2.4D;
    private static final int CURTAIN_WALL_QUADS = 20;
    private static final float CURTAIN_WALL_WIDTH = 0.85F;
    /** Inside the shield's two-block reach, so a drawn column never stands outside the gameplay sector. */
    private static final double SHIELD_INNER = 1.0D;
    private static final double SHIELD_MIDDLE = 1.45D;
    private static final double SHIELD_OUTER = 1.9D;
    private static final double SHIELD_WALL = 1.95D;
    private static final double SHIELD_WALL_2 = 1.7D;
    private static final double SHIELD_HALF_ARC = 60.0D;
    private static final int SHIELD_WALL_QUADS = 5;
    /** From this size on the shield's sector is deep enough to show a gap between its two rows of columns. */
    private static final double SHIELD_DEEP = 1.5D;
    private static final double BURST_RADIUS = 1.0D;
    public static final float DROP_WIDTH = 0.25F;
    public static final float VANILLA_FLOOR = 0.75F;
    private static final double REPEAT_DISTANCE = 6.0D;
    public static final double MAX_REPEAT = 3.0D;

    private RainColumns() {}

    /** The base columns of a shape (VANILLA scope and the probe), around a Stand at (x, z) facing yaw (degrees). */
    public static List<Column> columns(RainFxShape shape, double standX, double standZ, float yawDeg) {
        return columns(shape, standX, standZ, yawDeg, false);
    }

    /** As {@link #columns(RainFxShape, double, double, float)}, with the STREAKS scope's extra layers when boosted. */
    public static List<Column> columns(RainFxShape shape, double standX, double standZ, float yawDeg, boolean boosted) {
        return columns(shape, standX, standZ, yawDeg, boosted, 1.0D);
    }

    /**
     * As {@link #columns(RainFxShape, double, double, float, boolean)}, for a zone {@code size} times a person-sized
     * user's: the columns stay a block apart and as wide as they are, so a wider zone takes more of them.
     */
    public static List<Column> columns(RainFxShape shape, double standX, double standZ, float yawDeg, boolean boosted,
            double size) {
        List<Column> out = new ArrayList<>();
        switch (shape) {
            case LIGHT -> {
                lattice(out, shape, standX, standZ, 0.0D, 0.0D, 0.0D, ZONE, size);
                if (boosted) {
                    lattice(out, shape, standX, standZ, 0.5D, 0.0D, 0.0D, ZONE, size);
                    lattice(out, shape, standX, standZ, 0.0D, 0.5D, 0.0D, ZONE, size);
                }
            }
            case HEAVY -> {
                lattice(out, shape, standX, standZ, 0.0D, 0.0D, HEAVY_INNER, ZONE, size);
                lattice(out, shape, standX, standZ, 0.5D, 0.5D, HEAVY_INNER, ZONE, size);
                if (boosted) {
                    lattice(out, shape, standX, standZ, 0.5D, 0.0D, HEAVY_INNER, ZONE, size);
                    lattice(out, shape, standX, standZ, 0.0D, 0.5D, HEAVY_INNER, ZONE, size);
                }
            }
            case CURTAIN -> {
                int quads = pieces(CURTAIN_WALL_QUADS, size);
                lattice(out, shape, standX, standZ, 0.0D, 0.0D, CURTAIN_FILL, ZONE, size);
                ring(out, standX, standZ, CURTAIN_WALL * size, quads, 0.0D, 360.0D, CURTAIN_WALL_WIDTH);
                if (boosted) {
                    ring(out, standX, standZ, CURTAIN_WALL_2 * size, quads, 0.0D, 360.0D, CURTAIN_WALL_WIDTH);
                    lattice(out, shape, standX, standZ, 0.5D, 0.5D, CURTAIN_FILL, ZONE, size);
                }
            }
            case SHIELD -> {
                sector(out, standX, standZ, yawDeg, 40.0D, pieces(3, size), SHIELD_INNER * size);
                sector(out, standX, standZ, yawDeg, 50.0D, pieces(5, size), SHIELD_OUTER * size);
                wall(out, standX, standZ, yawDeg, SHIELD_WALL * size, pieces(SHIELD_WALL_QUADS, size));
                if (boosted) {
                    wall(out, standX, standZ, yawDeg, SHIELD_WALL_2 * size, pieces(SHIELD_WALL_QUADS, size));
                    sector(out, standX, standZ, yawDeg, 20.0D, pieces(2, size), SHIELD_INNER * size);
                }
                if (boosted || size >= SHIELD_DEEP) {
                    sector(out, standX, standZ, yawDeg, 45.0D, pieces(4, size), SHIELD_MIDDLE * size);
                }
            }
            case BURST -> {
                lattice(out, shape, standX, standZ, 0.0D, 0.0D, 0.0D, BURST_RADIUS, size);
                lattice(out, shape, standX, standZ, 0.5D, 0.5D, 0.0D, BURST_RADIUS, size);
            }
            case DROP -> out.add(new Column(standX, standZ, 1.0F, false, 0.0F, DROP_WIDTH));
            case NONE -> {}
        }
        return out;
    }

    /** How many pieces of one width fill a ring that takes {@code count} of them at size 1. */
    private static int pieces(int count, double size) {
        return Math.max(1, (int) Math.round(count * size));
    }

    /** The weight (alpha factor) of a shape's rain at a distance from the Stand; the curtain's wall quads weigh 1. */
    public static float weight(RainFxShape shape, double r) {
        return switch (shape) {
            case LIGHT -> falloff(r, LIGHT_CORE, 0.55D);
            case HEAVY -> falloff(r, HEAVY_CORE, 0.85D);
            case CURTAIN -> r > CURTAIN_EDGE ? 0.9F : 0.4F;
            case SHIELD -> 0.8F;
            case BURST, DROP -> 1.0F;
            case NONE -> 0.0F;
        };
    }

    /** Ground splashes per tick at full particles: a quarter of the base columns, by the intensity squared. */
    public static int splashCount(RainFxShape shape) {
        return switch (shape) {
            case LIGHT, HEAVY -> splashes(29, shape.intensity());
            case CURTAIN -> splashes(20, shape.intensity());
            case SHIELD -> splashes(8, shape.intensity());
            case BURST -> 4;
            case DROP -> 1;
            case NONE -> 0;
        };
    }

    /** As {@link #splashCount(RainFxShape)}, for the ground a zone of this size covers. */
    public static int splashCount(RainFxShape shape, double size) {
        int count = splashCount(shape);
        return count == 0 ? 0 : Math.max(1, (int) Math.round(count * size * size));
    }

    /** The streak alpha the STREAKS scope raises a shape to: full, as a pack's weather program thins it on its own. */
    public static float boostedAlpha(RainFxShape shape) {
        return shape == RainFxShape.NONE ? 0.0F : 1.0F;
    }

    /** A VANILLA column's alpha at full fade: the shape's intensity by the column's weight, never below the floor. */
    public static float vanillaColumnAlpha(float intensity, float weight) {
        return Math.max(VANILLA_FLOOR, Math.min(1.0F, intensity * weight));
    }

    /**
     * How many times the rain texture repeats across a full-alpha column at a distance: rain.png's streaks are a pixel
     * wide and fall between screen pixels far off, so more of them keep the column seen.
     */
    public static float streakRepeat(double dist) {
        return (float) Math.max(1.0D, Math.min(MAX_REPEAT, dist / REPEAT_DISTANCE));
    }

    private static int splashes(int columns, float intensity) {
        return Math.round(columns * 0.25F * intensity * intensity);
    }

    private static float falloff(double r, double core, double edge) {
        if (r <= core) {
            return 1.0F;
        }
        double t = Math.min((r - core) / (ZONE - core), 1.0D);
        return (float) (1.0D + (edge - 1.0D) * t);
    }

    private static void lattice(List<Column> out, RainFxShape shape, double standX, double standZ, double offX,
            double offZ, double unitInner, double unitOuter, double size) {
        double inner = unitInner * size;
        double outer = unitOuter * size;
        int n = (int) Math.ceil(outer) + 1;
        for (int i = -n; i <= n; i++) {
            for (int j = -n; j <= n; j++) {
                double x = i + offX;
                double z = j + offZ;
                double r = Math.sqrt(x * x + z * z);
                if (r > outer + 1.0E-9D || r < inner - 1.0E-9D) {
                    continue;
                }
                // a column on the rim is drawn just inside it, so rounding never puts it outside the gameplay zone
                double pull = r > outer - EDGE ? (outer - EDGE) / r : 1.0D;
                out.add(new Column(standX + x * pull, standZ + z * pull, weight(shape, r / size), false, 0.0F, 1.0F));
            }
        }
    }

    private static void ring(List<Column> out, double standX, double standZ, double radius, int quads, double from,
            double span, float width) {
        for (int k = 0; k < quads; k++) {
            double angle = Math.toRadians(from + span * (k + 0.5D) / quads);
            double x = standX + Math.cos(angle) * radius;
            double z = standZ + Math.sin(angle) * radius;
            out.add(new Column(x, z, 1.0F, true, (float) (angle + Math.PI / 2.0D), width));
        }
    }

    /**
     * Columns spread evenly to {@code edgeDeg} on both sides of the Stand's forward ((-sin yaw, cos yaw), as
     * RainShieldAbility.inArc reads it).
     */
    private static void sector(List<Column> out, double standX, double standZ, float yawDeg, double edgeDeg, int count,
            double radius) {
        for (int k = 0; k < count; k++) {
            double angle = count == 1 ? 0.0D : 2.0D * edgeDeg * k / (count - 1) - edgeDeg;
            double yaw = Math.toRadians(yawDeg + angle);
            out.add(new Column(standX - Math.sin(yaw) * radius, standZ + Math.cos(yaw) * radius, 0.8F, false, 0.0F, 1.0F));
        }
    }

    private static void wall(List<Column> out, double standX, double standZ, float yawDeg, double radius, int quads) {
        double step = 2.0D * SHIELD_HALF_ARC / quads;
        float width = (float) (2.0D * radius * Math.sin(Math.toRadians(step / 2.0D)));
        for (int k = 0; k < quads; k++) {
            double yaw = Math.toRadians(yawDeg - SHIELD_HALF_ARC + step * (k + 0.5D));
            double dx = -Math.sin(yaw);
            double dz = Math.cos(yaw);
            out.add(new Column(standX + dx * radius, standZ + dz * radius, 1.0F, true,
                    (float) Math.atan2(dz, dx) + (float) (Math.PI / 2.0D), width));
        }
    }
}
