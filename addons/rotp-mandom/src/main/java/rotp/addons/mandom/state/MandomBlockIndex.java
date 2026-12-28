package rotp.addons.mandom.state;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import rotp.addons.mandom.mixin.BrewingProgressAccess;
import rotp.addons.mandom.mixin.CampfireProgressAccess;
import rotp.addons.mandom.mixin.ChunkTickersAccess;
import rotp.addons.mandom.mixin.FurnaceProgressAccess;
import rotp.addons.mandom.mixin.HopperProgressAccess;

/** One journal's block positions. Never retain the live chunks, block entities or level. */
final class MandomBlockIndex {
    /** Looks at one block entity. */
    @FunctionalInterface
    interface Visitor {
        /**
         * @param block    null if there is none there any more
         * @param reported whether something said that it changed, or it was not known yet
         * @return whether a look at it costs much, so that one is not worth it in every tick
         */
        boolean look(BlockPos pos, @Nullable BlockEntity block, boolean reported);
    }

    private final Map<Long, Bucket> chunks = new HashMap<>();
    private final Set<Bucket> active = new LinkedHashSet<>();
    private final Set<BlockPos> unloaded = new HashSet<>();
    private boolean seeded;

    private static final class Bucket {
        private final long key;
        private final Set<BlockPos> known = new HashSet<>();
        private final Map<BlockPos, Ticker> ticking = new HashMap<>();
        private Set<BlockPos> dirty = new HashSet<>();

        private Bucket(long key) {
            this.key = key;
        }
    }

    void dirty(BlockPos pos) {
        Bucket bucket = chunks.computeIfAbsent(ChunkPos.asLong(pos), Bucket::new);
        bucket.dirty.add(pos.immutable());
        active.add(bucket);
    }

    void chunkLoaded(LevelChunk chunk, boolean loaded) {
        if (loaded) {
            chunk.getBlockEntities().keySet().forEach(this::dirty);
        }
        else {
            Bucket bucket = chunks.remove(chunk.getPos().toLong());
            if (bucket != null) {
                active.remove(bucket);
                unloaded.addAll(bucket.known);
            }
        }
    }

    void clear() {
        chunks.clear();
        active.clear();
        unloaded.clear();
        seeded = false;
    }

    /**
     * Looks at every block entity that may hold something else than at the last look.
     *
     * @param settle whether each ticking one near the centers is looked at, however much it costs: before a cast
     */
    void flush(ServerLevel level, long tick, boolean settle, List<Vec3> centers, Visitor visit, Consumer<BlockPos> unload) {
        if (!seeded) {
            for (var holder : level.getChunkSource().chunkMap.getChunks()) {
                var result = holder.getFullChunkFuture().getNow(null);
                LevelChunk chunk = result == null ? null : result.orElse(null);
                if (chunk != null) chunkLoaded(chunk, true);
            }
            seeded = true;
        }
        // Even a same-tick reload must end the old holder's participation before sampling the new one.
        unloaded.forEach(unload);
        unloaded.clear();
        for (Bucket bucket : List.copyOf(active)) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(bucket.key), ChunkPos.getZ(bucket.key));
            // A chunk can leave the visible map before its unload callback. Absence here is not a deletion.
            if (chunk == null) continue;

            Map<BlockPos, BlockEntity> live = chunk.getBlockEntities();
            // A save callback can itself mark a position dirty. Leave those notifications for the next flush.
            Set<BlockPos> dirty = bucket.dirty;
            if (dirty.isEmpty()) dirty = Set.of();
            else bucket.dirty = new HashSet<>();
            visitTickers(bucket, live, dirty, tick, settle, centers, visit);
            for (BlockPos pos : dirty) {
                BlockEntity block = live.get(pos);
                if (block == null || block.isRemoved()) {
                    bucket.known.remove(pos);
                    bucket.ticking.remove(pos);
                    visit.look(pos, null, true);
                    continue;
                }
                bucket.known.add(pos);
                boolean costly = visit.look(pos, block, true);
                if (((ChunkTickersAccess) chunk).rotpMandom$tickers().containsKey(pos)) {
                    Ticker ticker = bucket.ticking.computeIfAbsent(pos, Ticker::new);
                    ticker.sample(block, tick);
                    ticker.costly = costly;
                }
                else {
                    bucket.ticking.remove(pos);
                }
            }
            if (bucket.dirty.isEmpty() && bucket.ticking.isEmpty()) {
                active.remove(bucket);
                if (bucket.known.isEmpty()) chunks.remove(bucket.key, bucket);
            }
        }
    }

    private static void visitTickers(Bucket bucket, Map<BlockPos, BlockEntity> live, Set<BlockPos> dirty,
            long tick, boolean settle, List<Vec3> centers, Visitor visit) {
        var entries = bucket.ticking.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            BlockPos pos = entry.getKey();
            if (dirty.contains(pos)) continue;
            BlockEntity block = live.get(pos);
            if (block == null || block.isRemoved()) {
                entries.remove();
                bucket.known.remove(pos);
                visit.look(pos, null, true);
                continue;
            }
            Ticker ticker = entry.getValue();
            boolean changed = ticker.sample(block, tick);
            boolean due = settle || !ticker.costly || isCheckpoint(pos, tick);
            if (due && (changed || MandomLevelHistory.nearby(ticker.center, centers))) {
                ticker.costly = visit.look(pos, block, false);
            }
        }
    }

    private static boolean isCheckpoint(BlockPos pos, long tick) {
        return Math.floorMod(tick + pos.hashCode(), MandomLevelHistory.CHECKPOINT_TICKS) == 0;
    }

    // These vanilla counters can change between inventory notifications. Compare exact values, including
    // each campfire slot, so distant machines only need a full save when their persisted state changes.
    private static final class Ticker {
        private final Vec3 center;
        private int first;
        private int second;
        private int third;
        private int[] cookingProgress;
        private int[] cookingTime;
        private boolean costly;

        private Ticker(BlockPos pos) {
            center = Vec3.atCenterOf(pos);
        }

        private boolean sample(BlockEntity block, long tick) {
            BlockEntityType<?> type = block.getType();
            if ((type == BlockEntityType.FURNACE || type == BlockEntityType.BLAST_FURNACE || type == BlockEntityType.SMOKER)
                    && block instanceof FurnaceProgressAccess furnace) {
                return update(furnace.rotpMandom$litTime(), furnace.rotpMandom$cookingProgress(),
                        furnace.rotpMandom$cookingTotalTime());
            }
            if (type == BlockEntityType.HOPPER && block instanceof HopperProgressAccess hopper) {
                return update(hopper.rotpMandom$cooldownTime(), 0, 0);
            }
            if (type == BlockEntityType.BREWING_STAND && block instanceof BrewingProgressAccess stand) {
                return update(stand.rotpMandom$brewTime(), stand.rotpMandom$fuel(), 0);
            }
            if (type == BlockEntityType.CAMPFIRE && block instanceof CampfireProgressAccess campfire) {
                int[] progress = campfire.rotpMandom$cookingProgress();
                int[] time = campfire.rotpMandom$cookingTime();
                if (Arrays.equals(cookingProgress, progress) && Arrays.equals(cookingTime, time)) return false;
                cookingProgress = progress.clone();
                cookingTime = time.clone();
                return true;
            }
            return isCheckpoint(block.getBlockPos(), tick);
        }

        private boolean update(int a, int b, int c) {
            if (first == a && second == b && third == c) return false;
            first = a;
            second = b;
            third = c;
            return true;
        }
    }
}
