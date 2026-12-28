package rotp.addons.twoh.overwrite.conversion.mixin;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin({ LiquidBlock.class, BubbleColumnBlock.class, PowderSnowBlock.class })
abstract class VesselScoopMixin {
    @WrapMethod(method = "pickupBlock")
    private ItemStack twoh$takeAlong(@Nullable Player player, LevelAccessor level, BlockPos pos, BlockState state,
            Operation<ItemStack> original) {
        return VesselBlockTrail.whileScooped(level, pos, player, () -> original.call(player, level, pos, state));
    }
}
