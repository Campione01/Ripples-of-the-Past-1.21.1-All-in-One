package rotp.addons.bdth.room;

import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.addons.bdth.ghost.GhostObjectType;

public final class GhostRoomBuilder {
    public static final int SIZE_XZ = 17;
    public static final int SIZE_Y = 9;
    public static final long RESTOCK_PERIOD = 24000L;
    private static final int EXIT_X = 8;
    static final List<Placement> LAYOUT = List.of(
            new Placement(GhostObjectType.PIANO, 4.5, 1.0, 8.5, 270.0F),
            new Placement(GhostObjectType.PIANO_BENCH, 6.6, 1.0, 8.5, 90.0F),
            new Placement(GhostObjectType.BOOKSHELF, 15.4, 1.0, 5.0, 90.0F),
            new Placement(GhostObjectType.BOOKSHELF, 15.4, 1.0, 11.5, 90.0F),
            new Placement(GhostObjectType.ARMCHAIR, 10.5, 1.0, 13.0, 200.0F),
            new Placement(GhostObjectType.LAMP, 2.0, 1.0, 13.5, 0.0F),
            new Placement(GhostObjectType.PAINTING, 1.15, 2.6, 5.0, 270.0F),
            new Placement(GhostObjectType.PAINTING, 4.5, 2.6, 1.15, 0.0F),
            new Placement(GhostObjectType.PAINTING, 12.5, 2.6, 1.15, 0.0F),
            new Placement(GhostObjectType.DESK, 13.0, 1.0, 3.2, 0.0F),
            new Placement(GhostObjectType.COMPUTER, 13.0, 1.76, 3.2, 0.0F),
            new Placement(GhostObjectType.CHOCOLATE, 11.9, 1.76, 3.2, 20.0F),
            new Placement(GhostObjectType.JUICE, 14.1, 1.76, 3.2, 0.0F),
            new Placement(GhostObjectType.BOOK, 12.0, 1.0, 5.5, 45.0F),
            new Placement(GhostObjectType.PISTOL, 10.5, 1.45, 13.0, 90.0F));

    private GhostRoomBuilder() {}

    public static AABB getBounds(BlockPos origin) {
        return new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + SIZE_XZ, origin.getY() + SIZE_Y, origin.getZ() + SIZE_XZ);
    }

    public static Vec3 getEntryPos(BlockPos origin) {
        return new Vec3(origin.getX() + EXIT_X + 0.5, origin.getY() + 1, origin.getZ() + 2.0);
    }

    public static float getEntryYaw() {
        return Direction.SOUTH.toYRot();
    }

    static void buildIfNeeded(ServerLevel level, GhostRoomWorldData.Room room, UUID owner) {
        if (!room.isBuilt()) {
            build(level, room.getOrigin(), owner);
            room.setBuilt();
            room.setLastRestock(level.getGameTime());
        }
    }

    public static void build(ServerLevel level, BlockPos origin, UUID owner) {
        BlockState wall = BdthAddon.GHOST_WALL.get().defaultBlockState();
        BlockState floorA = BdthAddon.GHOST_FLOOR_A.get().defaultBlockState();
        BlockState floorB = BdthAddon.GHOST_FLOOR_B.get().defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < SIZE_XZ; ++x) {
            for (int y = 0; y < SIZE_Y; ++y) {
                for (int z = 0; z < SIZE_XZ; ++z) {
                    boolean shell = x == 0 || z == 0 || y == 0 || x == SIZE_XZ - 1 || z == SIZE_XZ - 1 || y == SIZE_Y - 1;
                    BlockState state = !shell ? Blocks.AIR.defaultBlockState()
                            : y == 0 ? ((x + z) % 2 == 0 ? floorA : floorB) : wall;
                    // The fixed shell shapes need no neighbor reads outside the prepared footprint.
                    level.setBlock(pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z), state,
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        GhostCrackEntity exit = GhostCrackEntity.create(level, owner, origin.offset(EXIT_X, 1, 0), Direction.SOUTH, true);
        level.addFreshEntity(exit);
        for (Placement placement : LAYOUT) {
            spawn(level, origin, placement);
        }
    }

    /** Puts back only the loose objects (food, book, computer, pistol) that are missing from the room. */
    public static int restock(ServerLevel level, BlockPos origin) {
        AABB bounds = getBounds(origin);
        int spawned = 0;
        for (Placement placement : LAYOUT) {
            if (!placement.type.isLooseInRoom()) continue;
            boolean present = !level.getEntitiesOfClass(GhostObjectEntity.class, bounds,
                    entity -> entity.getGhostType() == placement.type).isEmpty();
            if (!present && spawn(level, origin, placement)) {
                ++spawned;
            }
        }
        return spawned;
    }

    private static boolean spawn(ServerLevel level, BlockPos origin, Placement placement) {
        return GhostObjectEntity.spawn(level, new ItemStack(BdthAddon.ghostItem(placement.type)),
                new Vec3(origin.getX() + placement.x, origin.getY() + placement.y, origin.getZ() + placement.z),
                placement.yaw) != null;
    }

    record Placement(GhostObjectType type, double x, double y, double z, float yaw) {}
}
