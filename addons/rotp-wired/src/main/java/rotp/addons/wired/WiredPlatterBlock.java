package rotp.addons.wired;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A placed platter survives recall. Only the link and its sample belong to the Stand user. */
public final class WiredPlatterBlock extends Block {
    private static final MapCodec<WiredPlatterBlock> CODEC = simpleCodec(WiredPlatterBlock::new);
    private static final VoxelShape OUTLINE = Block.box(1, 0, 1, 15, 3, 15);
    public static final double WATER_HEIGHT = 2.25 / 16;
    public static final float PROJECTION_LIFT = 0.003F;

    WiredPlatterBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<WiredPlatterBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos support = pos.below();
        return level.getBlockState(support).isFaceSturdy(level, support, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        return side == Direction.DOWN && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState() : super.updateShape(state, side, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (level instanceof ServerLevel server && !next.is(this)) WiredPortal.removed(server, pos);
        super.onRemove(state, level, pos, next, moved);
    }
}
