package rotp.addons.d4c.travel;

import java.util.Comparator;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

final class D4CTravelChunks implements AutoCloseable {
    private static final TicketType<UUID> TICKET =
            TicketType.create("rotp_d4c_travel", Comparator.<UUID>naturalOrder());

    private final UUID id = UUID.randomUUID();
    private Set<Position> held = Set.of();

    void hold(Set<Position> positions) {
        if (held.equals(positions)) {
            return;
        }
        for (Position position : positions) {
            if (!held.contains(position)) {
                position.level().getChunkSource().addRegionTicket(TICKET, position.chunk(), 0, id);
            }
        }
        for (Position position : held) {
            if (!positions.contains(position)) {
                release(position);
            }
        }
        held = positions;
    }

    private void release(Position position) {
        position.level().getChunkSource().removeRegionTicket(TICKET, position.chunk(), 0, id);
    }

    @Override
    public void close() {
        held.forEach(this::release);
        held = Set.of();
    }

    static boolean ready(Set<Position> positions) {
        for (Position position : positions) {
            if (loaded(position.level(), position.chunk().x, position.chunk().z) == null
                    || position.needsEntities() && !position.level().areEntitiesLoaded(position.chunk().toLong())) {
                return false;
            }
        }
        return true;
    }

    static LevelChunk loaded(ServerLevel level, int x, int z) {
        return level.getChunkSource().getChunkNow(x, z);
    }

    static boolean available(ServerLevel level) {
        return level.getServer().getLevel(level.dimension()) == level;
    }

    static void addSquare(Set<Position> positions, ServerLevel level, ChunkPos center, int radius) {
        for (int x = center.x - radius; x <= center.x + radius; x++) {
            for (int z = center.z - radius; z <= center.z + radius; z++) {
                positions.add(new Position(level, new ChunkPos(x, z)));
            }
        }
    }

    static void addBox(Set<Position> positions, ServerLevel level, BlockPos center, int margin) {
        addBox(positions, level, center, margin, false);
    }

    static void addBox(Set<Position> positions, ServerLevel level, BlockPos center, int margin, boolean needsEntities) {
        for (int x = (center.getX() - margin) >> 4; x <= (center.getX() + margin) >> 4; x++) {
            for (int z = (center.getZ() - margin) >> 4; z <= (center.getZ() + margin) >> 4; z++) {
                positions.add(new Position(level, new ChunkPos(x, z), needsEntities));
            }
        }
    }

    record Position(ServerLevel level, ChunkPos chunk, boolean needsEntities) {
        Position(ServerLevel level, ChunkPos chunk) {
            this(level, chunk, false);
        }
    }
}
