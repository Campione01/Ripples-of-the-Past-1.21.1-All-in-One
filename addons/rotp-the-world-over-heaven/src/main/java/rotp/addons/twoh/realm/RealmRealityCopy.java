package rotp.addons.twoh.realm;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.TwohRealm.CopySettings;
import rotp.addons.twoh.net.RealmFxPayload.CopyFrame;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;

public final class RealmRealityCopy {
    private static final int COPY_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final int LIGHT_SPACING = 6;
    private static final TicketType<UUID> COPY_PREPARATION =
            TicketType.create("rotp_twoh_copy_preparation", UUID::compareTo);
    private static final TagKey<Block> PORTALS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("c", "portals"));
    private static final TagKey<Block> EXCLUDED = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("rotp_twoh", "realm_copy_excluded"));
    private static final Map<ServerLevel, Long2ObjectOpenHashMap<BlockState>> MARKED = new IdentityHashMap<>();
    private static final Map<ServerLevel, LongOpenHashSet> REPLACED = new IdentityHashMap<>();
    private static final ThreadLocal<ServerLevel> COPYING = new ThreadLocal<>();

    private RealmRealityCopy() {}

    public static boolean isWritingCopy(Level level) {
        return COPYING.get() == level;
    }

    static Shape shape(ServerLevel origin, BlockPos source, ServerLevel realm, int arenaY, int arenaRadius,
            CopySettings settings, long edgeSeed) {
        int radius = Math.min(settings.radius() == 0 ? CopySettings.DEFAULT.radius() : settings.radius(), arenaRadius);
        int depth = Math.min(settings.depth(), Math.min(source.getY() - origin.getMinBuildHeight(),
                arenaY - realm.getMinBuildHeight()));
        int height = Math.min(settings.height(), Math.min(origin.getMaxBuildHeight() - 1 - source.getY(),
                realm.getMaxBuildHeight() - 1 - arenaY));
        return new Shape(radius, Math.max(0, depth), Math.max(0, height), edgeSeed);
    }

    public static boolean isCopied(ServerLevel level, BlockPos pos) {
        return marked(level, pos) != null || RealmService.isRecoveringCopy(level, pos);
    }

    public static boolean isCopied(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState copied = marked(level, pos);
        return (copied != null && copied.getBlock() == state.getBlock()) || RealmService.isRecoveringCopy(level, pos);
    }

    /** The block that came here with the copy of a place; null for any other one, and for all of them after a restart. */
    @Nullable
    static BlockState marked(ServerLevel level, BlockPos pos) {
        var cells = MARKED.get(level);
        return cells == null ? null : cells.get(pos.asLong());
    }

    public static void forgetPlaced(ServerLevel level, BlockPos pos) {
        var cells = MARKED.get(level);
        if (cells != null && cells.remove(pos.asLong()) != null) {
            level.invalidateCapabilities(pos.immutable());
            if (cells.isEmpty()) MARKED.remove(level);
        }
    }

    public static void blockReplaced(ServerLevel level, BlockPos pos, BlockState current) {
        BlockState copied = marked(level, pos);
        if (copied != null && copied.getBlock() != current.getBlock()) {
            REPLACED.computeIfAbsent(level, ignored -> new LongOpenHashSet()).add(pos.asLong());
        }
    }

    static void finishReplacements(ServerLevel level) {
        var changed = REPLACED.remove(level);
        if (changed != null) {
            for (long pos : changed) forgetPlaced(level, BlockPos.of(pos));
        }
    }

    static void forgetServer(MinecraftServer server) {
        MARKED.keySet().removeIf(level -> level.getServer() == server);
        REPLACED.keySet().removeIf(level -> level.getServer() == server);
    }

    static boolean isExcluded(BlockState state) {
        if (state.isAir()) return false;
        return state.is(PORTALS) || state.is(EXCLUDED) || state.getBlock() instanceof Portal
                || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY) || state.is(Blocks.END_PORTAL_FRAME)
                || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.SPAWNER) || state.is(Blocks.TRIAL_SPAWNER)
                || state.is(Blocks.COMMAND_BLOCK) || state.is(Blocks.CHAIN_COMMAND_BLOCK)
                || state.is(Blocks.REPEATING_COMMAND_BLOCK) || state.is(Blocks.STRUCTURE_BLOCK)
                || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.MOVING_PISTON)
                || state.is(Blocks.PISTON_HEAD);
    }

    public record Shape(int radius, int depth, int height, long edgeSeed) {
        static final Codec<Shape> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(1, 256).fieldOf("radius").forGetter(Shape::radius),
                Codec.intRange(0, 4096).fieldOf("depth").forGetter(Shape::depth),
                Codec.intRange(0, 4096).fieldOf("height").forGetter(Shape::height),
                Codec.LONG.optionalFieldOf("edge_seed", 0L).forGetter(Shape::edgeSeed)
        ).apply(instance, Shape::new));

        int layerSize() {
            return layerSize(1);
        }

        private int layerSize(int spacing) {
            int slice = 0;
            int extent = radius / spacing * spacing;
            for (int z = -extent; z <= extent; z += spacing) {
                int width = halfWidth(z) / spacing * spacing;
                for (int x = -width; x <= width; x += spacing) {
                    if (containsColumn(x, z)) slice++;
                }
            }
            return slice;
        }

        int halfWidth(int z) {
            return (int) Math.sqrt(radius * radius - z * z);
        }

        public boolean contains(BlockPos center, BlockPos pos) {
            int x = pos.getX() - center.getX();
            int z = pos.getZ() - center.getZ();
            int y = pos.getY() - center.getY();
            return y >= -depth && y <= height && containsColumn(x, z);
        }

        private boolean containsColumn(int x, int z) {
            long distance = (long) x * x + (long) z * z;
            if (distance > radius * radius) return false;
            if (edgeSeed == 0 || radius <= 4) return true;
            int amplitude = Math.min(4, Math.max(1, radius / 8));
            int inner = radius - amplitude;
            if (distance <= inner * inner) return true;
            long noise = edgeSeed ^ (Math.floorDiv(x, 3) * 0x9e3779b97f4a7c15L)
                    ^ (Math.floorDiv(z, 3) * 0xbf58476d1ce4e5b9L);
            noise = (noise ^ (noise >>> 30)) * 0xbf58476d1ce4e5b9L;
            noise = (noise ^ (noise >>> 27)) * 0x94d049bb133111ebL;
            int edge = radius - (int) Long.remainderUnsigned(noise ^ (noise >>> 31), amplitude + 1);
            return distance <= edge * edge;
        }
    }

    static final class Cursor {
        private final Shape shape;
        private final int spacing;
        private final int extent;
        private int y;
        private int z;
        private int x;
        private int edge;

        Cursor(Shape shape) {
            this(shape, 1);
        }

        private Cursor(Shape shape, int spacing) {
            this.shape = shape;
            this.spacing = spacing;
            extent = shape.radius() / spacing * spacing;
            y = -(shape.depth() / spacing * spacing);
            z = -extent;
            startRow();
            skipOutside();
        }

        void setPosition(BlockPos center, BlockPos.MutableBlockPos pos) {
            pos.setWithOffset(center, x, y, z);
        }

        boolean finished() {
            return y > shape.height();
        }

        int layer() {
            return y;
        }

        void advance() {
            next();
            skipOutside();
        }

        private void skipOutside() {
            while (!finished() && !shape.containsColumn(x, z)) next();
        }

        private void next() {
            x += spacing;
            if (x <= edge) return;
            z += spacing;
            if (z > extent) {
                z = -extent;
                y += spacing;
            }
            startRow();
        }

        private void startRow() {
            edge = shape.halfWidth(z) / spacing * spacing;
            x = -edge;
        }
    }

    static final class Job {
        final ServerLevel sourceLevel;
        final ServerLevel realm;
        final BlockPos sourceCenter;
        final BlockPos arenaCenter;
        final Shape shape;
        final int total;
        final Cursor cursor;
        final Cursor lightCursor;
        private final ChunkLoad sourceLoad;
        private final ChunkLoad destinationLoad;
        int processed;
        int lastLayer;

        Job(ServerLevel sourceLevel, ServerLevel realm, BlockPos sourceCenter, BlockPos arenaCenter, Shape shape, UUID ticket) {
            this.sourceLevel = sourceLevel;
            this.realm = realm;
            this.sourceCenter = sourceCenter;
            this.arenaCenter = arenaCenter;
            this.shape = shape;
            var footprint = footprint(shape, sourceCenter, arenaCenter);
            int lightLayers = shape.depth() / LIGHT_SPACING + shape.height() / LIGHT_SPACING + 1;
            this.total = footprint.columns() * (shape.depth() + shape.height() + 1)
                    + shape.layerSize(LIGHT_SPACING) * lightLayers;
            this.cursor = new Cursor(shape);
            this.lightCursor = new Cursor(shape, LIGHT_SPACING);
            this.lastLayer = -shape.depth();
            this.sourceLoad = new ChunkLoad(sourceLevel, footprint.source(), ticket);
            this.destinationLoad = new ChunkLoad(realm, footprint.destination(), ticket);
        }

        int remaining() {
            return total - processed;
        }

        boolean groundDone() {
            return cursor.layer() > 0;
        }

        boolean geometryDone() {
            return cursor.finished();
        }

        int groundStep(int cellBudget, long deadlineNanos, List<Entity> occupants) {
            return step(cellBudget, deadlineNanos, 0, occupants);
        }

        int buildingStep(int cellBudget, long deadlineNanos, List<Entity> occupants) {
            return step(cellBudget, deadlineNanos, shape.height(), occupants);
        }

        int lightingStep(int cellBudget, long deadlineNanos) {
            if (!geometryDone() || lightCursor.finished() || cellBudget <= 0 || deadlineReached(deadlineNanos)) return 0;
            ServerLevel previous = COPYING.get();
            COPYING.set(realm);
            try {
                BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 12);
                BlockPos.MutableBlockPos source = new BlockPos.MutableBlockPos();
                BlockPos.MutableBlockPos destination = new BlockPos.MutableBlockPos();
                LevelChunk sourceChunk = null;
                LevelChunk destinationChunk = null;
                int completed = 0;
                while (completed < cellBudget && !lightCursor.finished() && !deadlineReached(deadlineNanos)) {
                    lightCursor.setPosition(sourceCenter, source);
                    lightCursor.setPosition(arenaCenter, destination);
                    sourceChunk = loadedChunk(sourceLevel, sourceChunk, source);
                    destinationChunk = loadedChunk(realm, destinationChunk, destination);
                    if (sourceChunk == null || destinationChunk == null) break;
                    if (sourceChunk.getBlockState(source).isAir() && destinationChunk.getBlockState(destination).isAir()) {
                        placeCopied(destinationChunk, destination.immutable(), light);
                    }
                    lightCursor.advance();
                    completed++;
                }
                processed += completed;
                return completed;
            } finally {
                restoreCopyContext(previous);
            }
        }

        boolean chunksReady() {
            return sourceLoad.ready() && destinationLoad.ready();
        }

        MissingChunks missingSourceChunks() {
            return sourceLoad.missing();
        }

        MissingChunks missingDestinationChunks() {
            return destinationLoad.missing();
        }

        void releaseSource() {
            sourceLoad.release();
        }

        void releaseDestination() {
            destinationLoad.release();
        }

        private int step(int cellBudget, long deadlineNanos, int maxLayer, List<Entity> occupants) {
            if (cellBudget <= 0 || geometryDone() || cursor.layer() > maxLayer || deadlineReached(deadlineNanos)) return 0;
            ServerLevel previous = COPYING.get();
            COPYING.set(realm);
            try {
                return copyAvailable(cellBudget, deadlineNanos, maxLayer, occupants);
            } finally {
                restoreCopyContext(previous);
            }
        }

        private int copyAvailable(int cellBudget, long deadlineNanos, int maxLayer, List<Entity> occupants) {
            int completed = 0;
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState floor = TwohRealm.arenaFloor();
            BlockPos.MutableBlockPos source = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos destination = new BlockPos.MutableBlockPos();
            LevelChunk sourceChunk = null;
            LevelChunk destinationChunk = null;
            while (completed < cellBudget && !geometryDone() && cursor.layer() <= maxLayer
                    && !deadlineReached(deadlineNanos)) {
                cursor.setPosition(sourceCenter, source);
                cursor.setPosition(arenaCenter, destination);
                sourceChunk = loadedChunk(sourceLevel, sourceChunk, source);
                destinationChunk = loadedChunk(realm, destinationChunk, destination);
                if (sourceChunk == null || destinationChunk == null) break;
                BlockState state = sourceChunk.getBlockState(source);
                BlockState copied = isExcluded(state) ? air : state;
                BlockState existing = destinationChunk.getBlockState(destination);
                // A player can build in an admitted realm while the copy is still progressing.
                // Keep their placement instead of cloning over it and triggering its removal drops.
                if (existing != copied && (existing.isAir() || (cursor.layer() == -1 && existing == floor))) {
                    BlockPos pos = destination.immutable();
                    if (copied.isAir() || RealmCopyPlacementSafety.makeRoom(realm, pos, copied, occupants)) {
                        placeCopied(destinationChunk, pos, copied);
                    }
                }
                lastLayer = cursor.layer();
                cursor.advance();
                completed++;
            }
            processed += completed;
            return completed;
        }

        private void placeCopied(LevelChunk chunk, BlockPos pos, BlockState state) {
            if (writeBlock(realm, chunk, pos, state) && !state.isAir()) {
                MARKED.computeIfAbsent(realm, ignored -> new Long2ObjectOpenHashMap<>()).put(pos.asLong(), state);
                realm.invalidateCapabilities(pos);
            }
        }

        CopyFrame frame(UUID session, CopyPhase phase, int openedTicks) {
            return new CopyFrame(session, sourceLevel.dimension().location(), sourceCenter, arenaCenter, shape.radius(),
                    shape.depth(), shape.height(), processed, total, phase, shape.edgeSeed(), openedTicks, lastLayer);
        }
    }

    private record Footprint(int columns, long[] source, long[] destination) {}

    private static Footprint footprint(Shape shape, BlockPos source, BlockPos destination) {
        var sourceChunks = new LongOpenHashSet();
        var destinationChunks = new LongOpenHashSet();
        int columns = 0;
        int radius = shape.radius();
        for (int z = -radius; z <= radius; z++) {
            int width = shape.halfWidth(z);
            for (int x = -width; x <= width; x++) {
                if (!shape.containsColumn(x, z)) continue;
                sourceChunks.add(ChunkPos.asLong((source.getX() + x) >> 4, (source.getZ() + z) >> 4));
                destinationChunks.add(ChunkPos.asLong((destination.getX() + x) >> 4, (destination.getZ() + z) >> 4));
                columns++;
            }
        }
        return new Footprint(columns, sourceChunks.toLongArray(), destinationChunks.toLongArray());
    }

    record MissingChunks(int required, int count, ChunkPos first, String status) {}

    private static final class ChunkLoad {
        private final ServerLevel level;
        private final long[] chunks;
        private final UUID ticket;
        private boolean held = true;

        private ChunkLoad(ServerLevel level, long[] chunks, UUID ticket) {
            this.level = level;
            this.chunks = chunks;
            this.ticket = ticket;
            // Copying needs full chunk data rather than entity ticking in a surrounding square.
            for (long chunk : chunks) level.getChunkSource().addRegionTicket(COPY_PREPARATION, new ChunkPos(chunk), 0, ticket);
        }

        private boolean ready() {
            for (long chunk : chunks) {
                if (level.getChunkSource().getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) == null) return false;
            }
            return true;
        }

        private MissingChunks missing() {
            int count = 0;
            ChunkPos first = null;
            var cache = level.getChunkSource();
            for (long chunk : chunks) {
                if (cache.getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) != null) continue;
                count++;
                if (first == null) first = new ChunkPos(chunk);
            }
            return new MissingChunks(chunks.length, count, first,
                    first == null ? "-" : cache.getChunkDebugData(first).replace('\n', '/'));
        }

        private void release() {
            if (!held) return;
            held = false;
            for (long chunk : chunks) level.getChunkSource().removeRegionTicket(COPY_PREPARATION, new ChunkPos(chunk), 0, ticket);
        }
    }

    static int restoreFloor(ServerLevel realm, BlockPos center, Cursor cursor, int cellBudget, long deadlineNanos) {
        BlockState floor = TwohRealm.arenaFloor();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        LevelChunk chunk = null;
        int completed = 0;
        while (completed < cellBudget && !cursor.finished() && !deadlineReached(deadlineNanos)) {
            cursor.setPosition(center, pos);
            chunk = loadedChunk(realm, chunk, pos);
            if (chunk == null) break;
            BlockState restored = cursor.layer() == -1 ? floor : air;
            if (chunk.getBlockState(pos) != restored) writeBlock(realm, chunk, pos.immutable(), restored);
            forgetPlaced(realm, pos);
            cursor.advance();
            completed++;
        }
        return completed;
    }

    private static LevelChunk loadedChunk(ServerLevel level, LevelChunk cached, BlockPos pos) {
        int x = pos.getX() >> 4;
        int z = pos.getZ() >> 4;
        return cached != null && cached.getPos().x == x && cached.getPos().z == z
                ? cached : level.getChunkSource().getChunkNow(x, z);
    }

    private static boolean writeBlock(ServerLevel realm, LevelChunk chunk, BlockPos pos, BlockState state) {
        if (realm.captureBlockSnapshots || realm.isDebug() || realm.isOutsideBuildHeight(pos)) {
            return realm.setBlock(pos, state, COPY_FLAGS);
        }
        // The chunk updates heightmaps, lighting and default block entities. Notify clients through NeoForge's native path.
        BlockState previous = chunk.setBlockState(pos, state, false);
        if (previous == null) return false;
        realm.markAndNotifyBlock(pos, chunk, previous, state, COPY_FLAGS, 0);
        blockReplaced(realm, pos, state);
        return true;
    }

    private static void restoreCopyContext(ServerLevel previous) {
        if (previous == null) COPYING.remove();
        else COPYING.set(previous);
    }

    private static boolean deadlineReached(long deadlineNanos) {
        return System.nanoTime() - deadlineNanos >= 0;
    }
}
