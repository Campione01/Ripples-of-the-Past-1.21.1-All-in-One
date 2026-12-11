package rotp.addons.softandwet.ladder;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;

public final class BubbleScaffoldBlock extends BaseEntityBlock {
    private static final MapCodec<BubbleScaffoldBlock> CODEC = simpleCodec(BubbleScaffoldBlock::new);
    private static final VoxelShape PLATFORM = box(0, 14, 0, 16, 16, 16);

    public BubbleScaffoldBlock(Properties properties) {
        super(properties.speedFactor(SoftAndWetTuning.LADDER_SPEED).dynamicShape());
    }

    @Override
    protected MapCodec<BubbleScaffoldBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return context.isAbove(Shapes.block(), pos, true) && !context.isDescending() ? PLATFORM : Shapes.empty();
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return !entity.isShiftKeyDown();
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BubbleScaffoldBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (!(level instanceof ServerLevel server)) {
            return null;
        }
        return createTickerHelper(type, SoftAndWetAddon.BUBBLE_SCAFFOLD_DATA.get(),
                (world, pos, block, ticking) -> BubbleLadders.tickPlacedBlock(server, pos));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (level instanceof ServerLevel server && !replacement.is(this)) {
            BubbleLadders.untrack(server, pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
