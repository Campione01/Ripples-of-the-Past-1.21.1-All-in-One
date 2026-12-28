package rotp.addons.twoh.overwrite.conversion;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** The cells of one block with all without which it is none: a door has an upper half, a bed a head. Both sides, pure. */
public final class WholeBlock {
    public record Part(BlockPos pos, BlockState state) {}

    private WholeBlock() {}

    /**
     * @param pos the cell of its foot, which comes first. A bed lies the way it faces
     */
    public static List<Part> parts(BlockPos pos, BlockState block) {
        List<Part> halves = halves(pos, block);
        return halves.size() > 1 ? halves
                : ManyCells.around(block).stream().map(part -> new Part(pos.offset(part.pos()), part.state())).toList();
    }

    private static List<Part> halves(BlockPos pos, BlockState block) {
        if (block.getBlock() instanceof BedBlock) {
            return List.of(new Part(pos, block.setValue(BedBlock.PART, BedPart.FOOT)),
                    new Part(pos.relative(block.getValue(BedBlock.FACING)), block.setValue(BedBlock.PART, BedPart.HEAD)));
        }
        // A pitcher crop has no upper half before it has grown.
        if (block.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !(block.getBlock() instanceof PitcherCropBlock)) {
            return List.of(new Part(pos, block.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER)),
                    new Part(pos.above(), block.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
        }
        return List.of(new Part(pos, block));
    }

    /** The cell of the foot or lower half that this half belongs to; {@code pos} for one that is it, and for a block of one cell. */
    public static BlockPos foot(BlockPos pos, BlockState half) {
        if (half.getBlock() instanceof BedBlock) {
            return half.getValue(BedBlock.PART) == BedPart.HEAD ? pos.relative(half.getValue(BedBlock.FACING).getOpposite()) : pos;
        }
        return half.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !(half.getBlock() instanceof PitcherCropBlock)
                && half.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    /** The other half of the block that this is a half of, with its cell; null for a block of one cell. */
    @Nullable
    public static Part other(BlockPos pos, BlockState half) {
        List<Part> whole = halves(foot(pos, half), half);
        return whole.size() == 1 ? null : whole.getFirst().pos().equals(pos) ? whole.getLast() : whole.getFirst();
    }

    /** Vines and lichen are only there where they cling to something. One that clings to nothing shows a side all the same. */
    public static BlockState withASide(BlockState block) {
        if (block.getBlock() instanceof VineBlock) {
            return VineBlock.PROPERTY_BY_DIRECTION.values().stream().anyMatch(block::getValue) ? block : block.setValue(VineBlock.NORTH, true);
        }
        return block.getBlock() instanceof MultifaceBlock
                && Direction.stream().noneMatch(side -> MultifaceBlock.hasFace(block, side))
                ? block.setValue(MultifaceBlock.getFaceProperty(Direction.DOWN), true) : block;
    }
}
