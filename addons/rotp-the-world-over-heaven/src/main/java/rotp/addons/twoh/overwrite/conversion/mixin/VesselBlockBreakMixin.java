package rotp.addons.twoh.overwrite.conversion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;
import rotp.addons.twoh.overwrite.conversion.VesselBlockTrail;

@Mixin(ServerPlayerGameMode.class)
abstract class VesselBlockBreakMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @WrapMethod(method = "removeBlock")
    private boolean twoh$whileMined(BlockPos pos, BlockState state, boolean canHarvest, Operation<Boolean> original) {
        return VesselBlockTrail.whileBroken(level, pos, player, () -> original.call(pos, state, canHarvest));
    }

    @WrapMethod(method = "useItem")
    private InteractionResult twoh$whileUsed(ServerPlayer user, Level world, ItemStack held, InteractionHand hand,
            Operation<InteractionResult> original) {
        return ConversionEvents.whileUsing(user, held, () -> original.call(user, world, held, hand));
    }

    @WrapMethod(method = "useItemOn")
    private InteractionResult twoh$whileUsedOn(ServerPlayer user, Level world, ItemStack held, InteractionHand hand, BlockHitResult hit,
            Operation<InteractionResult> original) {
        return ConversionEvents.whileUsing(user, held, () -> original.call(user, world, held, hand, hit));
    }
}
