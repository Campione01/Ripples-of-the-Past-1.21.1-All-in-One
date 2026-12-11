package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

/** Selects currently loaded coordinates around an anchor already resolved on the server. */
final class TwohMaterialArea {
    private static final int MAX_VEIN_BLOCKS = 64;

    private TwohMaterialArea() {}

    static List<BlockPos> select(ServerLevel level, BlockPos anchor, Block block, String shape, int radiusLimit) {
        if (shape == null || loadedChunk(level, anchor) == null) {
            return List.of();
        }
        var center = anchor.immutable();
        int radius = Math.max(0, radiusLimit);
        return switch (shape) {
            case "single" -> List.of(center);
            case "cube1" -> cube(level, center, Math.min(radius, 1));
            case "cube2" -> cube(level, center, Math.min(radius, 2));
            case "cube3" -> cube(level, center, Math.min(radius, 3));
            case "vein" -> vein(level, center, block, radius);
            default -> List.of();
        };
    }

    private static List<BlockPos> cube(ServerLevel level, BlockPos anchor, int radius) {
        var result = new ArrayList<BlockPos>();
        for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-radius, -radius, -radius),
                anchor.offset(radius, radius, radius))) {
            if (loadedChunk(level, pos) != null) {
                result.add(pos.immutable());
            }
        }
        result.sort(nearestFirst(anchor));
        return List.copyOf(result);
    }

    private static List<BlockPos> vein(ServerLevel level, BlockPos anchor, Block block, int radius) {
        var order = nearestFirst(anchor);
        var pending = new PriorityQueue<>(order);
        var visited = new HashSet<BlockPos>();
        var result = new ArrayList<BlockPos>();
        pending.add(anchor);
        visited.add(anchor);
        while (!pending.isEmpty() && result.size() < MAX_VEIN_BLOCKS) {
            var pos = pending.remove();
            var chunk = loadedChunk(level, pos);
            if (chunk == null || !chunk.getBlockState(pos).is(block)) {
                continue;
            }
            result.add(pos);
            for (Direction direction : Direction.values()) {
                var adjacent = pos.relative(direction);
                if (withinRadius(anchor, adjacent, radius) && visited.add(adjacent)) {
                    pending.add(adjacent);
                }
            }
        }
        // A path around a gap can reach a nearby coordinate after a more distant one.
        result.sort(order);
        return List.copyOf(result);
    }

    private static boolean withinRadius(BlockPos anchor, BlockPos pos, int radius) {
        return Math.abs(pos.getX() - anchor.getX()) <= radius && Math.abs(pos.getY() - anchor.getY()) <= radius
                && Math.abs(pos.getZ() - anchor.getZ()) <= radius;
    }

    private static Comparator<BlockPos> nearestFirst(BlockPos anchor) {
        // Use the tie order of BlockPos.betweenClosed.
        return Comparator.<BlockPos>comparingDouble(anchor::distSqr)
                .thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX);
    }

    private static @Nullable LevelChunk loadedChunk(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) ? level.getChunkSource().getChunkNow(
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) : null;
    }
}
