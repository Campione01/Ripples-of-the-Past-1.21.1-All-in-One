package rotp.addons.madeinheaven.flight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import rotp.core.api.world.FlightChunkDemand;
import rotp.core.api.world.FlightChunkDemand.ChunkRequirement;

/** The one landing region held by a flight, including the server-side proof for touchdown. */
final class FlightChunkLanding implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int TICKET_DISTANCE = 3;
    private static final int PREPARED_RADIUS = 1;
    private static final int MAX_REQUESTS = 2;
    private static final int SURFACE_SEARCH_DEPTH = 16;
    private static final double PROJECT_TICKS = 6.0;
    private static final double MAX_PROJECTION = 96.0;
    private static final double SEARCH_RADIUS = 8.0;
    private static final double EPSILON = 1.0E-7;
    private static final Map<MinecraftServer, Integer> ACTIVE_REQUESTS = new ConcurrentHashMap<>();
    static final TicketType<TicketKey> TICKET = TicketType.create("rotp_mih_flight_landing",
            Comparator.comparing(TicketKey::player).thenComparingLong(TicketKey::session), 140);

    private final ServerPlayer player;
    private final ServerLevel level;
    private final Vec3 projected;
    private final Vec3 aim;
    private final ChunkPos center;
    private final TicketKey key;
    private final List<BlockPos> columns;
    private boolean requested;
    private boolean closed;
    @Nullable private Vec3 ready;

    FlightChunkLanding(ServerPlayer player, Vec3 projected, Vec3 displacement, long sessionId) {
        this.player = player;
        level = player.serverLevel();
        this.projected = projected;
        double speed = displacement.horizontalDistance();
        double ticks = speed >= 6.0 ? Math.min(PROJECT_TICKS, MAX_PROJECTION / speed) : 0.0;
        aim = projected.add(displacement.x * ticks, 0.0, displacement.z * ticks);
        center = new ChunkPos(BlockPos.containing(aim));
        key = new TicketKey(player.getUUID(), sessionId);
        columns = landingColumns();
    }

    static boolean allowsSegment(ServerLevel level, Vec3 from, Vec3 to) {
        return FlightChunkDemand.allowsSegment(level, from, to);
    }

    boolean request() {
        if (closed) {
            return false;
        }
        if (requested) {
            return true;
        }
        MinecraftServer server = level.getServer();
        int active = ACTIVE_REQUESTS.getOrDefault(server, 0);
        if (active >= MAX_REQUESTS || !validTarget()) {
            return false;
        }
        level.getChunkSource().addRegionTicket(TICKET, center, TICKET_DISTANCE, key);
        ACTIVE_REQUESTS.put(server, active + 1);
        requested = true;
        LOGGER.debug("Made in Heaven landing ticket created at server tick {} for {} in {} at {}",
                server.getTickCount(), key, level.dimension().location(), center);
        return true;
    }

    private boolean validTarget() {
        return player.serverLevel() == level && !player.isRemoved() && level.getWorldBorder().isWithinBounds(aim)
                && Level.isInSpawnableBounds(BlockPos.containing(aim)) && allowsSegment(level, projected, aim);
    }

    @Nullable
    Vec3 readyPosition() {
        ready = null;
        if (!requested || closed || !validTarget() || !FlightChunkDemand.landingReady(level, center, TICKET_DISTANCE)) {
            return null;
        }
        PreparedChunks prepared = preparedChunks();
        if (prepared == null) {
            return null;
        }
        for (BlockPos column : columns) {
            try {
                Vec3 destination = surface(prepared, column);
                if (destination != null && safe(prepared, destination) && allowsSegment(level, aim, destination)) {
                    ready = destination;
                    return ready;
                }
            }
            catch (OutsidePreparedArea ignored) {
                // A shape can query nearby blocks. Its undecidable surface is ineligible.
            }
        }
        return null;
    }

    private List<BlockPos> landingColumns() {
        List<BlockPos> candidates = new ArrayList<>();
        for (int x = center.getMinBlockX(); x <= center.getMaxBlockX(); x++) {
            for (int z = center.getMinBlockZ(); z <= center.getMaxBlockZ(); z++) {
                BlockPos column = new BlockPos(x, 0, z);
                if (distanceFromAim(column) <= SEARCH_RADIUS * SEARCH_RADIUS) {
                    candidates.add(column);
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(this::distanceFromAim));
        return List.copyOf(candidates);
    }

    private double distanceFromAim(BlockPos column) {
        return Mth.square(column.getX() + 0.5 - aim.x) + Mth.square(column.getZ() + 0.5 - aim.z);
    }

    @Nullable
    private PreparedChunks preparedChunks() {
        Long2ObjectMap<LevelChunk> chunks = new Long2ObjectOpenHashMap<>();
        for (int x = center.x - PREPARED_RADIUS; x <= center.x + PREPARED_RADIUS; x++) {
            for (int z = center.z - PREPARED_RADIUS; z <= center.z + PREPARED_RADIUS; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                LevelChunk chunk = FlightChunkDemand.chunkToSend(level, pos);
                if (chunk == null) {
                    return null;
                }
                chunks.put(pos.toLong(), chunk);
            }
        }
        return new PreparedChunks(level, chunks);
    }

    @Nullable
    private Vec3 surface(PreparedChunks prepared, BlockPos column) {
        int x = column.getX();
        int z = column.getZ();
        int heightHint = prepared.surfaceY(x, z);
        int lowest = Math.max(level.getMinBuildHeight(), heightHint - SURFACE_SEARCH_DEPTH);
        CollisionContext context = CollisionContext.of(player);
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int y = heightHint; y >= lowest; y--) {
            position.set(x, y, z);
            BlockState state = prepared.getBlockState(position);
            if (hazardous(prepared, position, state)) {
                return null;
            }
            VoxelShape shape = state.getCollisionShape(prepared, position, context);
            if (!shape.isEmpty()) {
                double top = shape.max(Direction.Axis.Y);
                VoxelShape support = Shapes.box(0.45, top - 0.01, 0.45, 0.55, top, 0.55);
                return Shapes.joinIsNotEmpty(support, shape, BooleanOp.ONLY_FIRST)
                        ? null : new Vec3(x + 0.5, y + top, z + 0.5);
            }
        }
        return null;
    }

    private boolean safe(PreparedChunks prepared, Vec3 destination) {
        AABB box = standingBox(destination);
        List<ChunkPos> touched = coveredChunks(box);
        if (touched.isEmpty() || !level.getWorldBorder().isWithinBounds(box)) {
            return false;
        }
        for (ChunkPos chunk : touched) {
            if (!FlightChunkDemand.statusReady(level, new ChunkRequirement(chunk, ChunkStatus.FULL, FullChunkStatus.ENTITY_TICKING))) {
                return false;
            }
        }
        if (!level.getEntities(player, box, entity -> !entity.isSpectator()
                && (entity.isPickable() || player.canCollideWith(entity))).isEmpty()) {
            return false;
        }

        int maxX = Mth.floor(box.maxX - EPSILON);
        int maxZ = Mth.floor(box.maxZ - EPSILON);
        int maxY = Mth.floor(box.maxY - EPSILON);
        double approachTop = box.maxY;
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(box.minX + EPSILON); x <= maxX; x++) {
            for (int z = Mth.floor(box.minZ + EPSILON); z <= maxZ; z++) {
                approachTop = Math.max(approachTop, prepared.surfaceY(x, z) + 2.0);
                for (int y = Mth.floor(box.minY - EPSILON); y <= maxY; y++) {
                    position.set(x, y, z);
                    if (hazardous(prepared, position, prepared.getBlockState(position))) {
                        return false;
                    }
                }
            }
        }
        AABB approach = new AABB(box.minX, box.minY + EPSILON, box.minZ, box.maxX, approachTop, box.maxZ);
        return prepared.noBlockCollision(player, approach);
    }

    private static boolean hazardous(PreparedChunks prepared, BlockPos pos, BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (!state.getFluidState().isEmpty() || NodeEvaluator.isBurningBlock(state) || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POINTED_DRIPSTONE) || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL)
                || state.is(Blocks.END_GATEWAY)) {
            return true;
        }
        PathType declared = state.getBlockPathType(prepared, pos, null);
        return declared == PathType.DAMAGE_FIRE || declared == PathType.DAMAGE_OTHER || declared == PathType.DAMAGE_CAUTIOUS
                || declared == PathType.DANGER_FIRE || declared == PathType.DANGER_OTHER || declared == PathType.LAVA
                || declared == PathType.WATER || declared == PathType.POWDER_SNOW;
    }

    List<ChunkPos> requiredChunks(Vec3 destination) {
        return coveredChunks(standingBox(destination));
    }

    private AABB standingBox(Vec3 destination) {
        AABB arrival = player.getDimensions(player.getPose()).makeBoundingBox(destination);
        return arrival.minmax(player.getDimensions(Pose.STANDING).makeBoundingBox(destination));
    }

    private List<ChunkPos> coveredChunks(AABB box) {
        // BlockCollisions checks neighbors for shapes extending beyond a block.
        AABB bounds = box.inflate(1.0 + EPSILON, 0.0, 1.0 + EPSILON);
        int minX = SectionPos.blockToSectionCoord(Mth.floor(bounds.minX));
        int minZ = SectionPos.blockToSectionCoord(Mth.floor(bounds.minZ));
        int maxX = SectionPos.blockToSectionCoord(Mth.floor(bounds.maxX));
        int maxZ = SectionPos.blockToSectionCoord(Mth.floor(bounds.maxZ));
        if (center.getChessboardDistance(minX, minZ) > PREPARED_RADIUS
                || center.getChessboardDistance(maxX, maxZ) > PREPARED_RADIUS) {
            return List.of();
        }
        List<ChunkPos> chunks = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                chunks.add(new ChunkPos(x, z));
            }
        }
        return List.copyOf(chunks);
    }

    boolean normalSourceReady(ServerPlayer player) {
        return player == this.player && player.serverLevel() == level && ready != null && player.chunkPosition().equals(center)
                && FlightChunkDemand.hasNormalPlayerSource(player, requiredChunks(ready));
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            if (requested) {
                level.getChunkSource().removeRegionTicket(TICKET, center, TICKET_DISTANCE, key);
                ACTIVE_REQUESTS.computeIfPresent(level.getServer(), (server, active) -> active == 1 ? null : active - 1);
                LOGGER.debug("Made in Heaven landing ticket released at server tick {} for {} in {} at {}",
                        level.getServer().getTickCount(), key, level.dimension().location(), center);
            }
        }
    }

    record TicketKey(UUID player, long session) {}

    private record PreparedChunks(ServerLevel level, Long2ObjectMap<LevelChunk> chunks) implements CollisionGetter {
        @Override
        public LevelChunk getChunkForCollisions(int x, int z) {
            LevelChunk chunk = chunks.get(ChunkPos.asLong(x, z));
            if (chunk == null) {
                throw OutsidePreparedArea.INSTANCE;
            }
            return chunk;
        }

        private LevelChunk chunkAt(int x, int z) {
            return getChunkForCollisions(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        }

        int surfaceY(int x, int z) {
            return chunkAt(x, z).getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return chunkAt(pos.getX(), pos.getZ()).getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        @Nullable
        public BlockEntity getBlockEntity(BlockPos pos) {
            return chunkAt(pos.getX(), pos.getZ()).getBlockEntities().get(pos);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }

        @Override
        public WorldBorder getWorldBorder() {
            return level.getWorldBorder();
        }

        @Override
        public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
            return level.getEntityCollisions(entity, box);
        }
    }

    private static final class OutsidePreparedArea extends RuntimeException {
        private static final OutsidePreparedArea INSTANCE = new OutsidePreparedArea();

        private OutsidePreparedArea() {
            super(null, null, false, false);
        }
    }
}
