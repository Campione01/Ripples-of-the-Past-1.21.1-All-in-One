package rotp.addons.anubis.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

/**
 * Where a ruin stands and which way it looks. Whatever is said about its inside is said in the ruin's own blocks: x to the east, z to
 * the south, the entrance in the north, height 0 the lowest free block of the chamber. The structure file has the same axes and lies
 * one block deeper, for the plates of the floor.
 *
 * @param origin the world's block for the ruin's (0, 0, 0)
 * @param turn how the whole ruin is turned
 */
record RuinSite(BlockPos origin, Rotation turn) {
    static final int WIDTH_BLOCKS = 11;
    static final int LENGTH_BLOCKS = 15;
    /** The first free height of the desert around: the ruin lies three blocks deep. */
    static final int SURFACE_Y = 3;
    private static final BlockPos MIDDLE = new BlockPos(5, SURFACE_Y, 7);

    /** The stone that carries the leaning sword on its upper edge. */
    static final BlockPos REST = new BlockPos(6, 0, 10);
    /** The end of the scabbard, in the sand before the rest; its mouth lies on the edge, 1.08 blocks higher. */
    static final Vec3 BLADE_END = new Vec3(6.94, 0, 9.60);
    /** The direction from that end to the mouth, as a yaw. The slope is 58.7 degrees from the level. */
    static final float BLADE_LEANS_TO_DEGREES = 54.7F;
    /** The ruby in the leaning sword's guard. */
    static final Vec3 RUBY = new Vec3(6.38, 1.12, 9.97);

    /** A ruin whose middle is at this first free block of the desert's surface. */
    static RuinSite around(BlockPos surface, Rotation turn) {
        return new RuinSite(surface.subtract(turned(MIDDLE, turn)), turn);
    }

    BlockPos toWorld(BlockPos inRuin) {
        return turned(inRuin, turn).offset(origin);
    }

    BlockPos toWorld(int x, int y, int z) {
        return toWorld(new BlockPos(x, y, z));
    }

    Vec3 toWorld(Vec3 inRuin) {
        return StructureTemplate.transform(inRuin, Mirror.NONE, turn, BlockPos.ZERO).add(Vec3.atLowerCornerOf(origin));
    }

    float yawInWorld(float yawInRuinDegrees) {
        return yawInRuinDegrees + turnDegrees();
    }

    /** Clockwise as seen from above, as yaws count. */
    float turnDegrees() {
        return turn.ordinal() * 90F;
    }

    BlockPos toRuin(BlockPos inWorld) {
        Rotation back = switch (turn) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> turn;
        };
        return turned(inWorld.subtract(origin), back);
    }

    private static BlockPos turned(BlockPos position, Rotation turn) {
        return StructureTemplate.transform(position, Mirror.NONE, turn, BlockPos.ZERO);
    }
}
