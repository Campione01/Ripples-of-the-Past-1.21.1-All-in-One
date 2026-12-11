package rotp.addons.softandwet.ladder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.softandwet.SoftAndWetAddon;

public final class BubbleScaffoldBlockEntity extends BlockEntity {
    public BubbleScaffoldBlockEntity(BlockPos pos, BlockState state) {
        super(SoftAndWetAddon.BUBBLE_SCAFFOLD_DATA.get(), pos, state);
    }
}
