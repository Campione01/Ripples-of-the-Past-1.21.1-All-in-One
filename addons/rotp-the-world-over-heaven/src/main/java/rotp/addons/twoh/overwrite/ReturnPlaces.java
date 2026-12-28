package rotp.addons.twoh.overwrite;

import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where something an overwrite took out of the world can stand again. */
public final class ReturnPlaces {
    private ReturnPlaces() {}

    /**
     * The wanted point while its blocks are free and none of them harms this kind of body. Blocks placed there since would
     * bury it, so a loaded destination offers the nearest safe point, then the top of that column, or below a roof like the
     * Nether's the nearest safe height of it; a cold chunk keeps the wanted point, as a vanilla teleport does. Null when
     * nothing there is safe.
     */
    @Nullable
    public static Vec3 landing(ServerLevel level, Vec3 wanted, AABB bounds, EntityType<?> type, @Nullable Entity moving) {
        Vec3 near = near(level, wanted, bounds, type, moving);
        if (near != null) return near;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(wanted));
        // Neither does a portal or a chorus fruit take anybody higher than this.
        int roof = level.getMinBuildHeight() + level.getLogicalHeight() - 1;
        Stream<Integer> heights = top.getY() <= roof || wanted.y > roof ? Stream.of(top.getY())
                : IntStream.rangeClosed(level.getMinBuildHeight(), roof).boxed()
                        .sorted(Comparator.comparingDouble(y -> Math.abs(y - wanted.y)));
        return heights.map(y -> Vec3.atBottomCenterOf(top.atY(y)))
                .filter(point -> PositionLanding.safety(level, point, bounds, moving, null, List.of()) == PositionLanding.Safety.SUPPORTED)
                .findFirst().orElse(null);
    }

    /** As {@link #landing}, but null as well when only another height of that column is safe. */
    @Nullable
    public static Vec3 near(ServerLevel level, Vec3 wanted, AABB bounds, EntityType<?> type, @Nullable Entity moving) {
        AABB box = bounds.move(wanted);
        return !ready(level, wanted, bounds)
                || level.noBlockCollision(moving, box) && level.getBlockStates(box).noneMatch(type::isBlockDangerous) ? wanted
                : PositionLanding.find(level, wanted, bounds, moving, null, List.of());
    }

    public static boolean ready(ServerLevel level, Vec3 point, AABB bounds) {
        return PositionLanding.chunksReady(level, bounds.move(point));
    }

    /** Like a vanilla teleport, wakes the destination without synchronously loading a cold chunk. */
    public static void wake(ServerLevel level, Entity arrived) {
        var chunk = new ChunkPos(arrived.blockPosition());
        if (!level.areEntitiesLoaded(chunk.toLong())) {
            level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, chunk, 1, arrived.getId());
        }
    }
}
