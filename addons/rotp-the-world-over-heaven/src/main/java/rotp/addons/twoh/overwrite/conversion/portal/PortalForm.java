package rotp.addons.twoh.overwrite.conversion.portal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * What a being is while it is a portal: one that walks, or one that stands still and is made of the world's own portal blocks.
 *
 * @param patch a small portal instead of a single block
 */
public record PortalForm(Kind kind, boolean patch) {
    /** The two portals of the game, and how many blocks wide, high and deep a small one is. */
    public enum Kind {
        NETHER(Blocks.NETHER_PORTAL, 2, 3, 1),
        END(Blocks.END_PORTAL, 3, 1, 3);

        private final Block block;
        private final int width;
        private final int height;
        private final int depth;

        Kind(Block block, int width, int height, int depth) {
            this.block = block;
            this.width = width;
            this.height = height;
            this.depth = depth;
        }

        /** The portal this block is, or null. */
        @Nullable
        public static Kind of(Block block) {
            return Arrays.stream(values()).filter(kind -> kind.block == block).findFirst().orElse(null);
        }

        /** The block whose nature, picture and passage a walking portal of this kind has. */
        public BlockState state() {
            return block.defaultBlockState();
        }

        Portal portal() {
            return (Portal) block;
        }
    }

    /** Blocks across the bearer's view. */
    public int width() {
        return patch ? kind.width : 1;
    }

    public int height() {
        return patch ? kind.height : 1;
    }

    /** Blocks along the bearer's view. */
    public int depth() {
        return patch ? kind.depth : 1;
    }

    /** Where it takes hold of others, as the block does: a nether portal in its whole cell, an end portal in its shape. */
    public PortalSpace space() {
        VoxelShape cell = kind == Kind.END ? kind.state().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) : Shapes.block();
        return new PortalSpace(width() / 2.0, depth() / 2.0, cell.min(Direction.Axis.Y), height() - 1 + cell.max(Direction.Axis.Y));
    }

    /**
     * Where that stands which is to be seen over a walking portal and not in it.
     *
     * @param feet  of its bearer
     * @param above how far over the upper edge of the portal, in blocks
     * @return null if the world has a block there
     */
    @Nullable
    public Vec3 over(BlockGetter level, Vec3 feet, double above) {
        Vec3 point = feet.add(0, space().top() + above, 0);
        BlockPos cell = BlockPos.containing(point);
        return level.getBlockState(cell).getCollisionShape(level, cell).isEmpty() ? point : null;
    }

    /** The middle of each of its blocks, for a bearer at these feet, turned by this yaw in degrees. */
    public List<Vec3> cells(Vec3 feet, float yaw) {
        double cos = Mth.cos(yaw * Mth.DEG_TO_RAD);
        double sin = Mth.sin(yaw * Mth.DEG_TO_RAD);
        List<Vec3> cells = new ArrayList<>(width() * height() * depth());
        for (int up = 0; up < height(); up++) {
            for (int i = 0; i < width(); i++) {
                for (int j = 0; j < depth(); j++) {
                    double across = i + 0.5 - width() / 2.0;
                    double along = j + 0.5 - depth() / 2.0;
                    cells.add(feet.add(across * cos - along * sin, up + 0.5, across * sin + along * cos));
                }
            }
        }
        return cells;
    }

    /**
     * The ways one that stands still can take its cells around the feet of its being, the best first: that cell as near its middle
     * as can be, and a nether portal across the view. In each way that cell comes first.
     *
     * @param facing where the being looks, a horizontal side
     */
    public Stream<List<Part>> standing(BlockPos feet, Direction facing) {
        Direction across = facing.getClockWise();
        BlockState block = kind.state().trySetValue(BlockStateProperties.HORIZONTAL_AXIS, across.getAxis());
        return IntStream.range(0, width() * depth()).boxed()
                .sorted(Comparator.comparingDouble(way -> Math.abs(way % width() - (width() - 1) / 2.0) + Math.abs(way / width() - (depth() - 1) / 2.0)))
                .map(way -> feet.relative(across, -(way % width())).relative(facing, -(way / width())))
                .map(corner -> {
                    List<Part> parts = new ArrayList<>(width() * height() * depth());
                    parts.add(new Part(feet, block));
                    BlockPos opposite = corner.relative(across, width() - 1).relative(facing, depth() - 1).above(height() - 1);
                    for (BlockPos pos : BlockPos.betweenClosed(corner, opposite)) {
                        if (!pos.equals(feet)) parts.add(new Part(pos.immutable(), block));
                    }
                    return parts;
                });
    }
}
