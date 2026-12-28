package rotp.addons.sugarmountain;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** A face protrudes from the bark for each of the first eight people awaiting release. */
final class GreatTreeFruitBlock extends Block {
    static final BooleanProperty OCCUPIED = BooleanProperty.create("occupied");
    private static final IntegerProperty CARVING = IntegerProperty.create("carving", 0, 2);
    private static final BlockPos[] SOCKETS = {
            new BlockPos(0, 6, 4), new BlockPos(-2, 7, 4), new BlockPos(2, 8, 4),
            new BlockPos(-3, 5, 3), new BlockPos(3, 6, 3), new BlockPos(-1, 10, 4),
            new BlockPos(1, 11, 4), new BlockPos(0, 13, 4)
    };

    GreatTreeFruitBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(OCCUPIED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OCCUPIED, CARVING);
    }

    static void refresh(ServerLevel level, BlockPos source, int count) {
        BlockPos trunk = source.north(7);
        for (int i = 0; i < SOCKETS.length; i++) {
            BlockPos pos = trunk.offset(SOCKETS[i]);
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) {
                continue;
            }
            BlockState state = chunk.getBlockState(pos);
            boolean occupied = i < count;
            if (state.is(GreatTree.FRUIT.get()) && state.getValue(OCCUPIED) != occupied) {
                level.setBlock(pos, state.setValue(OCCUPIED, occupied), Block.UPDATE_CLIENTS);
            }
        }
    }
}
