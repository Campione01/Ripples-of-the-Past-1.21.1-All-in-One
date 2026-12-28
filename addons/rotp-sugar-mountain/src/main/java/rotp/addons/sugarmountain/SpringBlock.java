package rotp.addons.sugarmountain;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Water with a fixed bed. Every tile identifies one spring without scanning its neighbourhood. */
public final class SpringBlock extends Block {
    private static final IntegerProperty COLUMN = IntegerProperty.create("column", 0, 6);
    private static final IntegerProperty ROW = IntegerProperty.create("row", 0, 4);

    SpringBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(COLUMN, 3).setValue(ROW, 2));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLUMN, ROW);
    }

    static BlockPos source(BlockState state, BlockPos pos) {
        return pos.offset(3 - state.getValue(COLUMN), 0, 2 - state.getValue(ROW)).immutable();
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (level instanceof ServerLevel server && entity instanceof ItemEntity drop && drop.isAlive()
                && drop.getY() < pos.getY() + state.getFluidState().getOwnHeight()) {
            BlockPos center = source(state, pos);
            var chunk = server.getChunkSource().getChunkNow(center.getX() >> 4, center.getZ() >> 4);
            if (chunk != null && chunk.getBlockState(center).equals(defaultBlockState())) {
                SpringTrial.offer(server, center, drop, false);
            }
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.equals(defaultBlockState())) {
            return;
        }
        // Entity data can arrive after the terrain. Wait before asking the guardian to check its own source.
        if (level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos))) {
            Guardian.spawn(level, pos);
            GreatTreeFruitBlock.refresh(level, pos, SpringTrial.fruits(level, pos));
        }
        level.scheduleTick(pos, this, 20);
    }
}
