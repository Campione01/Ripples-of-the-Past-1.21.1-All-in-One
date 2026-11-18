package rotp.core.client.cosmos;

/**
 * The world columns the near plates of a plate mesh hold, which far terrain must leave to them. Bounds are half open. A column's
 * top is NaN where the near mesh does not own it and +infinity where it owns it with an unknown height. Pure.
 */
public record CosmosNearFootprint(int minX, int minZ, int maxX, int maxZ, Columns columns) {
    public static final CosmosNearFootprint EMPTY = new CosmosNearFootprint(0, 0, 0, 0, (x, z) -> Float.NaN);

    @FunctionalInterface
    public interface Columns {
        float top(int x, int z);
    }

    /** The column's top inside the bounds, NaN outside them. */
    public float top(int x, int z) {
        return x >= minX && x < maxX && z >= minZ && z < maxZ ? columns.top(x, z) : Float.NaN;
    }

    /** The emitted ceiling is an inclusive block Y, not the surface height of that block. */
    public static float knownGroundTop(float groundTop, int highestEmittedBlockY) {
        return Float.isFinite(groundTop) && highestEmittedBlockY < Math.ceil(groundTop)
                ? groundTop : Float.POSITIVE_INFINITY;
    }
}
