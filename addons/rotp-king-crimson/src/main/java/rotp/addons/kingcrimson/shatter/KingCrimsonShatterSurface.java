package rotp.addons.kingcrimson.shatter;

import rotp.core.client.cosmos.CosmosSurfaceWalk;

/**
 * The surface the user can see, walked out from the feet: what the wind's crests and the cracks stand on. It is not the natural
 * ground of a column, which under a canopy or a roof lies hidden below it. Each column takes the standing place nearest to the one
 * next to it on the way in, so standing on leaves keeps to the leaves and walking under trees keeps to the ground. The walk is the
 * core plate builder's ({@link CosmosSurfaceWalk}); this is its name in the erase's code.
 */
public final class KingCrimsonShatterSurface {
    public interface Columns {
        /** The heights a user could stand at in this column, any order; returns how many, 0 where nothing is known. */
        int standingPlaces(int dx, int dz, float[] into);
    }

    private KingCrimsonShatterSurface() {}

    /** Heights relative to the same zero as {@code feet}, indexed by {@link #index}; NaN where nothing is known. */
    public static float[] walk(int half, float feet, int mostPlaces, Columns columns) {
        return CosmosSurfaceWalk.walk(half, feet, mostPlaces, columns::standingPlaces);
    }

    public static int index(int half, int dx, int dz) {
        return CosmosSurfaceWalk.index(half, dx, dz);
    }

    /**
     * Ground of a dimension whose blocks carry none of the vanilla tags: the Twilight Forest's stones, the Aether's, Deeper Darker's.
     * Anything solid and whole that is not grown or built; vanilla's own blocks stay with their tags, so that a planks roof is no ground.
     */
    public static boolean isModdedGround(boolean vanillaBlock, boolean solidFullBlock, boolean grownOrBuilt) {
        return CosmosSurfaceWalk.isModdedGround(vanillaBlock, solidFullBlock, grownOrBuilt);
    }
}
