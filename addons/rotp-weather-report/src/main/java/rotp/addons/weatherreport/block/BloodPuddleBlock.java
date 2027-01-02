package rotp.addons.weatherreport.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BloodPuddleBlock extends Block {
    public static final IntegerProperty STAGE =
            IntegerProperty.create("stage", 0, 3);
    public static final DirectionProperty FACING =
            BlockStateProperties.HORIZONTAL_FACING;
    private static final int MIN_DRYING_TICKS = 20 * 60;
    private static final int MAX_DRYING_TICKS = 20 * 120;

    private static final VoxelShape SHAPE =
            Block.box(2.0D, 0.1D, 2.0D, 14.0D, 0.1D, 14.0D);

    public BloodPuddleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(STAGE, 0)
                .setValue(FACING, Direction.NORTH));
    }

    public static Direction randomDirection(RandomSource random) {
        double roll = random.nextDouble()
                + random.nextDouble()
                + random.nextDouble()
                + random.nextDouble();
        if (roll <= 1.0D) {
            return Direction.NORTH;
        }
        if (roll <= 2.0D) {
            return Direction.WEST;
        }
        if (roll <= 3.0D) {
            return Direction.SOUTH;
        }
        return Direction.EAST;
    }

    @Override
    protected VoxelShape getShape(
            BlockState state,
            BlockGetter level,
            BlockPos position,
            CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(
            BlockState state,
            LevelReader level,
            BlockPos position) {
        BlockPos below = position.below();
        BlockState support = level.getBlockState(below);
        return !support.is(Blocks.AIR)
                && !support.is(Blocks.CAVE_AIR)
                && support.isFaceSturdy(
                        level, below, Direction.UP);
    }

    // 1.16's puddles stayed for ever: a fight at home left the floor red until each was dug up
    @Override
    protected void onPlace(
            BlockState state,
            Level level,
            BlockPos position,
            BlockState previous,
            boolean movedByPiston) {
        super.onPlace(state, level, position, previous, movedByPiston);
        if (dries() && !previous.is(this)) {
            level.scheduleTick(
                    position,
                    this,
                    level.getRandom().nextIntBetweenInclusive(
                            MIN_DRYING_TICKS, MAX_DRYING_TICKS));
        }
    }

    @Override
    protected void tick(
            BlockState state,
            ServerLevel level,
            BlockPos position,
            RandomSource random) {
        if (dries()) {
            level.removeBlock(position, false);
        }
    }

    protected boolean dries() {
        return true;
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor level,
            BlockPos position,
            BlockPos neighborPosition) {
        return !state.canSurvive(level, position)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(
                        state,
                        direction,
                        neighborState,
                        level,
                        position,
                        neighborPosition);
    }

    @Override
    protected void createBlockStateDefinition(
            StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STAGE, FACING);
    }
}
