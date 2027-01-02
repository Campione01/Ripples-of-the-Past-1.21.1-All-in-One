package rotp.addons.ger.state;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.world.FinishedChunks;

/**
 * Where a victim of the death loop stands up: somewhere around the place it died at, on ground that has room for its body.
 * If the tries find none it stays where it died. Only finished land is looked at: a try never waits for the game to make it.
 */
public final class GerUndieLanding {
    public static final int RADIUS_BLOCKS = 256;
    private static final int TRIES = 24;
    private static final int NEAR_RADIUS_BLOCKS = 16;
    private static final int NEAR_TRIES = 8;

    private GerUndieLanding() {}

    public static void move(LivingEntity victim) {
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 place = null;
        for (int tried = 0; place == null && tried < TRIES + NEAR_TRIES; tried++) {
            int radius = tried < TRIES ? RADIUS_BLOCKS : NEAR_RADIUS_BLOCKS;
            place = groundAt(level, victim,
                    victim.getBlockX() + victim.getRandom().nextIntBetweenInclusive(-radius, radius),
                    victim.getBlockZ() + victim.getRandom().nextIntBetweenInclusive(-radius, radius));
        }
        if (place != null) {
            victim.teleportTo(place.x, place.y, place.z);
        }
    }

    @Nullable
    private static Vec3 groundAt(ServerLevel level, LivingEntity victim, int x, int z) {
        // A collision check reads one block further than the body reaches.
        int reach = Mth.ceil(victim.getBbWidth() / 2.0F) + 1;
        if (!FinishedChunks.areReady(level,
                new BlockPos(x - reach, 0, z - reach), new BlockPos(x + reach, 0, z + reach))) {
            return null;
        }
        if (!level.dimensionType().hasCeiling()) {
            return standingAt(level, victim, x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }
        // Under a roof the top of the land is the roof itself: the ground nearest to the victim's own height is taken.
        int height = level.getLogicalHeight();
        int from = Mth.clamp(victim.getBlockY(), level.getMinBuildHeight(), level.getMinBuildHeight() + height);
        for (int away = 0; away <= height; away++) {
            Vec3 below = isFloor(level, x, from - away, z) ? standingAt(level, victim, x, from - away, z) : null;
            Vec3 place = below != null || !isFloor(level, x, from + away, z) ? below
                    : standingAt(level, victim, x, from + away, z);
            if (place != null) {
                return place;
            }
        }
        return null;
    }

    // The column alone, which costs next to nothing: the body is measured only where this holds.
    private static boolean isFloor(ServerLevel level, int x, int y, int z) {
        BlockPos feet = new BlockPos(x, y, z);
        BlockPos ground = feet.below();
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && !level.getBlockState(ground).getCollisionShape(level, ground).isEmpty();
    }

    /** That place if the body has room there, stands on something and is in no liquid, else null. */
    @Nullable
    private static Vec3 standingAt(ServerLevel level, LivingEntity victim, int x, int y, int z) {
        Vec3 place = new Vec3(x + 0.5D, y, z + 0.5D);
        AABB body = victim.getDimensions(victim.getPose()).makeBoundingBox(place);
        boolean underRoof = !level.dimensionType().hasCeiling()
                || body.maxY <= level.getMinBuildHeight() + level.getLogicalHeight();
        return y > level.getMinBuildHeight() && underRoof
                && level.getWorldBorder().isWithinBounds(body)
                && !level.noBlockCollision(victim, body.expandTowards(0.0D, -1.0D, 0.0D))
                && level.noCollision(victim, body)
                && !level.containsAnyLiquid(body)
                ? place : null;
    }
}
